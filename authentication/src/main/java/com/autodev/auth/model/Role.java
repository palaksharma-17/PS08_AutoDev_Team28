package com.autodev.auth.model;

/**
 * RBAC roles defined for AutoDev (PS08):
 * - OWNER: Owns repositories, imports tasks, triggers dry-runs and runs.
 * - REVIEWER: Inspects proposed diffs/test logs and approves or rejects Draft PRs.
 * - ADMIN: Full administrative control including user role management and global kill switch.
 */
public enum Role {
    OWNER,
    REVIEWER,
    ADMIN
}
