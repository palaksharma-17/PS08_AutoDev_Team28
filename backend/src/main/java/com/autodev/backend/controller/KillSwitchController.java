package com.autodev.backend.controller;

import com.autodev.backend.dto.AutoDevDtos.KillSwitchRequest;
import com.autodev.backend.dto.AutoDevDtos.KillSwitchResponse;
import com.autodev.backend.service.KillSwitchService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class KillSwitchController {

    private final KillSwitchService killSwitchService;

    public KillSwitchController(KillSwitchService killSwitchService) {
        this.killSwitchService = killSwitchService;
    }

    @GetMapping("/kill-switch")
    public KillSwitchResponse status() {
        return killSwitchService.getGlobalStatus();
    }

    @PostMapping("/admin/kill-switch/activate")
    @PreAuthorize("hasRole('ADMIN')")
    public KillSwitchResponse activate(
            @RequestBody(required = false) KillSwitchRequest request,
            Authentication authentication) {
        String reason = request == null ? null : request.reason();
        return killSwitchService.activateGlobal(reason, authentication.getName());
    }

    @PostMapping("/admin/kill-switch/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    public KillSwitchResponse deactivate(
            @RequestBody(required = false) KillSwitchRequest request,
            Authentication authentication) {
        String reason = request == null ? null : request.reason();
        return killSwitchService.deactivateGlobal(reason, authentication.getName());
    }
}
