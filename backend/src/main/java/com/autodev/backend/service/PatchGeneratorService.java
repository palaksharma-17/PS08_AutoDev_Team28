package com.autodev.backend.service;

import com.autodev.backend.dto.AutoDevDtos.TaskChangeOp;
import com.autodev.backend.model.Project;
import com.autodev.backend.model.TaskItem;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.difflib.DiffUtils;
import com.github.difflib.UnifiedDiffUtils;
import com.github.difflib.patch.AbstractDelta;
import com.github.difflib.patch.Patch;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Generates bounded structured patches against an isolated workspace snapshot
 * and produces a unified diff with strict file-count and diff-line guardrails.
 */
@Service
public class PatchGeneratorService {

    private final ObjectMapper objectMapper;

    public PatchGeneratorService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public PatchPlanResult generatePatch(Project project, TaskItem task, Path workspaceDir) throws IOException {
        List<TaskChangeOp> changeOps = objectMapper.readValue(task.getChangeSpecJson(), new TypeReference<>() {});
        Map<String, String> originalContents = new LinkedHashMap<>();
        Map<String, String> updatedContents = new LinkedHashMap<>();
        List<String> filesChanged = new ArrayList<>();

        for (TaskChangeOp op : changeOps) {
            List<String> pathErrors = new ArrayList<>();
            TaskSchemaValidatorService.validateSafeRelativePath(task.getTaskKey(), op.file(), pathErrors);
            if (!pathErrors.isEmpty()) {
                return PatchPlanResult.rejected(String.join("; ", pathErrors), filesChanged, "", "[]");
            }

            String relPath = op.file().replace('\\', '/');
            Path target = workspaceDir.resolve(relPath).normalize();
            if (!target.startsWith(workspaceDir.normalize())) {
                return PatchPlanResult.rejected("Path escapes isolated workspace: " + relPath, filesChanged, "", "[]");
            }

            String current = updatedContents.computeIfAbsent(relPath, k -> {
                if (Files.exists(target)) {
                    try {
                        String text = Files.readString(target, StandardCharsets.UTF_8);
                        originalContents.put(relPath, text);
                        return text;
                    } catch (IOException ex) {
                        throw new IllegalStateException("Unable to read target file: " + relPath, ex);
                    }
                }
                originalContents.put(relPath, "");
                return "";
            });

            String nextContent = applyOperation(relPath, current, op);
            updatedContents.put(relPath, nextContent);
            if (!filesChanged.contains(relPath)) {
                filesChanged.add(relPath);
            }
        }

        StringBuilder unifiedDiffBuilder = new StringBuilder();
        int linesAdded = 0;
        int linesRemoved = 0;

        for (String relPath : filesChanged) {
            List<String> originalLines = splitLines(originalContents.getOrDefault(relPath, ""));
            List<String> revisedLines = splitLines(updatedContents.getOrDefault(relPath, ""));
            Patch<String> patch = DiffUtils.diff(originalLines, revisedLines);

            for (AbstractDelta<String> delta : patch.getDeltas()) {
                linesRemoved += delta.getSource().size();
                linesAdded += delta.getTarget().size();
            }

            List<String> unified = UnifiedDiffUtils.generateUnifiedDiff(
                    "a/" + relPath,
                    "b/" + relPath,
                    originalLines,
                    patch,
                    3
            );
            for (String line : unified) {
                unifiedDiffBuilder.append(line).append('\n');
            }
        }

        int totalDiffLines = linesAdded + linesRemoved;
        int fileCount = filesChanged.size();
        String unifiedDiff = unifiedDiffBuilder.toString();
        String hunksJson = objectMapper.writeValueAsString(changeOps);

        if (fileCount > project.getMaxFilesPerPatch()) {
            return new PatchPlanResult(
                    false,
                    "Patch modifies " + fileCount + " files, exceeding limit " + project.getMaxFilesPerPatch(),
                    filesChanged, fileCount, linesAdded, linesRemoved, totalDiffLines,
                    unifiedDiff, hunksJson, updatedContents
            );
        }
        if (totalDiffLines > project.getMaxDiffLines()) {
            return new PatchPlanResult(
                    false,
                    "Patch spans " + totalDiffLines + " changed lines, exceeding limit " + project.getMaxDiffLines(),
                    filesChanged, fileCount, linesAdded, linesRemoved, totalDiffLines,
                    unifiedDiff, hunksJson, updatedContents
            );
        }

        return new PatchPlanResult(
                true, null, filesChanged, fileCount, linesAdded, linesRemoved, totalDiffLines,
                unifiedDiff, hunksJson, updatedContents
        );
    }

    private String applyOperation(String relPath, String current, TaskChangeOp op) {
        return switch (op.operation()) {
            case "CREATE" -> op.content();
            case "APPEND" -> current.endsWith("\n") || current.isEmpty()
                    ? current + op.content()
                    : current + "\n" + op.content();
            case "INSERT_BEFORE" -> {
                int idx = current.indexOf(op.anchor());
                if (idx < 0) {
                    throw new IllegalArgumentException("Anchor not found in " + relPath + ": " + op.anchor());
                }
                yield current.substring(0, idx) + op.content() + current.substring(idx);
            }
            case "INSERT_AFTER" -> {
                int idx = current.indexOf(op.anchor());
                if (idx < 0) {
                    throw new IllegalArgumentException("Anchor not found in " + relPath + ": " + op.anchor());
                }
                int endIdx = idx + op.anchor().length();
                yield current.substring(0, endIdx) + op.content() + current.substring(endIdx);
            }
            case "REPLACE" -> {
                if (!current.contains(op.anchor())) {
                    throw new IllegalArgumentException("Anchor not found in " + relPath + ": " + op.anchor());
                }
                yield current.replace(op.anchor(), op.content());
            }
            default -> throw new IllegalArgumentException("Unsupported patch operation: " + op.operation());
        };
    }

    private List<String> splitLines(String text) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        return Arrays.asList(text.replace("\r\n", "\n").split("\n", -1));
    }

    public record PatchPlanResult(
            boolean bounded,
            String boundaryViolationReason,
            List<String> filesChanged,
            int fileCount,
            int linesAdded,
            int linesRemoved,
            int totalDiffLines,
            String unifiedDiff,
            String structuredHunksJson,
            Map<String, String> updatedFiles
    ) {
        static PatchPlanResult rejected(String reason, List<String> filesChanged, String diff, String hunksJson) {
            return new PatchPlanResult(false, reason, filesChanged, filesChanged.size(), 0, 0, 0, diff, hunksJson, Map.of());
        }
    }
}
