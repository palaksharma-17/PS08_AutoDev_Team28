package com.autodev.backend;

import com.autodev.backend.dto.AutoDevDtos.OrderedTaskStep;
import com.autodev.backend.exception.AutoDevExceptions.BadRequestException;
import com.autodev.backend.service.TaskOrderingService;
import com.autodev.backend.service.TaskSchemaValidatorService;
import com.autodev.backend.service.TaskSchemaValidatorService.ValidationOutcome;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TaskOrderingAndSchemaTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TaskSchemaValidatorService validator = new TaskSchemaValidatorService(objectMapper);
    private final TaskOrderingService orderingService = new TaskOrderingService(objectMapper);

    @Test
    void validatesAndOrdersByPrerequisitesThenPriority() {
        String json = """
                {
                  "tasks": [
                    {
                      "id": "T-LOW-FIRST",
                      "title": "High priority but blocked",
                      "description": "Depends on T-BASE",
                      "priority": 1,
                      "prerequisites": ["T-BASE"],
                      "changeType": "ADD_METHOD",
                      "changes": [{"file": "src/App.java", "operation": "APPEND", "content": "// a"}]
                    },
                    {
                      "id": "T-BASE",
                      "title": "Base task",
                      "description": "No prerequisites",
                      "priority": 5,
                      "prerequisites": [],
                      "changeType": "ADD_METHOD",
                      "changes": [{"file": "src/App.java", "operation": "APPEND", "content": "// base"}]
                    },
                    {
                      "id": "T-PEER",
                      "title": "Independent higher priority task",
                      "description": "Runs before T-BASE",
                      "priority": 2,
                      "prerequisites": [],
                      "changeType": "ADD_METHOD",
                      "changes": [{"file": "src/Other.java", "operation": "APPEND", "content": "// peer"}]
                    }
                  ]
                }
                """;

        ValidationOutcome outcome = validator.validateManifest(json, Set.of());
        assertTrue(outcome.valid(), () -> "Errors: " + outcome.errors());

        List<OrderedTaskStep> ordered = orderingService.orderParsedTasks(outcome.tasks());
        assertEquals(List.of("T-PEER", "T-BASE", "T-LOW-FIRST"),
                ordered.stream().map(OrderedTaskStep::taskKey).toList());
    }

    @Test
    void rejectsPathTraversalAndCycles() {
        String traversalJson = """
                {
                  "tasks": [
                    {
                      "id": "T-EVIL",
                      "title": "Traversal attempt",
                      "description": "Attempts parent directory escape",
                      "priority": 1,
                      "changeType": "CUSTOM_PATCH",
                      "changes": [{"file": "../secrets.txt", "operation": "CREATE", "content": "x"}]
                    }
                  ]
                }
                """;

        ValidationOutcome traversalOutcome = validator.validateManifest(traversalJson, Set.of());
        assertFalse(traversalOutcome.valid());
        assertTrue(traversalOutcome.errors().stream().anyMatch(e -> e.contains("..")));

        String cyclicJson = """
                {
                  "tasks": [
                    {
                      "id": "TASK-A",
                      "title": "Task A",
                      "description": "Depends on TASK-B",
                      "priority": 1,
                      "prerequisites": ["TASK-B"],
                      "changeType": "ADD_METHOD",
                      "changes": [{"file": "src/A.java", "operation": "CREATE", "content": "class A {}"}]
                    },
                    {
                      "id": "TASK-B",
                      "title": "Task B",
                      "description": "Depends on TASK-A",
                      "priority": 2,
                      "prerequisites": ["TASK-A"],
                      "changeType": "ADD_METHOD",
                      "changes": [{"file": "src/B.java", "operation": "CREATE", "content": "class B {}"}]
                    }
                  ]
                }
                """;

        ValidationOutcome cyclicOutcome = validator.validateManifest(cyclicJson, Set.of());
        assertTrue(cyclicOutcome.valid());
        assertThrows(BadRequestException.class, () -> orderingService.orderParsedTasks(cyclicOutcome.tasks()));
    }
}
