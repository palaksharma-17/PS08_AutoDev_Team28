package com.autodev.backend.controller;

import com.autodev.backend.dto.AutoDevDtos.*;
import com.autodev.backend.model.Project;
import com.autodev.backend.service.KillSwitchService;
import com.autodev.backend.service.ProjectService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projectService;
    private final KillSwitchService killSwitchService;

    public ProjectController(ProjectService projectService, KillSwitchService killSwitchService) {
        this.projectService = projectService;
        this.killSwitchService = killSwitchService;
    }

    @GetMapping
    public List<ProjectResponse> listProjects() {
        return projectService.listProjects();
    }

    @GetMapping("/{id}")
    public ProjectResponse getProject(@PathVariable Long id) {
        return projectService.getProject(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ProjectResponse createProject(
            @Valid @RequestBody CreateProjectRequest request,
            Authentication authentication) {
        return projectService.createProject(request, authentication.getName());
    }

    @PostMapping("/{id}/kill-switch")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ProjectResponse toggleProjectKillSwitch(
            @PathVariable Long id,
            @RequestParam(defaultValue = "true") boolean active,
            @RequestBody(required = false) KillSwitchRequest request,
            Authentication authentication) {
        String reason = request == null ? null : request.reason();
        Project updated = killSwitchService.setProjectKillSwitch(id, active, reason, authentication.getName());
        return projectService.toProjectResponse(updated);
    }
}
