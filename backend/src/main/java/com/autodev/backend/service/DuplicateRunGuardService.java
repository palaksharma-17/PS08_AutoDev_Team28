package com.autodev.backend.service;

import com.autodev.backend.exception.AutoDevExceptions.DuplicateRunException;
import com.autodev.backend.model.RunStatus;
import com.autodev.backend.model.TaskRun;
import com.autodev.backend.repository.TaskRunRepository;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Prevents duplicate active or already-completed runs for the same task specification.
 */
@Service
public class DuplicateRunGuardService {

    private static final Set<RunStatus> ACTIVE_STATUSES = EnumSet.of(
            RunStatus.QUEUED,
            RunStatus.VALIDATING,
            RunStatus.PLANNING,
            RunStatus.PATCH_GENERATED,
            RunStatus.TESTING,
            RunStatus.AWAITING_APPROVAL
    );

    private static final Set<RunStatus> COMPLETED_STATUSES = EnumSet.of(
            RunStatus.APPROVED,
            RunStatus.PR_CREATED
    );

    private final TaskRunRepository taskRunRepository;

    public DuplicateRunGuardService(TaskRunRepository taskRunRepository) {
        this.taskRunRepository = taskRunRepository;
    }

    public void assertNoDuplicateRun(Long projectId, String taskKey, String contentHash, boolean dryRun, boolean force) {
        List<TaskRun> active = taskRunRepository.findByProjectIdAndTaskKeyAndTaskContentHashAndStatusIn(
                projectId, taskKey, contentHash, ACTIVE_STATUSES
        );
        if (!active.isEmpty() && !force) {
            TaskRun existing = active.getFirst();
            throw new DuplicateRunException(
                    "Duplicate run prevented: task " + taskKey + " already has an active run #"
                            + existing.getId() + " (" + existing.getStatus() + ")",
                    existing.getId()
            );
        }

        if (!dryRun && !force) {
            List<TaskRun> completed = taskRunRepository.findByProjectIdAndTaskKeyAndTaskContentHashAndStatusIn(
                    projectId, taskKey, contentHash, COMPLETED_STATUSES
            );
            if (!completed.isEmpty()) {
                TaskRun existing = completed.getFirst();
                throw new DuplicateRunException(
                        "Duplicate run prevented: task " + taskKey + " was already completed in run #"
                                + existing.getId() + " (" + existing.getStatus() + "). Pass force=true or use dryRun=true.",
                        existing.getId()
                );
            }
        }
    }
}
