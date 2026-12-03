package com.autodev.backend.service;

import com.autodev.backend.dto.AutoDevDtos.OrderedTaskStep;
import com.autodev.backend.dto.AutoDevDtos.ParsedTaskDto;
import com.autodev.backend.exception.AutoDevExceptions.BadRequestException;
import com.autodev.backend.model.TaskItem;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.*;

/**
 * Orders tasks deterministically by prerequisite dependencies (topological sort)
 * and priority rank (lowest numeric priority value executes first).
 */
@Service
public class TaskOrderingService {

    private final ObjectMapper objectMapper;

    public TaskOrderingService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<OrderedTaskStep> orderParsedTasks(List<ParsedTaskDto> tasks) {
        List<OrderNode> nodes = tasks.stream()
                .map(t -> new OrderNode(
                        t.id(),
                        t.title(),
                        t.priority(),
                        t.prerequisites(),
                        t.changeType(),
                        "PENDING",
                        t.contentHash()
                ))
                .toList();
        return topologicalPrioritySort(nodes);
    }

    public List<OrderedTaskStep> orderStoredTasks(List<TaskItem> tasks) {
        List<OrderNode> nodes = tasks.stream()
                .map(t -> new OrderNode(
                        t.getTaskKey(),
                        t.getTitle(),
                        t.getPriority(),
                        parsePrerequisites(t.getPrerequisitesJson()),
                        t.getChangeType(),
                        t.getStatus().name(),
                        t.getContentHash()
                ))
                .toList();
        return topologicalPrioritySort(nodes);
    }

    public List<String> parsePrerequisites(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (IOException ex) {
            return List.of();
        }
    }

    private List<OrderedTaskStep> topologicalPrioritySort(List<OrderNode> nodes) {
        Map<String, OrderNode> nodeByKey = new LinkedHashMap<>();
        Map<String, Integer> inDegree = new HashMap<>();
        Map<String, List<String>> dependents = new HashMap<>();

        for (OrderNode node : nodes) {
            nodeByKey.put(node.taskKey(), node);
            inDegree.put(node.taskKey(), 0);
            dependents.put(node.taskKey(), new ArrayList<>());
        }

        for (OrderNode node : nodes) {
            for (String prereq : node.prerequisites()) {
                if (nodeByKey.containsKey(prereq)) {
                    dependents.get(prereq).add(node.taskKey());
                    inDegree.compute(node.taskKey(), (k, v) -> (v == null ? 0 : v) + 1);
                }
            }
        }

        PriorityQueue<OrderNode> ready = new PriorityQueue<>(
                Comparator.comparingInt(OrderNode::priority).thenComparing(OrderNode::taskKey)
        );
        for (OrderNode node : nodes) {
            if (inDegree.get(node.taskKey()) == 0) {
                ready.offer(node);
            }
        }

        List<OrderedTaskStep> ordered = new ArrayList<>();
        int stepIndex = 1;
        while (!ready.isEmpty()) {
            OrderNode current = ready.poll();
            ordered.add(new OrderedTaskStep(
                    stepIndex++,
                    current.taskKey(),
                    current.title(),
                    current.priority(),
                    current.prerequisites(),
                    current.changeType(),
                    current.status(),
                    current.contentHash()
            ));
            for (String depKey : dependents.get(current.taskKey())) {
                int remaining = inDegree.compute(depKey, (k, v) -> v - 1);
                if (remaining == 0) {
                    ready.offer(nodeByKey.get(depKey));
                }
            }
        }

        if (ordered.size() != nodes.size()) {
            Set<String> processed = new HashSet<>();
            ordered.forEach(step -> processed.add(step.taskKey()));
            List<String> cycleNodes = nodes.stream()
                    .map(OrderNode::taskKey)
                    .filter(key -> !processed.contains(key))
                    .toList();
            throw new BadRequestException(
                    "Cyclic prerequisites detected among tasks: " + String.join(", ", cycleNodes),
                    cycleNodes
            );
        }

        return ordered;
    }

    private record OrderNode(
            String taskKey,
            String title,
            int priority,
            List<String> prerequisites,
            String changeType,
            String status,
            String contentHash
    ) {
    }
}
