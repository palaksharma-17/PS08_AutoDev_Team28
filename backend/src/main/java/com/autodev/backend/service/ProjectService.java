package com.autodev.backend.service;

import com.autodev.backend.dto.AutoDevDtos.*;
import com.autodev.backend.exception.AutoDevExceptions.BadRequestException;
import com.autodev.backend.exception.AutoDevExceptions.ResourceNotFoundException;
import com.autodev.backend.model.Project;
import com.autodev.backend.model.TaskItem;
import com.autodev.backend.model.TaskStatus;
import com.autodev.backend.repository.ProjectRepository;
import com.autodev.backend.repository.TaskItemRepository;
import com.autodev.backend.service.TaskSchemaValidatorService.ValidationOutcome;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final TaskItemRepository taskItemRepository;
    private final TaskSchemaValidatorService validatorService;
    private final TaskOrderingService orderingService;
    private final ObjectMapper objectMapper;

    public ProjectService(
            ProjectRepository projectRepository,
            TaskItemRepository taskItemRepository,
            TaskSchemaValidatorService validatorService,
            TaskOrderingService orderingService,
            ObjectMapper objectMapper) {
        this.projectRepository = projectRepository;
        this.taskItemRepository = taskItemRepository;
        this.validatorService = validatorService;
        this.orderingService = orderingService;
        this.objectMapper = objectMapper;
    }

    public List<ProjectResponse> listProjects() {
        return projectRepository.findAll().stream().map(this::toProjectResponse).toList();
    }

    public ProjectResponse getProject(Long projectId) {
        return toProjectResponse(findProject(projectId));
    }

    @Transactional
    public ProjectResponse createProject(CreateProjectRequest request, String ownerUsername) {
        if (projectRepository.findByRepoOwnerAndRepoName(request.repoOwner().trim(), request.repoName().trim()).isPresent()) {
            throw new BadRequestException("Project already exists for " + request.repoOwner() + "/" + request.repoName());
        }
        Project project = new Project();
        project.setName(request.name().trim());
        project.setRepoOwner(request.repoOwner().trim());
        project.setRepoName(request.repoName().trim());
        project.setRepoUrl(request.repoUrl());
        project.setLocalRepoPath(request.localRepoPath().trim());
        project.setDefaultBranch(
                request.defaultBranch() == null || request.defaultBranch().isBlank() ? "main" : request.defaultBranch().trim()
        );
        project.setMaxFilesPerPatch(request.maxFilesPerPatch() == null ? 5 : request.maxFilesPerPatch());
        project.setMaxDiffLines(request.maxDiffLines() == null ? 250 : request.maxDiffLines());
        project.setCommandTimeoutSeconds(request.commandTimeoutSeconds() == null ? 60 : request.commandTimeoutSeconds());
        project.setOwnerUsername(ownerUsername);
        return toProjectResponse(projectRepository.save(project));
    }

    public TaskValidationResponse validateTasksManifest(Long projectId, String rawTasksJson) {
        findProject(projectId);
        Set<String> existingKeys = taskItemRepository.findByProjectIdOrderByPriorityAscTaskKeyAsc(projectId)
                .stream()
                .map(TaskItem::getTaskKey)
                .collect(Collectors.toSet());
        ValidationOutcome outcome = validatorService.validateManifest(rawTasksJson, existingKeys);
        if (!outcome.valid()) {
            return new TaskValidationResponse(false, outcome.errors(), List.of());
        }
        try {
            List<OrderedTaskStep> ordered = orderingService.orderParsedTasks(outcome.tasks());
            return new TaskValidationResponse(true, List.of(), ordered);
        } catch (BadRequestException ex) {
            return new TaskValidationResponse(false, List.of(ex.getMessage()), List.of());
        }
    }

    @Transactional
    public List<TaskResponse> importTasksManifest(Long projectId, String rawTasksJson) {
        findProject(projectId);
        Set<String> existingKeys = taskItemRepository.findByProjectIdOrderByPriorityAscTaskKeyAsc(projectId)
                .stream()
                .map(TaskItem::getTaskKey)
                .collect(Collectors.toSet());
        ValidationOutcome outcome = validatorService.validateManifest(rawTasksJson, existingKeys);
        if (!outcome.valid()) {
            throw new BadRequestException("tasks.json validation failed", outcome.errors());
        }

        // Verify topological ordering before saving
        orderingService.orderParsedTasks(outcome.tasks());

        List<TaskResponse> savedTasks = new ArrayList<>();
        for (ParsedTaskDto dto : outcome.tasks()) {
            TaskItem item = taskItemRepository.findByProjectIdAndTaskKey(projectId, dto.id())
                    .orElseGet(TaskItem::new);
            item.setProjectId(projectId);
            item.setTaskKey(dto.id());
            item.setTitle(dto.title());
            item.setDescription(dto.description());
            item.setPriority(dto.priority());
            item.setChangeType(dto.changeType());
            item.setPrerequisitesJson(writeJson(dto.prerequisites()));
            item.setTargetFilesJson(writeJson(dto.targetFiles()));
            item.setChangeSpecJson(writeJson(dto.changes()));
            item.setContentHash(dto.contentHash());
            if (item.getId() == null) {
                item.setStatus(TaskStatus.PENDING);
            }
            savedTasks.add(toTaskResponse(taskItemRepository.save(item)));
        }
        return savedTasks;
    }

    public List<TaskResponse> listTasks(Long projectId) {
        findProject(projectId);
        return taskItemRepository.findByProjectIdOrderByPriorityAscTaskKeyAsc(projectId).stream()
                .map(this::toTaskResponse)
                .toList();
    }

    public List<OrderedTaskStep> getOrderedTasks(Long projectId) {
        findProject(projectId);
        List<TaskItem> tasks = taskItemRepository.findByProjectIdOrderByPriorityAscTaskKeyAsc(projectId);
        return orderingService.orderStoredTasks(tasks);
    }

    public Project findProject(Long projectId) {
        return projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found: " + projectId));
    }

    public ProjectResponse toProjectResponse(Project p) {
        return new ProjectResponse(
                p.getId(), p.getName(), p.getRepoOwner(), p.getRepoName(), p.getRepoUrl(),
                p.getLocalRepoPath(), p.getDefaultBranch(), p.getMaxFilesPerPatch(),
                p.getMaxDiffLines(), p.getCommandTimeoutSeconds(), p.isKillSwitchActive(),
                p.getOwnerUsername(), p.getCreatedAt(), p.getUpdatedAt()
        );
    }

    public TaskResponse toTaskResponse(TaskItem t) {
        return new TaskResponse(
                t.getId(), t.getProjectId(), t.getTaskKey(), t.getTitle(), t.getDescription(),
                t.getPriority(), t.getChangeType(),
                readStringList(t.getPrerequisitesJson()),
                readStringList(t.getTargetFilesJson()),
                t.getContentHash(), t.getStatus(), t.getCreatedAt()
        );
    }

    private List<String> readStringList(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (IOException ex) {
            return List.of();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (IOException ex) {
            return "[]";
        }
    }
}
