package com.openautomate.service.storage;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.config.OpenAutomateProperties.StorageMode;
import com.openautomate.exception.FilesystemOperationException;
import com.openautomate.model.storage.StoredArtifactMetadata;
import com.openautomate.service.ProjectRegistryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Local filesystem implementation of {@link ArtifactStorageService}.
 * Manages atomic writes, streaming SHA-256 checksums, directory isolation,
 * symlink verification, and path traversal defense under configured persistent storage
 * (&lt;configuredStorageRoot&gt;/&lt;projectId&gt;/executions/&lt;executionId&gt;/) or local workspace containment
 * (&lt;projectPath&gt;/reports/executions/&lt;executionId&gt;/).
 */
@Service
public class LocalFilesystemArtifactStorageService implements ArtifactStorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFilesystemArtifactStorageService.class);
    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private final Path configuredStorageRoot;
    private final StorageMode storageMode;
    private final boolean isCentralized;
    private final ProjectRegistryService projectRegistryService;
    private final java.util.Set<Path> activeUploadPaths = java.util.concurrent.ConcurrentHashMap.newKeySet();

    @Autowired
    public LocalFilesystemArtifactStorageService(
            OpenAutomateProperties properties,
            @Autowired(required = false) ProjectRegistryService projectRegistryService) {
        this.projectRegistryService = projectRegistryService;
        OpenAutomateProperties.StorageProperties storageProps = properties != null ? properties.getStorage() : new OpenAutomateProperties.StorageProperties();
        this.isCentralized = storageProps.isCentralizedMode();
        this.storageMode = this.isCentralized ? StorageMode.CENTRALIZED : StorageMode.LOCAL;
        this.configuredStorageRoot = storageProps.getArtifactsDirPath();
        ensureStorageRootAccessible();
    }

    public LocalFilesystemArtifactStorageService(String artifactsDirectory) {
        this(artifactsDirectory, (ProjectRegistryService) null);
    }

    public LocalFilesystemArtifactStorageService(String artifactsDirectory, ProjectRegistryService projectRegistryService) {
        this(artifactsDirectory, null, projectRegistryService);
    }

    public LocalFilesystemArtifactStorageService(String artifactsDirectory, StorageMode mode, ProjectRegistryService projectRegistryService) {
        this.projectRegistryService = projectRegistryService;
        if (mode != null) {
            this.storageMode = mode;
            this.isCentralized = (mode == StorageMode.CENTRALIZED);
        } else {
            this.isCentralized = (artifactsDirectory != null && !artifactsDirectory.trim().isEmpty());
            this.storageMode = this.isCentralized ? StorageMode.CENTRALIZED : StorageMode.LOCAL;
        }
        if (artifactsDirectory != null && !artifactsDirectory.trim().isEmpty()) {
            this.configuredStorageRoot = Paths.get(artifactsDirectory.trim()).toAbsolutePath().normalize();
        } else {
            this.configuredStorageRoot = Paths.get(System.getProperty("user.home"), ".openautomate", "artifacts").normalize();
        }
        if (this.isCentralized) {
            ensureStorageRootAccessible();
        }
    }

    public LocalFilesystemArtifactStorageService() {
        this(null);
    }

    private void ensureStorageRootAccessible() {
        if (configuredStorageRoot == null) {
            throw new FilesystemOperationException("Artifact storage directory path is null");
        }
        try {
            if (!Files.exists(configuredStorageRoot)) {
                Files.createDirectories(configuredStorageRoot);
            }
            if (!Files.isDirectory(configuredStorageRoot) || !Files.isWritable(configuredStorageRoot)) {
                throw new FilesystemOperationException(
                        "Centralized artifact storage root exists but is not a writable directory: " + configuredStorageRoot);
            }
        } catch (IOException e) {
            throw new FilesystemOperationException(
                    "Failed to initialize centralized artifact storage directory at " + configuredStorageRoot + ": " + e.getMessage(), e);
        }
    }

    @Override
    public StorageMode getStorageMode() {
        return storageMode;
    }

    public boolean isCentralizedMode() {
        return isCentralized;
    }

    @Override
    public Path getStorageRootPath() {
        return configuredStorageRoot;
    }

    @Override
    public Path getExecutionsRootDirectory(Path projectPath, String projectId) {
        if (isCentralized) {
            String effectiveProjectId = resolveEffectiveProjectId(projectPath, projectId);
            validateSafeId(effectiveProjectId, "project ID");
            ensureStorageRootAccessible();
            Path projectExecutionsDir = configuredStorageRoot.resolve(effectiveProjectId).resolve("executions").normalize();
            if (!projectExecutionsDir.startsWith(configuredStorageRoot)) {
                throw new IllegalArgumentException("Path traversal attempt in project ID: " + effectiveProjectId);
            }
            return projectExecutionsDir;
        } else {
            if (projectPath == null) {
                throw new IllegalArgumentException("Project path cannot be null in local storage mode");
            }
            Path reportsDir = projectPath.resolve("reports").resolve("executions").normalize();
            if (!reportsDir.startsWith(projectPath.normalize())) {
                throw new IllegalArgumentException("Path traversal attempt in project path: " + projectPath);
            }
            return reportsDir;
        }
    }

    @Override
    public Path getExecutionDirectory(Path projectPath, String projectId, String executionId) {
        validateExecutionId(executionId);
        Path root = getExecutionsRootDirectory(projectPath, projectId);
        Path execDir = root.resolve(executionId).normalize();
        if (!execDir.startsWith(root)) {
            throw new IllegalArgumentException("Path traversal attempt in execution ID: " + executionId);
        }
        return execDir;
    }

    @Override
    public Path resolveExecutionArtifactPath(Path projectPath, String projectId, String executionId, String relativeKey) {
        validateRelativeKey(relativeKey);
        Path execDir = getExecutionDirectory(projectPath, projectId, executionId);
        Path target = execDir.resolve(relativeKey).normalize();
        if (!target.startsWith(execDir)) {
            throw new IllegalArgumentException("Path traversal attempt in artifact key: " + relativeKey);
        }

        verifySymlinkBoundary(target, execDir);

        try {
            Path parent = target.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to create parent directories for artifact: " + target, e);
        }

        return target;
    }

    @Override
    public StoredArtifactMetadata storeArtifact(Path projectPath, String projectId, String executionId, String relativeKey, byte[] data) {
        if (data == null) {
            data = new byte[0];
        }
        Path targetPath = resolveExecutionArtifactPath(projectPath, projectId, executionId, relativeKey);
        Path parent = targetPath.getParent();
        Path tempFile = parent.resolve(".tmp-" + System.nanoTime() + "-" + UUID.randomUUID() + "-" + targetPath.getFileName());
        Path absTempPath = tempFile.toAbsolutePath().normalize();
        activeUploadPaths.add(absTempPath);

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(data);
            String sha256Hex = bytesToHex(hashBytes);

            Files.write(tempFile, data, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(tempFile, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }

            String contentType = detectContentType(relativeKey);
            String filename = targetPath.getFileName().toString();
            log.debug("Stored execution artifact '{}' (size: {} bytes, sha256: {}) at {}",
                    relativeKey, data.length, sha256Hex, targetPath);

            return new StoredArtifactMetadata(
                    relativeKey,
                    filename,
                    data.length,
                    sha256Hex,
                    contentType,
                    Instant.now(),
                    targetPath
            );
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 message digest algorithm not available", e);
        } catch (IOException e) {
            cleanupTempFile(tempFile);
            throw new FilesystemOperationException("Failed to store artifact at: " + targetPath, e);
        } finally {
            activeUploadPaths.remove(absTempPath);
        }
    }

    @Override
    public StoredArtifactMetadata storeArtifact(Path projectPath, String projectId, String executionId, String relativeKey, InputStream stream) {
        if (stream == null) {
            throw new IllegalArgumentException("Artifact input stream cannot be null");
        }
        Path targetPath = resolveExecutionArtifactPath(projectPath, projectId, executionId, relativeKey);
        Path parent = targetPath.getParent();
        Path tempFile = parent.resolve(".tmp-" + System.nanoTime() + "-" + UUID.randomUUID() + "-" + targetPath.getFileName());
        Path absTempPath = tempFile.toAbsolutePath().normalize();
        activeUploadPaths.add(absTempPath);

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long bytesWritten = 0;
            // Write to tempFile while holding an exclusive FileLock to protect against concurrent sweeper deletion
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tempFile.toFile());
                 java.nio.channels.FileChannel channel = fos.getChannel();
                 java.nio.channels.FileLock lock = channel.lock();
                 DigestInputStream dis = new DigestInputStream(stream, digest)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = dis.read(buffer)) != -1) {
                    fos.write(buffer, 0, read);
                    bytesWritten += read;
                }
                fos.flush();
            }

            String sha256Hex = bytesToHex(digest.digest());

            try {
                Files.move(tempFile, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }

            String contentType = detectContentType(relativeKey);
            String filename = targetPath.getFileName().toString();
            log.debug("Stored execution artifact from stream '{}' (size: {} bytes, sha256: {}) at {}",
                    relativeKey, bytesWritten, sha256Hex, targetPath);

            return new StoredArtifactMetadata(
                    relativeKey,
                    filename,
                    bytesWritten,
                    sha256Hex,
                    contentType,
                    Instant.now(),
                    targetPath
            );
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 message digest algorithm not available", e);
        } catch (IOException e) {
            cleanupTempFile(tempFile);
            throw new FilesystemOperationException("Failed to store artifact stream at: " + targetPath, e);
        } finally {
            activeUploadPaths.remove(absTempPath);
        }
    }

    @Override
    public String storeExecutionArtifact(Path projectPath, String projectId, String executionId, String relativeKey, byte[] data) {
        StoredArtifactMetadata meta = storeArtifact(projectPath, projectId, executionId, relativeKey, data);
        return meta.getStorageKey();
    }

    @Override
    public String storeExecutionArtifact(Path projectPath, String projectId, String executionId, String relativeKey, InputStream stream) {
        StoredArtifactMetadata meta = storeArtifact(projectPath, projectId, executionId, relativeKey, stream);
        return meta.getStorageKey();
    }

    @Override
    public Resource loadExecutionArtifact(Path projectPath, String projectId, String executionId, String relativeKey) {
        validateRelativeKey(relativeKey);
        Path execDir = getExecutionDirectory(projectPath, projectId, executionId);
        Path target = execDir.resolve(relativeKey).normalize();
        if (!target.startsWith(execDir)) {
            throw new IllegalArgumentException("Path traversal attempt in artifact key: " + relativeKey);
        }
        verifySymlinkBoundary(target, execDir);
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            return null;
        }
        return new FileSystemResource(target);
    }

    @Override
    public boolean executionArtifactExists(Path projectPath, String projectId, String executionId, String relativeKey) {
        validateRelativeKey(relativeKey);
        Path execDir = getExecutionDirectory(projectPath, projectId, executionId);
        Path target = execDir.resolve(relativeKey).normalize();
        return target.startsWith(execDir) && Files.exists(target) && Files.isRegularFile(target);
    }

    @Override
    public boolean deleteExecutionArtifact(Path projectPath, String projectId, String executionId, String relativeKey) {
        validateRelativeKey(relativeKey);
        Path execDir = getExecutionDirectory(projectPath, projectId, executionId);
        Path target = execDir.resolve(relativeKey).normalize();
        if (!target.startsWith(execDir)) {
            throw new IllegalArgumentException("Path traversal attempt in artifact deletion: " + relativeKey);
        }
        verifySymlinkBoundary(target, execDir);
        try {
            return Files.deleteIfExists(target);
        } catch (IOException e) {
            log.warn("Failed to delete execution artifact at {}: {}", target, e.getMessage());
            return false;
        }
    }

    @Override
    public boolean verifyArtifactIntegrity(Path projectPath, String projectId, String executionId, String relativeKey, String expectedSha256) {
        if (expectedSha256 == null || expectedSha256.isBlank()) {
            return false;
        }
        if (!executionArtifactExists(projectPath, projectId, executionId, relativeKey)) {
            return false;
        }
        Path target = resolveExecutionArtifactPath(projectPath, projectId, executionId, relativeKey);
        try {
            String actualSha256 = computeSha256(target);
            return actualSha256.equalsIgnoreCase(expectedSha256.trim());
        } catch (Exception e) {
            log.warn("Failed to verify integrity of artifact at {}: {}", target, e.getMessage());
            return false;
        }
    }

    @Override
    public String computeSha256(Path file) {
        if (file == null || !Files.exists(file) || !Files.isRegularFile(file)) {
            throw new IllegalArgumentException("File must exist and be a regular file: " + file);
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(file);
                 DigestInputStream dis = new DigestInputStream(is, digest)) {
                byte[] buffer = new byte[8192];
                while (dis.read(buffer) != -1) {
                    // reading updates the digest
                }
            }
            return bytesToHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 message digest algorithm not available", e);
        } catch (IOException e) {
            throw new FilesystemOperationException("Failed to read file for SHA-256 computation: " + file, e);
        }
    }

    @Override
    public String detectContentType(String relativeKey) {
        if (relativeKey == null) {
            return "application/octet-stream";
        }
        String lower = relativeKey.toLowerCase();
        if (lower.endsWith(".png")) {
            return "image/png";
        } else if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        } else if (lower.endsWith(".zip")) {
            return "application/zip";
        } else if (lower.endsWith(".json")) {
            return "application/json";
        } else if (lower.endsWith(".html") || lower.endsWith(".htm")) {
            return "text/html; charset=UTF-8";
        } else if (lower.endsWith(".yaml") || lower.endsWith(".yml")) {
            return "application/x-yaml";
        } else if (lower.endsWith(".txt") || lower.endsWith(".log")) {
            return "text/plain; charset=UTF-8";
        }
        return "application/octet-stream";
    }

    private String resolveEffectiveProjectId(Path projectPath, String projectId) {
        if (projectId != null && !projectId.trim().isEmpty()) {
            return projectId.trim();
        }
        if (projectPath != null) {
            if (projectRegistryService != null) {
                try {
                    var found = projectRegistryService.findByPath(projectPath.toAbsolutePath().normalize().toString());
                    if (found.isPresent()) {
                        return found.get().getId();
                    }
                } catch (Exception ignored) {}
            }
            if (projectPath.getFileName() != null) {
                String folderName = projectPath.getFileName().toString();
                if (SAFE_ID_PATTERN.matcher(folderName).matches()) {
                    return folderName;
                }
                String sanitized = folderName.replaceAll("[^a-zA-Z0-9_-]", "_");
                if (sanitized.length() > 64) {
                    sanitized = sanitized.substring(0, 64);
                }
                if (!sanitized.isBlank() && SAFE_ID_PATTERN.matcher(sanitized).matches()) {
                    return sanitized;
                }
            }
            return "default";
        }
        throw new IllegalArgumentException("Cannot determine project identity: both projectPath and projectId are null");
    }

    private void verifySymlinkBoundary(Path target, Path boundary) {
        try {
            if (Files.exists(target) && Files.isSymbolicLink(target)) {
                Path realTarget = target.toRealPath();
                Path realBoundary = Files.exists(boundary) ? boundary.toRealPath() : boundary.toAbsolutePath().normalize();
                if (!realTarget.startsWith(realBoundary)) {
                    throw new SecurityException("Symlink points outside permitted execution directory: " + target + " -> " + realTarget);
                }
            }
        } catch (IOException e) {
            // Target might not exist yet, check existing parent directories
            Path current = target.getParent();
            while (current != null && !Files.exists(current)) {
                current = current.getParent();
            }
            if (current != null && Files.exists(current)) {
                try {
                    Path realCurrent = current.toRealPath();
                    Path realBoundary = Files.exists(boundary) ? boundary.toRealPath() : boundary.toAbsolutePath().normalize();
                    if (!realCurrent.startsWith(realBoundary)) {
                        throw new SecurityException("Symlink parent points outside permitted execution directory: " + current);
                    }
                } catch (IOException ignored) {}
            }
        }
    }

    private void cleanupTempFile(Path tempFile) {
        try {
            if (tempFile != null) {
                Files.deleteIfExists(tempFile);
            }
        } catch (IOException ignored) {}
    }

    private void validateExecutionId(String executionId) {
        validateSafeId(executionId, "execution ID");
    }

    private void validateSafeId(String id, String fieldName) {
        if (id == null || !SAFE_ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid " + fieldName + " format: " + id);
        }
    }

    private void validateRelativeKey(String relativeKey) {
        if (relativeKey == null || relativeKey.isBlank()) {
            throw new IllegalArgumentException("Artifact relative key cannot be empty");
        }
        if (relativeKey.startsWith("/") || relativeKey.startsWith("\\") || relativeKey.contains("..")) {
            throw new IllegalArgumentException("Invalid artifact relative key: " + relativeKey);
        }
    }

    @Override
    public boolean isActivelyUploading(Path path) {
        if (path == null) {
            return false;
        }
        return activeUploadPaths.contains(path.toAbsolutePath().normalize());
    }

    @Override
    public int cleanupOrphanedTempFiles(Duration olderThan) {
        Path root = getStorageRootPath();
        if (root == null || !Files.exists(root) || !Files.isDirectory(root)) {
            return 0;
        }
        Instant cutoff = Instant.now().minus(olderThan);
        int deletedCount = 0;
        try (Stream<Path> stream = Files.walk(root)) {
            List<Path> candidateFiles = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith(".tmp-"))
                    .filter(p -> {
                        try {
                            Instant lastModified = Files.getLastModifiedTime(p).toInstant();
                            return lastModified.isBefore(cutoff);
                        } catch (Exception e) {
                            return false;
                        }
                    })
                    .toList();

            for (Path tempFile : candidateFiles) {
                Path absPath = tempFile.toAbsolutePath().normalize();

                // 1. In-process check: never delete a temp file actively registered to an in-flight upload
                if (activeUploadPaths.contains(absPath)) {
                    log.debug("Skipping temp file actively registered to in-flight upload: {}", tempFile);
                    continue;
                }

                // 2. Cross-process / multi-node check: verify file is not actively held or locked by another writer
                boolean lockedByOther = false;
                try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(tempFile, StandardOpenOption.WRITE)) {
                    java.nio.channels.FileLock lock = channel.tryLock();
                    if (lock == null) {
                        lockedByOther = true;
                    } else {
                        lock.release();
                    }
                } catch (java.nio.channels.OverlappingFileLockException e) {
                    lockedByOther = true;
                } catch (IOException e) {
                    // File cannot be opened for writing (e.g. active OS-level write lock); treat as active
                    lockedByOther = true;
                }

                if (lockedByOther) {
                    log.debug("Skipping temp file currently held by active upload lock: {}", tempFile);
                    continue;
                }

                try {
                    if (Files.deleteIfExists(tempFile)) {
                        deletedCount++;
                        log.debug("Cleaned up orphaned temporary artifact file: {}", tempFile);
                    }
                } catch (Exception e) {
                    log.warn("Failed to delete orphaned temporary file {}: {}", tempFile, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("Error walking storage root during temp artifact cleanup: {}", e.getMessage());
        }
        return deletedCount;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
