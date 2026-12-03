package com.autodev.backend.model;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "projects")
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 140)
    private String name;

    @Column(name = "repo_owner", nullable = false, length = 100)
    private String repoOwner;

    @Column(name = "repo_name", nullable = false, length = 120)
    private String repoName;

    @Column(name = "repo_url", length = 500)
    private String repoUrl;

    @Column(name = "local_repo_path", nullable = false, length = 500)
    private String localRepoPath;

    @Column(name = "default_branch", nullable = false, length = 80)
    private String defaultBranch = "main";

    @Column(name = "max_files_per_patch", nullable = false)
    private int maxFilesPerPatch = 5;

    @Column(name = "max_diff_lines", nullable = false)
    private int maxDiffLines = 250;

    @Column(name = "command_timeout_seconds", nullable = false)
    private int commandTimeoutSeconds = 60;

    @Column(name = "kill_switch_active", nullable = false)
    private boolean killSwitchActive = false;

    @Column(name = "owner_username", nullable = false, length = 80)
    private String ownerUsername;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getRepoOwner() { return repoOwner; }
    public void setRepoOwner(String repoOwner) { this.repoOwner = repoOwner; }

    public String getRepoName() { return repoName; }
    public void setRepoName(String repoName) { this.repoName = repoName; }

    public String getRepoUrl() { return repoUrl; }
    public void setRepoUrl(String repoUrl) { this.repoUrl = repoUrl; }

    public String getLocalRepoPath() { return localRepoPath; }
    public void setLocalRepoPath(String localRepoPath) { this.localRepoPath = localRepoPath; }

    public String getDefaultBranch() { return defaultBranch; }
    public void setDefaultBranch(String defaultBranch) { this.defaultBranch = defaultBranch; }

    public int getMaxFilesPerPatch() { return maxFilesPerPatch; }
    public void setMaxFilesPerPatch(int maxFilesPerPatch) { this.maxFilesPerPatch = maxFilesPerPatch; }

    public int getMaxDiffLines() { return maxDiffLines; }
    public void setMaxDiffLines(int maxDiffLines) { this.maxDiffLines = maxDiffLines; }

    public int getCommandTimeoutSeconds() { return commandTimeoutSeconds; }
    public void setCommandTimeoutSeconds(int commandTimeoutSeconds) { this.commandTimeoutSeconds = commandTimeoutSeconds; }

    public boolean isKillSwitchActive() { return killSwitchActive; }
    public void setKillSwitchActive(boolean killSwitchActive) { this.killSwitchActive = killSwitchActive; }

    public String getOwnerUsername() { return ownerUsername; }
    public void setOwnerUsername(String ownerUsername) { this.ownerUsername = ownerUsername; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
