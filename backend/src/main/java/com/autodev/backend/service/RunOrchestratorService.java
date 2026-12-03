package com.autodev.backend.service;

import com.autodev.backend.dto.AutoDevDtos.*;
import com.autodev.backend.exception.AutoDevExceptions.BadRequestException;
import com.autodev.backend.exception.AutoDevExceptions.ResourceNotFoundException;
import com.autodev.backend.model.*;
import com.autodev.backend.repository.*;
import com.autodev.backend.service.GitHubPrService.DraftPrResult;
import com.autodev.backend.service.IsolatedWorkspaceRunnerService.MavenTestResult;
import com.autodev.backend.service.PatchGeneratorService.PatchPlanResult;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

/**
 * Coordinates the end-to-end AutoDev run pipeline:
 * validation -> priority/prerequisite checks -> duplicate prevention -> bounded patch generation ->
 * isolated Maven test execution -> manual approval gate -> Draft PR creation.
 */
@Service
public class RunOrchestratorService {

    private final ProjectRepository projectRepository;
    private final TaskItemRepository taskItemRepository;
    private final TaskRunRepository taskRunRepository;
    private final PatchRecordRepository patchRecordRepository;
    private final ApprovalRecordRepository approvalRecordRepository;
    private final TaskOrderingService taskOrderingService;
    private final DuplicateRunGuardService duplicateRunGuardService;
    private final KillSwitchService killSwitchService;
    private final PatchGeneratorService patchGeneratorService;
    private final IsolatedWorkspaceRunnerService workspaceRunnerService;
    private final GitHubPrService gitHubPrService;
    private final SseRunStreamService sseService;
    private final TaskScheduler taskScheduler;
    private final ObjectMapper objectMapper;

