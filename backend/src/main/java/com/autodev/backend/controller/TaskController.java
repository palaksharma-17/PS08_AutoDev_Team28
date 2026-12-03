package com.autodev.backend.controller;

import com.autodev.backend.dto.AutoDevDtos.OrderedTaskStep;
import com.autodev.backend.dto.AutoDevDtos.TaskResponse;
import com.autodev.backend.dto.AutoDevDtos.TaskValidationResponse;
import com.autodev.backend.service.ProjectService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/projects/{projectId}/tasks")
public class TaskController {

    private final ProjectService projectService;

    public TaskController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping("/validate")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public TaskValidationResponse validateTasksJson(
            @PathVariable Long projectId,
            @RequestBody String rawTasksJson) {
        return projectService.validateTasksManifest(projectId, rawTasksJson);
    }

    @PostMapping("/import")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public List<TaskResponse> importTasksJson(
            @PathVariable Long projectId,
            @RequestBody String rawTasksJson) {
        return projectService.importTasksManifest(projectId, rawTasksJson);
    }

    @GetMapping
    public List<TaskResponse> listTasks(@PathVariable Long projectId) {
        return projectService.listTasks(projectId);
    }

    @GetMapping("/ordered")
    public List<OrderedTaskStep> getOrderedTasks(@PathVariable Long projectId) {
        return projectService.getOrderedTasks(projectId);
    }
}
