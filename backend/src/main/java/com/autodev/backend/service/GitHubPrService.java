package com.autodev.backend.service;

import com.autodev.backend.model.PatchRecord;
import com.autodev.backend.model.Project;
import com.autodev.backend.model.TaskRun;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.Locale;
import java.util.Map;

/**
 * Creates a Draft Pull Request on GitHub via REST API when a token and live repository are
 * configured, or produces a deterministic Draft PR record for built-in demo/offline repositories.
 */
@Service
public class GitHubPrService {

    private final RestClient restClient;
    private final String githubToken;
    private final boolean simulateWhenUnconfigured;

    public GitHubPrService(
            @Value("${autodev.github.api-url:https://api.github.com}") String githubApiUrl,
            @Value("${autodev.github.token:}") String githubToken,
            @Value("${autodev.github.simulate-when-unconfigured:true}") boolean simulateWhenUnconfigured) {
        this.restClient = RestClient.builder()
                .baseUrl(githubApiUrl)
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
                .build();
        this.githubToken = githubToken == null ? "" : githubToken.trim();
        this.simulateWhenUnconfigured = simulateWhenUnconfigured;
    }

    public DraftPrResult createDraftPullRequest(Project project, TaskRun run, PatchRecord patch, String reviewer) {
        String branch = "autodev/" + run.getTaskKey().toLowerCase(Locale.ROOT) + "-run-" + run.getId();
        String title = "[AutoDev] " + run.getTaskKey() + ": Reviewed AI Code Change (Run #" + run.getId() + ")";
        String body = "Automated bounded change reviewed and approved by `" + reviewer + "`.\n\n"
                + "- Files changed: " + patch.getFileCount() + "\n"
                + "- Diff lines: +" + patch.getLinesAdded() + " / -" + patch.getLinesRemoved() + "\n"
                + "- Maven test exit code: " + run.getTestExitCode() + "\n";

        boolean isDemoRepo = "builtin:demo-repo".equalsIgnoreCase(project.getLocalRepoPath().trim());
        if (!githubToken.isEmpty() && !isDemoRepo) {
            Map<String, Object> response = restClient.post()
                    .uri("/repos/{owner}/{repo}/pulls", project.getRepoOwner(), project.getRepoName())
                    .header("Authorization", "Bearer " + githubToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "title", title,
                            "head", branch,
                            "base", project.getDefaultBranch(),
                            "body", body,
                            "draft", true
                    ))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            int number = response != null && response.get("number") instanceof Number n ? n.intValue() : run.getId().intValue();
            String htmlUrl = response != null && response.get("html_url") != null
                    ? String.valueOf(response.get("html_url"))
                    : "https://github.com/" + project.getRepoOwner() + "/" + project.getRepoName() + "/pull/" + number;
            return new DraftPrResult(number, htmlUrl, branch, title, true, false);
        }

        if (!simulateWhenUnconfigured && !isDemoRepo) {
            throw new IllegalStateException("GITHUB_TOKEN is required to open a live GitHub Draft PR");
        }

        int simulatedPrNumber = 100 + run.getId().intValue();
        String simulatedUrl = "https://github.com/" + project.getRepoOwner() + "/"
                + project.getRepoName() + "/pull/" + simulatedPrNumber;
        return new DraftPrResult(simulatedPrNumber, simulatedUrl, branch, title, true, true);
    }

    public record DraftPrResult(
            int prNumber,
            String prUrl,
            String branch,
            String title,
            boolean draft,
            boolean simulated
    ) {
    }
}
