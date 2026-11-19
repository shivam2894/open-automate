package com.openautomate.worker.staging;

import com.openautomate.worker.config.WorkerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Comparator;
import java.util.Set;

/**
 * Manages the lifecycle, isolation, and recovery of worker-local assignment staging directories.
 * Guarantees:
 * 1. Worker and assignment directory isolation (<tmpdir>/openautomate-worker/<workerId>/assignments/<assignmentId>/resources).
 * 2. Active assignment preservation during stale staging reconciliation.
 * 3. Atomic download staging and cleanup of orphaned .part files.
 * 4. Idempotent crash recovery and cleanup on JVM restart or abrupt termination.
 */
@Component
public class WorkerStagingManager {

    private static final Logger log = LoggerFactory.getLogger(WorkerStagingManager.class);

    private final WorkerProperties properties;
    private final Path workerBaseDir;
    private final Path assignmentsBaseDir;

    public WorkerStagingManager() {
        this((WorkerProperties) null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WorkerStagingManager(@org.springframework.beans.factory.annotation.Autowired(required = false) WorkerProperties properties) {
        this.properties = properties;
        String workerId = (properties != null && properties.getWorkerId() != null && !properties.getWorkerId().isBlank())
                ? properties.getWorkerId()
                : "default-worker";
        this.workerBaseDir = Path.of(System.getProperty("java.io.tmpdir"), "openautomate-worker", workerId);
        this.assignmentsBaseDir = workerBaseDir.resolve("assignments");
    }

    public WorkerStagingManager(Path customBaseDir) {
        this.properties = null;
        this.workerBaseDir = customBaseDir;
        this.assignmentsBaseDir = customBaseDir.resolve("assignments");
    }

    public Path getAssignmentsBaseDir() {
        return assignmentsBaseDir;
    }

    /**
     * Resolves the root staging directory for an assignment.
     */
    public Path resolveAssignmentStagingDir(String assignmentId) {
        if (assignmentId == null || assignmentId.isBlank()) {
            throw new IllegalArgumentException("Assignment ID must not be null or blank");
        }
        return assignmentsBaseDir.resolve(assignmentId);
    }

    /**
     * Resolves the resources staging directory for an assignment (<stagingDir>/resources).
     */
    public Path resolveAssignmentResourcesDir(String assignmentId) {
        return resolveAssignmentStagingDir(assignmentId).resolve("resources");
    }

    /**
     * Idempotently cleans up an assignment's staging directory.
     */
    public void cleanAssignmentStaging(String assignmentId) {
        if (assignmentId == null || assignmentId.isBlank()) {
            return;
        }
        Path dir = resolveAssignmentStagingDir(assignmentId);
        if (Files.exists(dir)) {
            log.info("Cleaning assignment staging directory: {}", dir);
            deleteRecursively(dir);
        }
    }

    /**
     * Reconciles on-disk assignment directories against the authoritative set of active assignments.
     * Preserves all directories belonging to active assignments.
     * Deletes stale/orphaned assignment directories left over from crashes, abrupt JVM kills, or completed tasks.
     *
     * @param activeAssignmentIds current authoritative active assignment IDs on this worker
     * @return count of stale directories recovered/deleted
     */
    public int cleanStaleStagingDirectories(Set<String> activeAssignmentIds) {
        if (!Files.exists(assignmentsBaseDir)) {
            return 0;
        }

        Set<String> safeActiveIds = activeAssignmentIds != null ? activeAssignmentIds : Collections.emptySet();
        int cleanedCount = 0;

        try (var stream = Files.list(assignmentsBaseDir)) {
            for (Path path : stream.toList()) {
                if (Files.isDirectory(path)) {
                    String dirName = path.getFileName().toString();
                    if (safeActiveIds.contains(dirName)) {
                        log.debug("Preserving active assignment staging directory: {}", dirName);
                        // Even for active assignments, purge orphaned .part files if any exist
                        cleanIncompletePartFiles(path);
                    } else {
                        log.info("Recovering stale assignment staging directory: {}", path);
                        deleteRecursively(path);
                        cleanedCount++;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Error reconciling stale staging directories in {}: {}", assignmentsBaseDir, e.getMessage());
        }

        return cleanedCount;
    }

    /**
     * Deletes any incomplete or interrupted .part download files in the given directory tree.
     */
    public int cleanIncompletePartFiles(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return 0;
        }
        int removedCount = 0;
        try (var stream = Files.walk(dir)) {
            for (Path p : stream.filter(Files::isRegularFile).toList()) {
                String name = p.getFileName().toString();
                if (name.contains(".part.") || name.endsWith(".part")) {
                    try {
                        Files.deleteIfExists(p);
                        removedCount++;
                        log.debug("Deleted incomplete part-file: {}", p);
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Error cleaning part-files in {}: {}", dir, e.getMessage());
        }
        return removedCount;
    }

    /**
     * Safely deletes a file or directory tree recursively.
     */
    public void deleteRecursively(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (var stream = Files.walk(path)) {
            stream.sorted(Comparator.reverseOrder())
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (Exception ignored) {
                        }
                    });
        } catch (Exception e) {
            log.debug("Failed recursive delete on {}: {}", path, e.getMessage());
        }
    }
}
