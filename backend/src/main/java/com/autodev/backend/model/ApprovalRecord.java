package com.autodev.backend.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "approvals")
public class ApprovalRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    @Column(name = "reviewer_username", nullable = false, length = 80)
    private String reviewerUsername;

    @Column(name = "reviewer_role", nullable = false, length = 32)
    private String reviewerRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ApprovalDecision decision;

    @Column(columnDefinition = "TEXT")
    private String comment;

    @Column(name = "pr_draft_title", length = 250)
    private String prDraftTitle;

    @Column(name = "pr_draft_url", length = 500)
    private String prDraftUrl;

    @Column(name = "decided_at", nullable = false, updatable = false)
    private Instant decidedAt = Instant.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getRunId() { return runId; }
    public void setRunId(Long runId) { this.runId = runId; }

    public String getReviewerUsername() { return reviewerUsername; }
    public void setReviewerUsername(String reviewerUsername) { this.reviewerUsername = reviewerUsername; }

    public String getReviewerRole() { return reviewerRole; }
    public void setReviewerRole(String reviewerRole) { this.reviewerRole = reviewerRole; }

    public ApprovalDecision getDecision() { return decision; }
    public void setDecision(ApprovalDecision decision) { this.decision = decision; }

    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }

    public String getPrDraftTitle() { return prDraftTitle; }
    public void setPrDraftTitle(String prDraftTitle) { this.prDraftTitle = prDraftTitle; }

    public String getPrDraftUrl() { return prDraftUrl; }
    public void setPrDraftUrl(String prDraftUrl) { this.prDraftUrl = prDraftUrl; }

    public Instant getDecidedAt() { return decidedAt; }
    public void setDecidedAt(Instant decidedAt) { this.decidedAt = decidedAt; }
}
