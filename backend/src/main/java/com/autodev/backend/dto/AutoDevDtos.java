package com.autodev.backend.dto;

import com.autodev.backend.model.*;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;

public final class AutoDevDtos {

    private AutoDevDtos() {
    }

    public record CreateProjectRequest(
            @NotBlank @Size(max = 140) String name,
            @NotBlank @Size(max = 100) String repoOwner,
            @NotBlank @Size(max = 120) String repoName,
            @Size(max = 500) String repoUrl,
            @NotBlank @Size(max = 500) String localRepoPath,
            @Size(max = 80) String defaultBranch,
            @Min(1) @Max(50) Integer maxFilesPerPatch,
            @Min(10) @Max(2000) Integer maxDiffLines,
            @Min(5) @Max(600) Integer commandTimeoutSeconds
    ) {
    }

    public record ProjectResponse(
            Long id,
            String name,
            String repoOwner,
            String repoName,
            String repoUrl,
            String localRepoPath,
            String defaultBranch,
            int maxFilesPerPatch,
            int maxDiffLines,
            int commandTimeoutSeconds,
            boolean killSwitchActive,
            String ownerUsername,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record TaskChangeOp(
            @NotBlank String file,
            @NotBlank String operation,
            String anchor,
            @NotNull String content
    ) {
    }

    public record ParsedTaskDto(
            String id,
            String title,
            String description,
            int priority,
            List<String> prerequisites,
            List<String> targetFiles,
            String changeType,
            List<TaskChangeOp> changes,
            String contentHash
    ) {
    }

    public record TaskValidationResponse(
            boolean valid,
            List<String> errors,
            List<OrderedTaskStep> orderedPlan
    ) {
    }

    public record OrderedTaskStep(
            int executionOrder,
            String taskKey,
            String title,
            int priority,
            List<String> prerequisites,
            String changeType,
            String status,
            String contentHash
    ) {
    }

    public record TaskResponse(
            Long id,
            Long projectId,
            String taskKey,
            String title,
            String description,
            int priority,
            String changeType,
            List<String> prerequisites,
            List<String> targetFiles,
            String contentHash,
            TaskStatus status,
            Instant createdAt
    ) {
    }

    public record TriggerRunRequest(
            String taskKey,
            Long taskId,
            boolean dryRun,
            boolean force,
            boolean allowOutOfOrder
    ) {
    }

    public record ApprovalActionRequest(
            @Size(max = 1000) String comment
    ) {
    }

    public record KillSwitchRequest(
            @Size(max = 500) String reason
    ) {
    }

    public record KillSwitchResponse(
            boolean globalActive,
            String reason,
            String updatedBy,
            Instant updatedAt
    ) {
    }

    public record PatchResponse(
            Long id,
            Long runId,
            List<String> filesChanged,
            int fileCount,
            int linesAdded,
            int linesRemoved,
            int totalDiffLines,
            boolean bounded,
            String boundaryViolationReason,
            String unifiedDiff,
            Instant createdAt
    ) {
    }

    public record ApprovalResponse(
            Long id,
            Long runId,
            String reviewerUsername,
            String reviewerRole,
            ApprovalDecision decision,
            String comment,
            String prDraftTitle,
            String prDraftUrl,
            Instant decidedAt
    ) {
    }

    public record RunResponse(
            Long id,
            Long projectId,
            Long taskId,
            String taskKey,
            String taskContentHash,
            boolean dryRun,
            RunStatus status,
            List<OrderedTaskStep> orderedExecutionPlan,
            String workspacePath,
            String mavenCommand,
            Integer testExitCode,
            String testOutputLog,
            String logsText,
            String errorMessage,
            Integer prNumber,
            String prUrl,
            String prBranch,
            boolean prDraft,
            String triggeredBy,
            Instant startedAt,
            Instant finishedAt,
            Instant createdAt,
            PatchResponse patch,
            List<ApprovalResponse> approvals
    ) {
    }
}
