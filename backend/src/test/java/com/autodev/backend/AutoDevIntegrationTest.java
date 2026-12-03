package com.autodev.backend;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AutoDevIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fullWorkflowDryRunLiveRunDuplicateGuardSseApprovalAndKillSwitch() throws Exception {
        String ownerToken = login("owner", "owner123");
        String reviewerToken = login("reviewer", "reviewer123");
        String adminToken = login("admin", "admin123");

        // Unauthenticated requests are rejected with 401
        mockMvc.perform(get("/api/projects"))
                .andExpect(status().isUnauthorized());

        // Fetch seeded demo project
        MvcResult projectsRes = mockMvc.perform(get("/api/projects")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode projects = objectMapper.readTree(projectsRes.getResponse().getContentAsString());
        assertTrue(projects.size() >= 1);
        long projectId = projects.get(0).get("id").asLong();

        // Check ordered tasks (TASK-101 -> TASK-102 -> TASK-103)
        MvcResult orderedRes = mockMvc.perform(get("/api/projects/" + projectId + "/tasks/ordered")
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode ordered = objectMapper.readTree(orderedRes.getResponse().getContentAsString());
        assertEquals("TASK-101", ordered.get(0).get("taskKey").asText());
        assertEquals("TASK-102", ordered.get(1).get("taskKey").asText());

        // Prerequisite enforcement: TASK-102 cannot run before TASK-101 completes
        mockMvc.perform(post("/api/projects/" + projectId + "/runs")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskKey\":\"TASK-102\",\"dryRun\":false}"))
                .andExpect(status().isBadRequest());

        // Trigger Dry Run for TASK-101
        MvcResult dryRunRes = mockMvc.perform(post("/api/projects/" + projectId + "/runs")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskKey\":\"TASK-101\",\"dryRun\":true}"))
                .andExpect(status().isAccepted())
                .andReturn();
        long dryRunId = objectMapper.readTree(dryRunRes.getResponse().getContentAsString()).get("id").asLong();
        JsonNode dryRunFinal = pollUntilTerminalOrApproval(dryRunId, ownerToken);
        assertEquals("DRY_RUN_COMPLETE", dryRunFinal.get("status").asText());
        assertTrue(dryRunFinal.get("patch").get("unifiedDiff").asText().contains("percentage"));

        // Trigger Live Run for TASK-101 -> executes real Maven tests in isolated workspace
        MvcResult liveRunRes = mockMvc.perform(post("/api/projects/" + projectId + "/runs")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskKey\":\"TASK-101\",\"dryRun\":false}"))
                .andExpect(status().isAccepted())
                .andReturn();
        long liveRunId = objectMapper.readTree(liveRunRes.getResponse().getContentAsString()).get("id").asLong();
        JsonNode liveRunAwaiting = pollUntilTerminalOrApproval(liveRunId, ownerToken);
        assertEquals("AWAITING_APPROVAL", liveRunAwaiting.get("status").asText());
        assertEquals(0, liveRunAwaiting.get("testExitCode").asInt());
        assertTrue(liveRunAwaiting.get("testOutputLog").asText().contains("Tests run:"));

        // Duplicate Run Guard: running TASK-101 again returns 409 Conflict
        mockMvc.perform(post("/api/projects/" + projectId + "/runs")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskKey\":\"TASK-101\",\"dryRun\":false}"))
                .andExpect(status().isConflict());

        // SSE endpoint accepts query token and streams event-stream
        mockMvc.perform(get("/api/runs/" + liveRunId + "/events?token=" + reviewerToken))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));

        // RBAC: OWNER cannot approve PR (403)
        mockMvc.perform(post("/api/runs/" + liveRunId + "/approve")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"self-approve\"}"))
                .andExpect(status().isForbidden());

        // REVIEWER approves Draft PR
        MvcResult approvedRes = mockMvc.perform(post("/api/runs/" + liveRunId + "/approve")
                        .header("Authorization", "Bearer " + reviewerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comment\":\"LGTM, tests passed\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode approved = objectMapper.readTree(approvedRes.getResponse().getContentAsString());
        assertEquals("PR_CREATED", approved.get("status").asText());
        assertTrue(approved.get("prDraft").asBoolean());
        assertTrue(approved.get("prNumber").asInt() > 0);

        // RBAC: OWNER cannot activate global kill switch (403), ADMIN can (200)
        mockMvc.perform(post("/api/admin/kill-switch/activate")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"test\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/kill-switch/activate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Maintenance window\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.globalActive").value(true));

        // Active kill switch blocks new runs with 503
        mockMvc.perform(post("/api/projects/" + projectId + "/runs")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskKey\":\"TASK-102\",\"dryRun\":false}"))
                .andExpect(status().isServiceUnavailable());

        // Deactivate kill switch
        mockMvc.perform(post("/api/admin/kill-switch/deactivate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Resumed\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.globalActive").value(false));
    }

    private String login(String username, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode pollUntilTerminalOrApproval(long runId, String token) throws Exception {
        for (int i = 0; i < 120; i++) {
            MvcResult res = mockMvc.perform(get("/api/runs/" + runId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode node = objectMapper.readTree(res.getResponse().getContentAsString());
            String status = node.get("status").asText();
            if ("AWAITING_APPROVAL".equals(status)
                    || "DRY_RUN_COMPLETE".equals(status)
                    || "FAILED".equals(status)
                    || "KILLED".equals(status)
                    || "PR_CREATED".equals(status)) {
                return node;
            }
            Thread.sleep(500);
        }
        fail("Timed out waiting for run #" + runId);
        return null;
    }
}
