package com.autodev.backend.service;

import com.autodev.backend.dto.AutoDevDtos.KillSwitchResponse;
import com.autodev.backend.exception.AutoDevExceptions.KillSwitchActiveException;
import com.autodev.backend.exception.AutoDevExceptions.ResourceNotFoundException;
import com.autodev.backend.model.KillSwitch;
import com.autodev.backend.model.Project;
import com.autodev.backend.model.RunStatus;
import com.autodev.backend.model.TaskRun;
import com.autodev.backend.repository.KillSwitchRepository;
import com.autodev.backend.repository.ProjectRepository;
import com.autodev.backend.repository.TaskRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Emergency kill switch controller for both global and project scopes.
 * Blocks new runs, cancels queued runs, and forcibly terminates active Maven subprocesses.
 */
@Service
public class KillSwitchService {

    private static final String GLOBAL_SCOPE = "GLOBAL";
    private static final Set<RunStatus> KILLABLE_STATUSES = EnumSet.of(
            RunStatus.QUEUED, RunStatus.VALIDATING, RunStatus.PLANNING, RunStatus.PATCH_GENERATED, RunStatus.TESTING
    );

    private final KillSwitchRepository killSwitchRepository;
    private final ProjectRepository projectRepository;
    private final TaskRunRepository taskRunRepository;
    private final SseRunStreamService sseService;

    private final Map<Long, Process> activeProcesses = new ConcurrentHashMap<>();
    private final Map<Long, AtomicBoolean> runKilledFlags = new ConcurrentHashMap<>();

    public KillSwitchService(
            KillSwitchRepository killSwitchRepository,
            ProjectRepository projectRepository,
            TaskRunRepository taskRunRepository,
            SseRunStreamService sseService) {
        this.killSwitchRepository = killSwitchRepository;
        this.projectRepository = projectRepository;
        this.taskRunRepository = taskRunRepository;
        this.sseService = sseService;
    }

    public KillSwitchResponse getGlobalStatus() {
        KillSwitch ks = killSwitchRepository.findByScope(GLOBAL_SCOPE)
                .orElseGet(() -> {
                    KillSwitch created = new KillSwitch();
                    created.setScope(GLOBAL_SCOPE);
                    created.setActive(false);
                    created.setReason("System operational");
                    created.setUpdatedBy("system");
                    return killSwitchRepository.save(created);
                });
        return new KillSwitchResponse(ks.isActive(), ks.getReason(), ks.getUpdatedBy(), ks.getUpdatedAt());
    }

    public void assertExecutionAllowed(Project project) {
        KillSwitchResponse global = getGlobalStatus();
        if (global.globalActive()) {
            throw new KillSwitchActiveException("Global kill switch is active: " + global.reason());
        }
        if (project.isKillSwitchActive()) {
            throw new KillSwitchActiveException("Kill switch is active for project '" + project.getName() + "'");
        }
    }

    @Transactional
    public KillSwitchResponse activateGlobal(String reason, String username) {
        KillSwitch ks = killSwitchRepository.findByScope(GLOBAL_SCOPE).orElseGet(KillSwitch::new);
        ks.setScope(GLOBAL_SCOPE);
        ks.setActive(true);
        ks.setReason((reason == null || reason.isBlank()) ? "Emergency stop activated by " + username : reason.trim());
        ks.setUpdatedBy(username);
        ks.setUpdatedAt(Instant.now());
        KillSwitch saved = killSwitchRepository.save(ks);

        terminateRuns(taskRunRepository.findByStatusIn(KILLABLE_STATUSES), saved.getReason());
        return new KillSwitchResponse(saved.isActive(), saved.getReason(), saved.getUpdatedBy(), saved.getUpdatedAt());
    }

    @Transactional
    public KillSwitchResponse deactivateGlobal(String reason, String username) {
        KillSwitch ks = killSwitchRepository.findByScope(GLOBAL_SCOPE).orElseGet(KillSwitch::new);
        ks.setScope(GLOBAL_SCOPE);
        ks.setActive(false);
        ks.setReason((reason == null || reason.isBlank()) ? "Cleared by " + username : reason.trim());
        ks.setUpdatedBy(username);
        ks.setUpdatedAt(Instant.now());
        KillSwitch saved = killSwitchRepository.save(ks);
        return new KillSwitchResponse(saved.isActive(), saved.getReason(), saved.getUpdatedBy(), saved.getUpdatedAt());
    }

    @Transactional
    public Project setProjectKillSwitch(Long projectId, boolean active, String reason, String username) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found: " + projectId));
        project.setKillSwitchActive(active);
        Project saved = projectRepository.save(project);
        if (active) {
            String msg = (reason == null || reason.isBlank())
                    ? "Project kill switch activated by " + username
                    : reason.trim();
            terminateRuns(taskRunRepository.findByProjectIdAndStatusIn(projectId, KILLABLE_STATUSES), msg);
        }
        return saved;
    }

    @Transactional
    public TaskRun killSingleRun(Long runId, String reason, String username) {
        TaskRun run = taskRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Run not found: " + runId));
        String msg = (reason == null || reason.isBlank()) ? "Killed by " + username : reason.trim();
        terminateRuns(List.of(run), msg);
        return taskRunRepository.findById(runId).orElse(run);
    }

    public void registerProcess(Long runId, Process process) {
        activeProcesses.put(runId, process);
    }

    public void unregisterProcess(Long runId) {
        activeProcesses.remove(runId);
    }

    public boolean isRunKilled(Long runId, Long projectId) {
        AtomicBoolean flag = runKilledFlags.get(runId);
        if (flag != null && flag.get()) {
            return true;
        }
        if (getGlobalStatus().globalActive()) {
            return true;
        }
        return projectRepository.findById(projectId).map(Project::isKillSwitchActive).orElse(false);
    }

    private void terminateRuns(List<TaskRun> runs, String reason) {
        for (TaskRun run : runs) {
            runKilledFlags.computeIfAbsent(run.getId(), id -> new AtomicBoolean(false)).set(true);
            Process process = activeProcesses.remove(run.getId());
            if (process != null && process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
            if (KILLABLE_STATUSES.contains(run.getStatus())) {
                run.setStatus(RunStatus.KILLED);
                run.setErrorMessage(reason);
                run.setFinishedAt(Instant.now());
                taskRunRepository.save(run);
                sseService.publish(run.getId(), "KILLED", Map.of(
                        "status", RunStatus.KILLED.name(),
                        "reason", reason
                ));
            }
        }
    }
}
