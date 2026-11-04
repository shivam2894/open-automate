package com.openautomate.service.storage;

import com.openautomate.model.storage.StoredArtifactMetadata;
import org.springframework.core.io.Resource;

import java.io.InputStream;
import java.nio.file.Path;

/**
 * Storage abstraction for execution evidence artifacts (screenshots, Playwright traces, HTML/JSON reports).
 * Decouples the execution engine from the physical storage medium (local filesystem, S3, MinIO).
 */
public interface ArtifactStorageService {

    /**
     * Returns the active storage mode (LOCAL or CENTRALIZED).
     */
    com.openautomate.config.OpenAutomateProperties.StorageMode getStorageMode();

    /**
     * Stores bytes as an artifact for a specific execution and project.
     */
    StoredArtifactMetadata storeArtifact(Path projectPath, String projectId, String executionId, String relativeKey, byte[] data);

    /**
     * Stores bytes as an artifact for a specific execution and returns metadata including byte size and SHA-256 checksum.
     */
    default StoredArtifactMetadata storeArtifact(Path projectPath, String executionId, String relativeKey, byte[] data) {
        return storeArtifact(projectPath, null, executionId, relativeKey, data);
    }

    /**
     * Stores a file stream as an artifact for a specific execution and project.
     */
    StoredArtifactMetadata storeArtifact(Path projectPath, String projectId, String executionId, String relativeKey, InputStream stream);

    /**
     * Stores a file stream as an artifact for a specific execution and returns metadata including byte size and SHA-256 checksum.
     */
    default StoredArtifactMetadata storeArtifact(Path projectPath, String executionId, String relativeKey, InputStream stream) {
        return storeArtifact(projectPath, null, executionId, relativeKey, stream);
    }

    /**
     * Stores bytes as an artifact for a specific execution.
     *
     * @param projectPath the root project path
     * @param projectId   the optional project identifier (used for centralized storage partitioning)
     * @param executionId the execution identifier
     * @param relativeKey the relative artifact key within the execution directory (e.g. "screenshots/step_1_failure.png")
     * @param data        the binary or text data
     * @return the resolved relative storage key
     */
    String storeExecutionArtifact(Path projectPath, String projectId, String executionId, String relativeKey, byte[] data);

    default String storeExecutionArtifact(Path projectPath, String executionId, String relativeKey, byte[] data) {
        return storeExecutionArtifact(projectPath, null, executionId, relativeKey, data);
    }

    /**
     * Stores a file stream as an artifact for a specific execution.
     */
    String storeExecutionArtifact(Path projectPath, String projectId, String executionId, String relativeKey, InputStream stream);

    default String storeExecutionArtifact(Path projectPath, String executionId, String relativeKey, InputStream stream) {
        return storeExecutionArtifact(projectPath, null, executionId, relativeKey, stream);
    }

    /**
     * Resolves the physical path for an execution artifact destination.
     * Ensures directories are created and validates against path traversal and symlink escape.
     */
    Path resolveExecutionArtifactPath(Path projectPath, String projectId, String executionId, String relativeKey);

    default Path resolveExecutionArtifactPath(Path projectPath, String executionId, String relativeKey) {
        return resolveExecutionArtifactPath(projectPath, null, executionId, relativeKey);
    }

    /**
     * Retrieves an execution artifact as a readable Spring Resource.
     * Validates that the requested artifact belongs strictly to the execution directory.
     */
    Resource loadExecutionArtifact(Path projectPath, String projectId, String executionId, String relativeKey);

    default Resource loadExecutionArtifact(Path projectPath, String executionId, String relativeKey) {
        return loadExecutionArtifact(projectPath, null, executionId, relativeKey);
    }

    /**
     * Checks if an execution artifact exists.
     */
    boolean executionArtifactExists(Path projectPath, String projectId, String executionId, String relativeKey);

    default boolean executionArtifactExists(Path projectPath, String executionId, String relativeKey) {
        return executionArtifactExists(projectPath, null, executionId, relativeKey);
    }

    /**
     * Deletes a specific execution artifact safely.
     */
    boolean deleteExecutionArtifact(Path projectPath, String projectId, String executionId, String relativeKey);

    default boolean deleteExecutionArtifact(Path projectPath, String executionId, String relativeKey) {
        return deleteExecutionArtifact(projectPath, null, executionId, relativeKey);
    }

    /**
     * Returns the root execution reports directory for a project:
     * - LOCAL mode: &lt;project&gt;/reports/executions/
     * - CENTRALIZED mode: &lt;storageRoot&gt;/&lt;projectId&gt;/executions/
     */
    Path getExecutionsRootDirectory(Path projectPath, String projectId);

    default Path getExecutionsRootDirectory(Path projectPath) {
        return getExecutionsRootDirectory(projectPath, null);
    }

    /**
     * Returns the base directory for a specific execution:
     * - LOCAL mode: &lt;project&gt;/reports/executions/&lt;executionId&gt;/
     * - CENTRALIZED mode: &lt;storageRoot&gt;/&lt;projectId&gt;/executions/&lt;executionId&gt;/
     */
    Path getExecutionDirectory(Path projectPath, String projectId, String executionId);

    default Path getExecutionDirectory(Path projectPath, String executionId) {
        return getExecutionDirectory(projectPath, null, executionId);
    }

    /**
     * Returns the configured storage root path (e.g. ~/.openautomate/artifacts or configured storage root).
     */
    Path getStorageRootPath();

    /**
     * Verifies that the artifact file exists and its SHA-256 checksum matches the expected hash.
     */
    boolean verifyArtifactIntegrity(Path projectPath, String projectId, String executionId, String relativeKey, String expectedSha256);

    default boolean verifyArtifactIntegrity(Path projectPath, String executionId, String relativeKey, String expectedSha256) {
        return verifyArtifactIntegrity(projectPath, null, executionId, relativeKey, expectedSha256);
    }

    /**
     * Computes the SHA-256 checksum hex string for a given physical file.
     */
    String computeSha256(Path file);

    /**
     * Detects MIME content type based on file extension and standard web formats.
     */
    String detectContentType(String relativeKey);

    /**
     * Cleans up orphaned temporary upload files (.tmp-*) older than the specified duration.
     *
     * @param olderThan the minimum age of temporary files to clean up
     * @return the number of deleted temporary files
     */
    default int cleanupOrphanedTempFiles(java.time.Duration olderThan) {
        return 0;
    }

    /**
     * Checks if a temporary file path is currently registered to an active in-flight upload.
     */
    default boolean isActivelyUploading(Path path) {
        return false;
    }
}
