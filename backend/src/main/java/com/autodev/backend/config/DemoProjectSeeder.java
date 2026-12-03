package com.autodev.backend.config;

import com.autodev.backend.model.Project;
import com.autodev.backend.repository.ProjectRepository;
import com.autodev.backend.repository.TaskItemRepository;
import com.autodev.backend.service.ProjectService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Imports the bundled sample-tasks.json into the seeded Demo Calculator Service project
 * if it currently has zero tasks, making the demo checklist ready out of the box.
 */
@Component
public class DemoProjectSeeder implements ApplicationRunner {

    private final ProjectRepository projectRepository;
    private final TaskItemRepository taskItemRepository;
    private final ProjectService projectService;

    public DemoProjectSeeder(
            ProjectRepository projectRepository,
            TaskItemRepository taskItemRepository,
            ProjectService projectService) {
        this.projectRepository = projectRepository;
        this.taskItemRepository = taskItemRepository;
        this.projectService = projectService;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        Project demo = projectRepository.findByRepoOwnerAndRepoName("autodev-demo", "calculator-service")
                .orElse(null);
        if (demo == null) {
            return;
        }
        if (!taskItemRepository.findByProjectIdOrderByPriorityAscTaskKeyAsc(demo.getId()).isEmpty()) {
            return;
        }
        ClassPathResource seedResource = new ClassPathResource("db/seed/sample-tasks.json");
        if (seedResource.exists()) {
            String rawTasksJson = new String(seedResource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            projectService.importTasksManifest(demo.getId(), rawTasksJson);
        }
    }
}
