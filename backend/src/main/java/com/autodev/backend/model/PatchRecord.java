package com.autodev.backend.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "patches")
public class PatchRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false, unique = true)
    private Long runId;

    @Column(name = "files_changed_json", nullable = false, columnDefinition = "TEXT")
    private String filesChangedJson;

    @Column(name = "file_count", nullable = false)
    private int fileCount;

    @Column(name = "lines_added", nullable = false)
    private int linesAdded;

    @Column(name = "lines_removed", nullable = false)
    private int linesRemoved;

    @Column(name = "total_diff_lines", nullable = false)
    private int totalDiffLines;

    @Column(nullable = false)
    private boolean bounded;

    @Column(name = "boundary_violation_reason", length = 500)
    private String boundaryViolationReason;

    @Column(name = "unified_diff", nullable = false, columnDefinition = "TEXT")
    private String unifiedDiff;

    @Column(name = "structured_hunks_json", nullable = false, columnDefinition = "TEXT")
    private String structuredHunksJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getRunId() { return runId; }
    public void setRunId(Long runId) { this.runId = runId; }

    public String getFilesChangedJson() { return filesChangedJson; }
    public void setFilesChangedJson(String filesChangedJson) { this.filesChangedJson = filesChangedJson; }

    public int getFileCount() { return fileCount; }
    public void setFileCount(int fileCount) { this.fileCount = fileCount; }

    public int getLinesAdded() { return linesAdded; }
    public void setLinesAdded(int linesAdded) { this.linesAdded = linesAdded; }

    public int getLinesRemoved() { return linesRemoved; }
    public void setLinesRemoved(int linesRemoved) { this.linesRemoved = linesRemoved; }

    public int getTotalDiffLines() { return totalDiffLines; }
    public void setTotalDiffLines(int totalDiffLines) { this.totalDiffLines = totalDiffLines; }

    public boolean isBounded() { return bounded; }
    public void setBounded(boolean bounded) { this.bounded = bounded; }

    public String getBoundaryViolationReason() { return boundaryViolationReason; }
    public void setBoundaryViolationReason(String boundaryViolationReason) { this.boundaryViolationReason = boundaryViolationReason; }

    public String getUnifiedDiff() { return unifiedDiff; }
    public void setUnifiedDiff(String unifiedDiff) { this.unifiedDiff = unifiedDiff; }

    public String getStructuredHunksJson() { return structuredHunksJson; }
    public void setStructuredHunksJson(String structuredHunksJson) { this.structuredHunksJson = structuredHunksJson; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
