package com.autodev.backend.service;

import com.autodev.backend.model.Project;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * Prepares isolated temporary workspaces and executes ONLY the fixed Maven test command
 * with bounded log capture, wall-clock timeouts, and kill-switch checks.
 */
@Service
public class IsolatedWorkspaceRunnerService {

    private static final String BUILTIN_DEMO_PREFIX = "builtin:demo-repo";

    private final Path workspaceRoot;
    private final int maxLogLines;
    private final int maxLogBytes;
    private final String configuredMavenExecutable;
    private final KillSwitchService killSwitchService;
    private final SseRunStreamService sseService;

    public IsolatedWorkspaceRunnerService(
            @Value("${autodev.workspace.root:${java.io.tmpdir}/autodev-workspaces}") String workspaceRoot,
            @Value("${autodev.workspace.max-log-lines:500}") int maxLogLines,
            @Value("${autodev.workspace.max-log-bytes:65536}") int maxLogBytes,
            @Value("${autodev.maven.executable:}") String configuredMavenExecutable,
            KillSwitchService killSwitchService,
            SseRunStreamService sseService) {
        this.workspaceRoot = Path.of(workspaceRoot).toAbsolutePath().normalize();
        this.maxLogLines = maxLogLines;
        this.maxLogBytes = maxLogBytes;
        this.configuredMavenExecutable = configuredMavenExecutable == null ? "" : configuredMavenExecutable.trim();
        this.killSwitchService = killSwitchService;
        this.sseService = sseService;
    }

    public Path prepareIsolatedWorkspace(Long runId, Project project) throws IOException {
        Files.createDirectories(workspaceRoot);
        Path targetDir = workspaceRoot.resolve("run-" + runId);
        if (Files.exists(targetDir)) {
            deleteDirectory(targetDir);
        }
        Files.createDirectories(targetDir);

        if (BUILTIN_DEMO_PREFIX.equalsIgnoreCase(project.getLocalRepoPath().trim())) {
            copyClasspathDemoRepo(targetDir);
        } else {
            Path sourceDir = Path.of(project.getLocalRepoPath()).toAbsolutePath().normalize();
            if (!Files.isDirectory(sourceDir)) {
                throw new IOException("Project localRepoPath does not exist: " + sourceDir);
            }
            copyLocalDirectory(sourceDir, targetDir);
        }
        return targetDir;
    }

    public void applyPatchFiles(Path workspaceDir, Map<String, String> updatedFiles) throws IOException {
        for (Map.Entry<String, String> entry : updatedFiles.entrySet()) {
            Path destination = workspaceDir.resolve(entry.getKey()).normalize();
            if (!destination.startsWith(workspaceDir.normalize())) {
                throw new IOException("Refusing to write outside isolated workspace: " + entry.getKey());
            }
            Files.createDirectories(destination.getParent());
            Files.writeString(destination, entry.getValue(), StandardCharsets.UTF_8);
        }
    }

