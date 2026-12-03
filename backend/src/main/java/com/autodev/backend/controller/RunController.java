package com.autodev.backend.controller;

import com.autodev.backend.dto.AutoDevDtos.*;
import com.autodev.backend.service.KillSwitchService;
import com.autodev.backend.service.RunOrchestratorService;
import com.autodev.backend.service.SseRunStreamService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api")
public class RunController {

    private final RunOrchestratorService runOrchestratorService;
    private final SseRunStreamService sseService;
    private final KillSwitchService killSwitchService;

    public RunController(
            RunOrchestratorService runOrchestratorService,
            SseRunStreamService sseService,
            KillSwitchService killSwitchService) {
        this.runOrchestratorService = runOrchestratorService;
        this.sseService = sseService;
        this.killSwitchService = killSwitchService;
    }

    @PostMapping("/projects/{id}/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public RunResponse triggerRun(
            @PathVariable Long id,
            @RequestBody(required = false) TriggerRunRequest request,
            Authentication authentication) {
        TriggerRunRequest effective = request == null
                ? new TriggerRunRequest(null, null, false, false, false)
                : request;
        return runOrchestratorService.triggerRun(id, effective, authentication.getName());
    }

    @GetMapping("/projects/{id}/runs")
    public List<RunResponse> listProjectRuns(@PathVariable Long id) {
        return runOrchestratorService.listRunsForProject(id);
    }

    @GetMapping("/runs")
    public List<RunResponse> listAllRuns() {
        return runOrchestratorService.listAllRuns();
    }

    @GetMapping("/runs/{id}")
    public RunResponse getRun(@PathVariable Long id) {
        return runOrchestratorService.getRun(id);
    }

    @GetMapping(value = "/runs/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamRunEvents(@PathVariable Long id) {
        RunResponse run = runOrchestratorService.getRun(id);
        return sseService.subscribe(id, run.status().name(), run.logsText());
    }

    @PostMapping("/runs/{id}/approve")
    @PreAuthorize("hasAnyRole('REVIEWER', 'ADMIN')")
    public RunResponse approveRun(
            @PathVariable Long id,
            @RequestBody(required = false) ApprovalActionRequest request,
            Authentication authentication) {
        String role = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .findFirst()
                .orElse("ROLE_REVIEWER")
                .replace("ROLE_", "");
        String comment = request == null ? null : request.comment();
        return runOrchestratorService.approveRun(id, authentication.getName(), role, comment);
    }

    @PostMapping("/runs/{id}/reject")
    @PreAuthorize("hasAnyRole('REVIEWER', 'ADMIN')")
    public RunResponse rejectRun(
            @PathVariable Long id,
            @RequestBody(required = false) ApprovalActionRequest request,
            Authentication authentication) {
        String role = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .findFirst()
                .orElse("ROLE_REVIEWER")
                .replace("ROLE_", "");
        String comment = request == null ? null : request.comment();
        return runOrchestratorService.rejectRun(id, authentication.getName(), role, comment);
    }

    @PostMapping("/runs/{id}/kill")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public RunResponse killRun(
            @PathVariable Long id,
            @RequestBody(required = false) KillSwitchRequest request,
            Authentication authentication) {
        String reason = request == null ? null : request.reason();
        return runOrchestratorService.toRunResponse(
                killSwitchService.killSingleRun(id, reason, authentication.getName())
        );
    }
}
