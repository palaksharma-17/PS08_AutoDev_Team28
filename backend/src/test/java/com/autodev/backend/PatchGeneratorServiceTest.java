package com.autodev.backend;

import com.autodev.backend.model.Project;
import com.autodev.backend.model.TaskItem;
import com.autodev.backend.service.PatchGeneratorService;
import com.autodev.backend.service.PatchGeneratorService.PatchPlanResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PatchGeneratorServiceTest {

    private final PatchGeneratorService service = new PatchGeneratorService(new ObjectMapper());

    @Test
    void generatesBoundedUnifiedDiffAndEnforcesLineLimit(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("Sample.java");
        Files.writeString(file, "class Sample {\n    // HOOK\n}\n");

        Project project = new Project();
        project.setMaxFilesPerPatch(2);
        project.setMaxDiffLines(20);

        TaskItem task = new TaskItem();
        task.setTaskKey("T-1");
        task.setChangeSpecJson("""
                [
                  {
                    "file": "Sample.java",
                    "operation": "INSERT_BEFORE",
                    "anchor": "    // HOOK",
                    "content": "    int value() { return 42; }\\n"
                  }
                ]
                """);

        PatchPlanResult result = service.generatePatch(project, task, tempDir);
        assertTrue(result.bounded());
        assertEquals(1, result.fileCount());
        assertTrue(result.unifiedDiff().contains("--- a/Sample.java"));
        assertTrue(result.unifiedDiff().contains("+    int value() { return 42; }"));

        project.setMaxDiffLines(0);
        PatchPlanResult overLimit = service.generatePatch(project, task, tempDir);
        assertFalse(overLimit.bounded());
        assertTrue(overLimit.boundaryViolationReason().contains("exceeding limit"));
    }
}
