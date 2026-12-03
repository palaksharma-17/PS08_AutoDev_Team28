package com.autodev.backend.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "runs")
public class TaskRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(name = "task_id", nullable = false)
    private Long taskId;

    @Column(name = "task_key", nullable = false, length = 80)
    private String taskKey;

    @Column(name = "task_content_hash", nullable = false, length = 64)
    private String taskContentHash;

    @Column(name = "dry_run", nullable = false)
    private boolean dryRun = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RunStatus status = RunStatus.QUEUED;

    @Column(name = "ordered_execution_plan_json", columnDefinition = "TEXT")
    private String orderedExecutionPlanJson;

    @Column(name = "workspace_path", length = 600)
    private String workspacePath;

    @Column(name = "maven_command", nullable = false, length = 200)
    private String mavenCommand = "mvn test -B";

    @Column(name = "test_exit_code")
    private Integer testExitCode;

    @Column(name = "test_output_log", columnDefinition = "TEXT")
    private String testOutputLog;

    @Column(name = "logs_text", columnDefinition = "TEXT")
    private String logsText;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "pr_number")
    private Integer prNumber;

    @Column(name = "pr_url", length = 500)
    private String prUrl;

    @Column(name = "pr_branch", length = 160)
    private String prBranch;

    @Column(name = "pr_draft", nullable = false)
    private boolean prDraft = true;

    @Column(name = "triggered_by", nullable = false, length = 80)
    private String triggeredBy;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getProjectId() { return projectId; }
    public void setProjectId(Long projectId) { this.projectId = projectId; }

    public Long getTaskId() { return taskId; }
    public void setTaskId(Long taskId) { this.taskId = taskId; }

    public String getTaskKey() { return taskKey; }
    public void setTaskKey(String taskKey) { this.taskKey = taskKey; }

    public String getTaskContentHash() { return taskContentHash; }
    public void setTaskContentHash(String taskContentHash) { this.taskContentHash = taskContentHash; }

    public boolean isDryRun() { return dryRun; }
    public void setDryRun(boolean dryRun) { this.dryRun = dryRun; }

    public RunStatus getStatus() { return status; }
    public void setStatus(RunStatus status) { this.status = status; }

    public String getOrderedExecutionPlanJson() { return orderedExecutionPlanJson; }
    public void setOrderedExecutionPlanJson(String orderedExecutionPlanJson) { this.orderedExecutionPlanJson = orderedExecutionPlanJson; }

    public String getWorkspacePath() { return workspacePath; }
    public void setWorkspacePath(String workspacePath) { this.workspacePath = workspacePath; }

    public String getMavenCommand() { return mavenCommand; }
    public void setMavenCommand(String mavenCommand) { this.mavenCommand = mavenCommand; }

    public Integer getTestExitCode() { return testExitCode; }
    public void setTestExitCode(Integer testExitCode) { this.testExitCode = testExitCode; }

    public String getTestOutputLog() { return testOutputLog; }
    public void setTestOutputLog(String testOutputLog) { this.testOutputLog = testOutputLog; }

    public String getLogsText() { return logsText; }
    public void setLogsText(String logsText) { this.logsText = logsText; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public Integer getPrNumber() { return prNumber; }
    public void setPrNumber(Integer prNumber) { this.prNumber = prNumber; }

    public String getPrUrl() { return prUrl; }
    public void setPrUrl(String prUrl) { this.prUrl = prUrl; }

    public String getPrBranch() { return prBranch; }
    public void setPrBranch(String prBranch) { this.prBranch = prBranch; }

    public boolean isPrDraft() { return prDraft; }
    public void setPrDraft(boolean prDraft) { this.prDraft = prDraft; }

    public String getTriggeredBy() { return triggeredBy; }
    public void setTriggeredBy(String triggeredBy) { this.triggeredBy = triggeredBy; }

    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }

    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
