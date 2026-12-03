package com.autodev.backend.service;

import com.autodev.backend.dto.AutoDevDtos.ParsedTaskDto;
import com.autodev.backend.dto.AutoDevDtos.TaskChangeOp;
import com.autodev.backend.exception.AutoDevExceptions.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.networknt.schema.ValidationMessage;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Validates tasks.json payloads against the JSON Schema and enforces safety invariants
 * (unique IDs, relative path hygiene, valid change anchors, and prerequisite references).
 */
@Service
public class TaskSchemaValidatorService {

    private static final Set<String> ANCHORED_OPS = Set.of("INSERT_BEFORE", "INSERT_AFTER", "REPLACE");
    private static final List<String> FORBIDDEN_PATH_PREFIXES = List.of(".git/", ".github/", ".env");

    private final ObjectMapper objectMapper;
    private final JsonSchema jsonSchema;

    public TaskSchemaValidatorService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.jsonSchema = loadSchema();
    }

    private JsonSchema loadSchema() {
        try (InputStream is = new ClassPathResource("schemas/tasks-schema.json").getInputStream()) {
            JsonNode schemaNode = objectMapper.readTree(is);
            JsonSchemaFactory factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
            return factory.getSchema(schemaNode);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to load tasks-schema.json", ex);
        }
    }

    public ValidationOutcome validateManifest(String rawTasksJson, Set<String> existingProjectTaskKeys) {
        List<String> errors = new ArrayList<>();
        JsonNode root;
        try {
            root = objectMapper.readTree(rawTasksJson);
        } catch (IOException ex) {
            return new ValidationOutcome(false, List.of("Malformed JSON: " + ex.getMessage()), List.of());
        }

        Set<ValidationMessage> schemaViolations = jsonSchema.validate(root);
        for (ValidationMessage msg : schemaViolations) {
            errors.add("Schema violation: " + msg.getMessage());
        }
        if (!errors.isEmpty()) {
            return new ValidationOutcome(false, errors, List.of());
        }

        List<ParsedTaskDto> parsedTasks = new ArrayList<>();
        Set<String> manifestIds = new LinkedHashSet<>();

        for (JsonNode taskNode : root.get("tasks")) {
            String id = taskNode.get("id").asText().trim();
            if (!manifestIds.add(id)) {
                errors.add("Duplicate task id in tasks.json: " + id);
            }

            List<String> prerequisites = readStringArray(taskNode.get("prerequisites"));
            List<String> targetFiles = readStringArray(taskNode.get("targetFiles"));
            for (String target : targetFiles) {
                validateSafeRelativePath(id, target, errors);
            }

            List<TaskChangeOp> changes = new ArrayList<>();
            for (JsonNode changeNode : taskNode.get("changes")) {
                String file = changeNode.get("file").asText().trim();
                String op = changeNode.get("operation").asText().trim();
                String anchor = changeNode.hasNonNull("anchor") ? changeNode.get("anchor").asText() : null;
                String content = changeNode.get("content").asText();

                validateSafeRelativePath(id, file, errors);
                if (ANCHORED_OPS.contains(op) && (anchor == null || anchor.isBlank())) {
                    errors.add("Task " + id + " operation " + op + " on " + file + " requires a non-empty anchor");
                }
                changes.add(new TaskChangeOp(file, op, anchor, content));
            }

            if (targetFiles.isEmpty()) {
                targetFiles = changes.stream().map(TaskChangeOp::file).distinct().toList();
            }

            String title = taskNode.get("title").asText().trim();
            String description = taskNode.get("description").asText().trim();
            int priority = taskNode.get("priority").asInt();
            String changeType = taskNode.get("changeType").asText().trim();
            String hash = computeTaskHash(id, title, description, priority, prerequisites, changes);

            parsedTasks.add(new ParsedTaskDto(
                    id, title, description, priority, prerequisites, targetFiles, changeType, changes, hash
            ));
        }

        Set<String> allKnownIds = new HashSet<>(manifestIds);
        if (existingProjectTaskKeys != null) {
            allKnownIds.addAll(existingProjectTaskKeys);
        }
        for (ParsedTaskDto task : parsedTasks) {
            for (String prereq : task.prerequisites()) {
                if (prereq.equals(task.id())) {
                    errors.add("Task " + task.id() + " cannot list itself as a prerequisite");
                } else if (!allKnownIds.contains(prereq)) {
                    errors.add("Task " + task.id() + " references unknown prerequisite: " + prereq);
                }
            }
        }

        return new ValidationOutcome(errors.isEmpty(), errors, parsedTasks);
    }

    public ParsedTaskDto requireValidSingleManifest(String rawTasksJson) {
        ValidationOutcome outcome = validateManifest(rawTasksJson, Set.of());
        if (!outcome.valid()) {
            throw new BadRequestException("tasks.json validation failed", outcome.errors());
        }
        return outcome.tasks().getFirst();
    }

    public static void validateSafeRelativePath(String taskId, String path, List<String> errors) {
        String normalized = path.replace('\\', '/').trim();
        if (normalized.isEmpty()) {
            errors.add("Task " + taskId + " contains an empty file path");
            return;
        }
        if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*")) {
            errors.add("Task " + taskId + " path must be relative: " + path);
            return;
        }
        if (normalized.contains("..")) {
            errors.add("Task " + taskId + " path cannot contain '..' traversal: " + path);
            return;
        }
        String lower = normalized.toLowerCase(Locale.ROOT);
        for (String forbidden : FORBIDDEN_PATH_PREFIXES) {
            if (lower.startsWith(forbidden) || lower.endsWith(".pem") || lower.endsWith(".key")) {
                errors.add("Task " + taskId + " targets protected file path: " + path);
                return;
            }
        }
    }

    private List<String> readStringArray(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> list = new ArrayList<>();
        node.forEach(item -> list.add(item.asText().trim()));
        return list;
    }

    public String computeTaskHash(
            String id,
            String title,
            String description,
            int priority,
            List<String> prerequisites,
            List<TaskChangeOp> changes) {
        try {
            String canonical = objectMapper.writeValueAsString(Map.of(
                    "id", id,
                    "title", title,
                    "description", description,
                    "priority", priority,
                    "prerequisites", prerequisites,
                    "changes", changes
            ));
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Failed to hash task content", ex);
        }
    }

    public record ValidationOutcome(boolean valid, List<String> errors, List<ParsedTaskDto> tasks) {
    }
}