    public MavenTestResult executeFixedMavenTests(Long runId, Project project, Path workspaceDir) throws IOException {
        List<String> command = resolveFixedMavenCommand(workspaceDir);
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(workspaceDir.toFile());
        pb.redirectErrorStream(true);

        Process process = pb.start();
        killSwitchService.registerProcess(runId, process);

        StringBuilder output = new StringBuilder();
        int lineCount = 0;
        boolean truncated = false;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            long deadlineMillis = System.currentTimeMillis() + (project.getCommandTimeoutSeconds() * 1000L);
            String line;
            while ((line = reader.readLine()) != null) {
                if (killSwitchService.isRunKilled(runId, project.getId())) {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    process.destroyForcibly();
                    return new MavenTestResult(-1, output.toString(), true, false, "Killed by emergency kill switch");
                }
                if (System.currentTimeMillis() > deadlineMillis) {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    process.destroyForcibly();
                    return new MavenTestResult(124, output.toString(), false, true,
                            "Maven test command timed out after " + project.getCommandTimeoutSeconds() + "s");
                }

                if (lineCount < maxLogLines && output.length() < maxLogBytes) {
                    output.append(line).append('\n');
                    lineCount++;
                } else if (!truncated) {
                    output.append("\n[autodev] Log output truncated at configured limit (")
                            .append(maxLogLines).append(" lines / ").append(maxLogBytes).append(" bytes)\n");
                    truncated = true;
                }
                sseService.publish(runId, "TEST_OUTPUT", Map.of("line", line));
            }

            boolean finished = process.waitFor(Math.max(1, project.getCommandTimeoutSeconds()), TimeUnit.SECONDS);
            if (!finished) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                return new MavenTestResult(124, output.toString(), false, true,
                        "Maven test command timed out after " + project.getCommandTimeoutSeconds() + "s");
            }
            int exitCode = process.exitValue();
            return new MavenTestResult(exitCode, output.toString(), false, false, null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            return new MavenTestResult(-1, output.toString(), true, false, "Interrupted while running Maven tests");
        } finally {
            killSwitchService.unregisterProcess(runId);
        }
    }

    public List<String> resolveFixedMavenCommand(Path workspaceDir) {
        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        String executable = null;

        if (!configuredMavenExecutable.isEmpty() && Files.isExecutable(Path.of(configuredMavenExecutable))) {
            executable = configuredMavenExecutable;
        } else {
            Path wrapper = workspaceDir.resolve(isWindows ? "mvnw.cmd" : "mvnw");
            if (Files.exists(wrapper)) {
                executable = wrapper.toAbsolutePath().toString();
            } else {
                executable = findMavenInPathOrWrapperCache(isWindows);
            }
        }

        if (executable == null) {
            executable = isWindows ? "mvn.cmd" : "mvn";
        }
        return List.of(executable, "test", "-B", "-Dstyle.color=never");
    }

    private String findMavenInPathOrWrapperCache(boolean isWindows) {
        String binaryName = isWindows ? "mvn.cmd" : "mvn";
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
                Path candidate = Path.of(dir, binaryName);
                if (Files.isRegularFile(candidate)) {
                    return candidate.toAbsolutePath().toString();
                }
            }
        }
        Path wrapperDists = Path.of(System.getProperty("user.home"), ".m2", "wrapper", "dists");
        if (Files.isDirectory(wrapperDists)) {
            try (var stream = Files.walk(wrapperDists, 5)) {
                Optional<Path> found = stream
                        .filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().equalsIgnoreCase(binaryName))
                        .findFirst();
                if (found.isPresent()) {
                    return found.get().toAbsolutePath().toString();
                }
            } catch (IOException ignored) {
                // Fall back to default binary name
            }
        }
        return null;
    }

    private void copyClasspathDemoRepo(Path targetDir) throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath*:demo-repo/**/*");
        for (Resource resource : resources) {
            if (!resource.isReadable()) {
                continue;
            }
            String url = resource.getURL().toString();
            int marker = url.indexOf("demo-repo/");
            if (marker < 0) {
                continue;
            }
            String relative = url.substring(marker + "demo-repo/".length());
            if (relative.isEmpty() || relative.endsWith("/")) {
                continue;
            }
            Path dest = targetDir.resolve(relative).normalize();
            Files.createDirectories(dest.getParent());
            try (InputStream in = resource.getInputStream()) {
                Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private void copyLocalDirectory(Path sourceDir, Path targetDir) throws IOException {
        Files.walkFileTree(sourceDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                String name = dir.getFileName() == null ? "" : dir.getFileName().toString();
                if (".git".equals(name) || "target".equals(name) || "node_modules".equals(name)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(targetDir.resolve(sourceDir.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.copy(file, targetDir.resolve(sourceDir.relativize(file)), StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void deleteDirectory(Path dir) throws IOException {
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path subDir, IOException exc) throws IOException {
                Files.deleteIfExists(subDir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public record MavenTestResult(
            int exitCode,
            String output,
            boolean killed,
            boolean timedOut,
            String failureReason
    ) {
    }
}
