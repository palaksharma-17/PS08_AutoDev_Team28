package com.autodev.backend.model;

public enum RunStatus {
    QUEUED,
    VALIDATING,
    PLANNING,
    PATCH_GENERATED,
    TESTING,
    AWAITING_APPROVAL,
    APPROVED,
    REJECTED,
    PR_CREATED,
    DRY_RUN_COMPLETE,
    FAILED,
    KILLED
}