    public RunOrchestratorService(
            ProjectRepository projectRepository,
            TaskItemRepository taskItemRepository,
            TaskRunRepository taskRunRepository,
            PatchRecordRepository patchRecordRepository,
            ApprovalRecordRepository approvalRecordRepository,
            TaskOrderingService taskOrderingService,
            DuplicateRunGuardService duplicateRunGuardService,
            KillSwitchService killSwitchService,
            PatchGeneratorService patchGeneratorService,
            IsolatedWorkspaceRunnerService workspaceRunnerService,
            GitHubPrService gitHubPrService,
            SseRunStreamService sseService,
            TaskScheduler taskScheduler,
            ObjectMapper objectMapper) {
        this.projectRepository = projectRepository;
        this.taskItemRepository = taskItemRepository;
        this.taskRunRepository = taskRunRepository;
        this.patchRecordRepository = patchRecordRepository;
        this.approvalRecordRepository = approvalRecordRepository;
        this.taskOrderingService = taskOrderingService;
        this.duplicateRunGuardService = duplicateRunGuardService;
        this.killSwitchService = killSwitchService;
        this.patchGeneratorService = patchGeneratorService;
        this.workspaceRunnerService = workspaceRunnerService;
        this.gitHubPrService = gitHubPrService;
        this.sseService = sseService;
        this.taskScheduler = taskScheduler;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public RunResponse triggerRun(Long projectId, TriggerRunRequest request, String username) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found: " + projectId));

        killSwitchService.assertExecutionAllowed(project);

        List<TaskItem> projectTasks = taskItemRepository.findByProjectIdOrderByPriorityAscTaskKeyAsc(projectId);
        if (projectTasks.isEmpty()) {
            throw new BadRequestException("Project has no imported tasks. Import tasks.json first.");
        }

        List<OrderedTaskStep> orderedPlan = taskOrderingService.orderStoredTasks(projectTasks);
        TaskItem targetTask = resolveTargetTask(projectId, projectTasks, orderedPlan, request);

        if (!request.allowOutOfOrder()) {
            assertPrerequisitesMet(targetTask, projectTasks);
        }

        duplicateRunGuardService.assertNoDuplicateRun(
                projectId,
                targetTask.getTaskKey(),
                targetTask.getContentHash(),
                request.dryRun(),
                request.force()
        );

        TaskRun run = new TaskRun();
        run.setProjectId(projectId);
        run.setTaskId(targetTask.getId());
        run.setTaskKey(targetTask.getTaskKey());
        run.setTaskContentHash(targetTask.getContentHash());
        run.setDryRun(request.dryRun());
        run.setStatus(RunStatus.QUEUED);
        run.setOrderedExecutionPlanJson(writeJson(orderedPlan));
        run.setMavenCommand("mvn test -B -Dstyle.color=never");
        run.setTriggeredBy(username);
        run.setLogsText("[autodev] Run queued by " + username + (request.dryRun() ? " (DRY RUN)" : "") + "\n");

        TaskRun saved = taskRunRepository.save(run);

        if (!request.dryRun()) {
            targetTask.setStatus(TaskStatus.QUEUED);
            taskItemRepository.save(targetTask);
        }

        Long runId = saved.getId();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    taskScheduler.schedule(() -> executeRun(runId), Instant.now());
                }
            });
        } else {
            taskScheduler.schedule(() -> executeRun(runId), Instant.now());
        }
        return toRunResponse(saved);
    }

    public void executeRun(Long runId) {
        TaskRun run = taskRunRepository.findById(runId).orElse(null);
        if (run == null || run.getStatus() == RunStatus.KILLED) {
            return;
        }
        Project project = projectRepository.findById(run.getProjectId()).orElse(null);
        TaskItem task = taskItemRepository.findById(run.getTaskId()).orElse(null);
        if (project == null || task == null) {
            return;
        }

        StringBuilder logs = new StringBuilder(run.getLogsText() == null ? "" : run.getLogsText());
        try {
            if (killSwitchService.isRunKilled(runId, project.getId())) {
                markKilled(run, logs, "Execution aborted: kill switch active");
                return;
            }

            run.setStartedAt(Instant.now());
            transitionStatus(run, RunStatus.VALIDATING, logs, "Validating task bounds and repository state...");
            if (!run.isDryRun()) {
                task.setStatus(TaskStatus.IN_PROGRESS);
                taskItemRepository.save(task);
            }

            transitionStatus(run, RunStatus.PLANNING, logs, "Preparing isolated workspace...");
            Path workspaceDir = workspaceRunnerService.prepareIsolatedWorkspace(runId, project);
            run.setWorkspacePath(workspaceDir.toString());
            appendLog(run, logs, "Isolated workspace created at " + workspaceDir);

            PatchPlanResult patchPlan = patchGeneratorService.generatePatch(project, task, workspaceDir);
            PatchRecord patchRecord = persistPatch(runId, patchPlan);

            if (!patchPlan.bounded()) {
                failRun(run, task, logs, "Patch boundary violation: " + patchPlan.boundaryViolationReason());
                return;
            }

            transitionStatus(run, RunStatus.PATCH_GENERATED, logs,
                    "Generated bounded patch (" + patchPlan.fileCount() + " files, +"
                            + patchPlan.linesAdded() + "/-" + patchPlan.linesRemoved() + " lines)");
            sseService.publish(runId, "PATCH_READY", Map.of(
                    "fileCount", patchPlan.fileCount(),
                    "totalDiffLines", patchPlan.totalDiffLines(),
                    "unifiedDiff", patchPlan.unifiedDiff()
            ));

            if (run.isDryRun()) {
                appendLog(run, logs, "Dry run complete: skipped Maven mutation run and PR push.");
                run.setStatus(RunStatus.DRY_RUN_COMPLETE);
                run.setFinishedAt(Instant.now());
                run.setLogsText(logs.toString());
                taskRunRepository.save(run);
                sseService.publish(runId, "DRY_RUN_COMPLETE", Map.of(
                        "status", RunStatus.DRY_RUN_COMPLETE.name(),
                        "patchId", patchRecord.getId()
                ));
                return;
            }

            if (killSwitchService.isRunKilled(runId, project.getId())) {
                markKilled(run, logs, "Execution aborted before Maven tests: kill switch active");
                return;
            }

            workspaceRunnerService.applyPatchFiles(workspaceDir, patchPlan.updatedFiles());
            transitionStatus(run, RunStatus.TESTING, logs,
                    "Executing fixed Maven test command inside isolated workspace...");

            MavenTestResult testResult = workspaceRunnerService.executeFixedMavenTests(runId, project, workspaceDir);
            run.setTestExitCode(testResult.exitCode());
            run.setTestOutputLog(testResult.output());

            if (testResult.killed()) {
                markKilled(run, logs, testResult.failureReason());
                return;
            }
            if (testResult.timedOut() || testResult.exitCode() != 0) {
                String reason = testResult.failureReason() != null
                        ? testResult.failureReason()
                        : "Maven test suite failed with exit code " + testResult.exitCode();
                failRun(run, task, logs, reason);
                return;
            }

            appendLog(run, logs, "Maven tests passed (exit code 0). Holding for manual approval before push.");
            run.setStatus(RunStatus.AWAITING_APPROVAL);
            run.setLogsText(logs.toString());
            taskRunRepository.save(run);

            task.setStatus(TaskStatus.AWAITING_APPROVAL);
            taskItemRepository.save(task);

            sseService.publish(runId, "APPROVAL_REQUIRED", Map.of(
                    "status", RunStatus.AWAITING_APPROVAL.name(),
                    "testExitCode", 0,
                    "message", "Tests passed; manual reviewer approval required before creating Draft PR"
            ));
        } catch (Exception ex) {
            failRun(run, task, logs, ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
    }

    @Transactional
    public RunResponse approveRun(Long runId, String reviewer, String role, String comment) {
        TaskRun run = taskRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Run not found: " + runId));

        if (run.isDryRun()) {
            throw new BadRequestException("Dry-run previews cannot be pushed as pull requests.");
        }
        if (run.getStatus() != RunStatus.AWAITING_APPROVAL) {
            throw new BadRequestException("Run #" + runId + " is not awaiting approval (current status: " + run.getStatus() + ")");
        }

        Project project = projectRepository.findById(run.getProjectId())
                .orElseThrow(() -> new ResourceNotFoundException("Project not found: " + run.getProjectId()));
        killSwitchService.assertExecutionAllowed(project);

        PatchRecord patch = patchRecordRepository.findByRunId(runId)
                .orElseThrow(() -> new BadRequestException("No patch record found for run #" + runId));

        DraftPrResult pr = gitHubPrService.createDraftPullRequest(project, run, patch, reviewer);

        ApprovalRecord approval = new ApprovalRecord();
        approval.setRunId(runId);
        approval.setReviewerUsername(reviewer);
        approval.setReviewerRole(role);
        approval.setDecision(ApprovalDecision.APPROVED);
        approval.setComment(comment);
        approval.setPrDraftTitle(pr.title());
        approval.setPrDraftUrl(pr.prUrl());
        approvalRecordRepository.save(approval);

        run.setPrNumber(pr.prNumber());
        run.setPrUrl(pr.prUrl());
        run.setPrBranch(pr.branch());
        run.setPrDraft(pr.draft());
        run.setStatus(RunStatus.PR_CREATED);
        run.setFinishedAt(Instant.now());
        run.setLogsText((run.getLogsText() == null ? "" : run.getLogsText())
                + "[autodev] Approved by " + reviewer + " (" + role + "). Draft PR #" + pr.prNumber()
                + " created at " + pr.prUrl() + (pr.simulated() ? " [demo-mode]" : "") + "\n");
        TaskRun saved = taskRunRepository.save(run);

        taskItemRepository.findById(run.getTaskId()).ifPresent(task -> {
            task.setStatus(TaskStatus.COMPLETED);
            taskItemRepository.save(task);
        });

        sseService.publish(runId, "PR_CREATED", Map.of(
                "status", RunStatus.PR_CREATED.name(),
                "prNumber", pr.prNumber(),
                "prUrl", pr.prUrl(),
                "prBranch", pr.branch(),
                "draft", pr.draft()
        ));
        return toRunResponse(saved);
    }

    @Transactional
    public RunResponse rejectRun(Long runId, String reviewer, String role, String comment) {
        TaskRun run = taskRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Run not found: " + runId));

        if (run.getStatus() != RunStatus.AWAITING_APPROVAL) {
            throw new BadRequestException("Run #" + runId + " is not awaiting approval (current status: " + run.getStatus() + ")");
        }

        ApprovalRecord approval = new ApprovalRecord();
        approval.setRunId(runId);
        approval.setReviewerUsername(reviewer);
        approval.setReviewerRole(role);
        approval.setDecision(ApprovalDecision.REJECTED);
        approval.setComment(comment);
        approvalRecordRepository.save(approval);

        run.setStatus(RunStatus.REJECTED);
        run.setFinishedAt(Instant.now());
        run.setLogsText((run.getLogsText() == null ? "" : run.getLogsText())
                + "[autodev] Rejected by " + reviewer + ": " + (comment == null ? "No reason provided" : comment) + "\n");
        TaskRun saved = taskRunRepository.save(run);

        taskItemRepository.findById(run.getTaskId()).ifPresent(task -> {
            task.setStatus(TaskStatus.PENDING);
            taskItemRepository.save(task);
        });

        sseService.publish(runId, "REJECTED", Map.of(
                "status", RunStatus.REJECTED.name(),
                "reviewer", reviewer
        ));
        return toRunResponse(saved);
    }

    public List<RunResponse> listRunsForProject(Long projectId) {
        return taskRunRepository.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
                .map(this::toRunResponse)
                .toList();
    }

    public List<RunResponse> listAllRuns() {
        return taskRunRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toRunResponse)
                .toList();
    }

    public RunResponse getRun(Long runId) {
        TaskRun run = taskRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Run not found: " + runId));
        return toRunResponse(run);
    }

    private TaskItem resolveTargetTask(
            Long projectId,
            List<TaskItem> projectTasks,
            List<OrderedTaskStep> orderedPlan,
            TriggerRunRequest request) {
        if (request.taskId() != null) {
            return projectTasks.stream()
                    .filter(t -> Objects.equals(t.getId(), request.taskId()))
                    .findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("Task not found: " + request.taskId()));
        }
        if (request.taskKey() != null && !request.taskKey().isBlank()) {
            return taskItemRepository.findByProjectIdAndTaskKey(projectId, request.taskKey().trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Task key not found: " + request.taskKey()));
        }
        Map<String, TaskItem> byKey = new HashMap<>();
        projectTasks.forEach(t -> byKey.put(t.getTaskKey(), t));
        for (OrderedTaskStep step : orderedPlan) {
            TaskItem candidate = byKey.get(step.taskKey());
            if (candidate != null && candidate.getStatus() == TaskStatus.PENDING) {
                return candidate;
            }
        }
        throw new BadRequestException("No PENDING tasks left to execute. Specify taskKey or force=true.");
    }

    private void assertPrerequisitesMet(TaskItem targetTask, List<TaskItem> projectTasks) {
        List<String> prereqs = taskOrderingService.parsePrerequisites(targetTask.getPrerequisitesJson());
        if (prereqs.isEmpty()) {
            return;
        }
        Map<String, TaskItem> byKey = new HashMap<>();
        projectTasks.forEach(t -> byKey.put(t.getTaskKey(), t));
        List<String> unmet = new ArrayList<>();
        for (String prereq : prereqs) {
            TaskItem item = byKey.get(prereq);
            if (item == null || item.getStatus() != TaskStatus.COMPLETED) {
                unmet.add(prereq + " (" + (item == null ? "MISSING" : item.getStatus()) + ")");
            }
        }
        if (!unmet.isEmpty()) {
            throw new BadRequestException(
                    "Prerequisites not yet completed for " + targetTask.getTaskKey() + ": " + String.join(", ", unmet),
                    unmet
            );
        }
    }

    private PatchRecord persistPatch(Long runId, PatchPlanResult plan) {
        PatchRecord record = patchRecordRepository.findByRunId(runId).orElseGet(PatchRecord::new);
        record.setRunId(runId);
        record.setFilesChangedJson(writeJson(plan.filesChanged()));
        record.setFileCount(plan.fileCount());
        record.setLinesAdded(plan.linesAdded());
        record.setLinesRemoved(plan.linesRemoved());
        record.setTotalDiffLines(plan.totalDiffLines());
        record.setBounded(plan.bounded());
        record.setBoundaryViolationReason(plan.boundaryViolationReason());
        record.setUnifiedDiff(plan.unifiedDiff());
        record.setStructuredHunksJson(plan.structuredHunksJson());
        return patchRecordRepository.save(record);
    }

    private void transitionStatus(TaskRun run, RunStatus nextStatus, StringBuilder logs, String message) {
        run.setStatus(nextStatus);
        appendLog(run, logs, message);
        taskRunRepository.save(run);
        sseService.publish(run.getId(), "STATUS_CHANGE", Map.of(
                "status", nextStatus.name(),
                "message", message
        ));
    }

    private void appendLog(TaskRun run, StringBuilder logs, String message) {
        String line = "[autodev] " + message;
        logs.append(line).append('\n');
        run.setLogsText(logs.toString());
        sseService.publish(run.getId(), "LOG", Map.of("line", line));
    }

    private void failRun(TaskRun run, TaskItem task, StringBuilder logs, String reason) {
        appendLog(run, logs, "ERROR: " + reason);
        run.setStatus(RunStatus.FAILED);
        run.setErrorMessage(reason);
        run.setFinishedAt(Instant.now());
        taskRunRepository.save(run);

        if (!run.isDryRun()) {
            task.setStatus(TaskStatus.FAILED);
            taskItemRepository.save(task);
        }
        sseService.publish(run.getId(), "FAILED", Map.of(
                "status", RunStatus.FAILED.name(),
                "error", reason
        ));
    }

    private void markKilled(TaskRun run, StringBuilder logs, String reason) {
        appendLog(run, logs, "KILLED: " + reason);
        run.setStatus(RunStatus.KILLED);
        run.setErrorMessage(reason);
        run.setFinishedAt(Instant.now());
        taskRunRepository.save(run);
        sseService.publish(run.getId(), "KILLED", Map.of(
                "status", RunStatus.KILLED.name(),
                "reason", reason
        ));
    }

    public RunResponse toRunResponse(TaskRun run) {
        List<OrderedTaskStep> plan = List.of();
        if (run.getOrderedExecutionPlanJson() != null && !run.getOrderedExecutionPlanJson().isBlank()) {
            try {
                plan = objectMapper.readValue(run.getOrderedExecutionPlanJson(), new TypeReference<>() {});
            } catch (IOException ignored) {
                plan = List.of();
            }
        }
        PatchResponse patch = patchRecordRepository.findByRunId(run.getId()).map(p -> {
            List<String> files = List.of();
            try {
                files = objectMapper.readValue(p.getFilesChangedJson(), new TypeReference<>() {});
            } catch (IOException ignored) {
                files = List.of();
            }
            return new PatchResponse(
                    p.getId(), p.getRunId(), files, p.getFileCount(), p.getLinesAdded(),
                    p.getLinesRemoved(), p.getTotalDiffLines(), p.isBounded(),
                    p.getBoundaryViolationReason(), p.getUnifiedDiff(), p.getCreatedAt()
            );
        }).orElse(null);

        List<ApprovalResponse> approvals = approvalRecordRepository.findByRunIdOrderByDecidedAtDesc(run.getId())
                .stream()
                .map(a -> new ApprovalResponse(
                        a.getId(), a.getRunId(), a.getReviewerUsername(), a.getReviewerRole(),
                        a.getDecision(), a.getComment(), a.getPrDraftTitle(), a.getPrDraftUrl(), a.getDecidedAt()
                ))
                .toList();

        return new RunResponse(
                run.getId(), run.getProjectId(), run.getTaskId(), run.getTaskKey(),
                run.getTaskContentHash(), run.isDryRun(), run.getStatus(), plan,
                run.getWorkspacePath(), run.getMavenCommand(), run.getTestExitCode(),
                run.getTestOutputLog(), run.getLogsText(), run.getErrorMessage(),
                run.getPrNumber(), run.getPrUrl(), run.getPrBranch(), run.isPrDraft(),
                run.getTriggeredBy(), run.getStartedAt(), run.getFinishedAt(),
                run.getCreatedAt(), patch, approvals
        );
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException ex) {
            return "[]";
        }
    }
}
