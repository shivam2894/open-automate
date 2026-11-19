package com.openautomate.service.execution;

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.execution.DownloadArtifact;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.UUID;

/**
 * Execution-scoped manager for capturing, persisting, validating, and hashing browser file downloads.
 * Guarantees collision-free storage via unique partitioned directories, enforces file bounds and existence,
 * performs truthful advisory MIME probing, and cleans up intermediate browser temporary files.
 */
public class DownloadArtifactSink {

    private static final Logger log = LoggerFactory.getLogger(DownloadArtifactSink.class);

    private final Path artifactBaseDir;

    public DownloadArtifactSink(Path artifactBaseDir) {
        this.artifactBaseDir = Objects.requireNonNull(artifactBaseDir, "artifactBaseDir cannot be null").normalize();
    }

    public Path getArtifactBaseDir() {
        return artifactBaseDir;
    }

    /**
     * Intercepts a file download triggered by triggerAction, validates byte bounds and naming criteria,
     * hashes file contents, and persists the artifact into a partitioned subdirectory.
     */
    public DownloadArtifact handleDownload(Page page, Runnable triggerAction, int stepIndex,
                                           String executionId, Integer timeoutMs, String expectedFileName,
                                           String expectedExtension, Boolean verifyNotEmpty,
                                           Long minSizeBytes, Long maxSizeBytes) {
        if (page == null || page.isClosed()) {
            throw new IllegalStateException("Cannot capture download on null or closed page");
        }
        if (triggerAction == null) {
            throw new IllegalArgumentException("triggerAction cannot be null");
        }

        // Validate size bounds
        if (minSizeBytes != null && minSizeBytes < 0) {
            throw new IllegalArgumentException("minSizeBytes cannot be negative: " + minSizeBytes);
        }
        if (maxSizeBytes != null && maxSizeBytes < 0) {
            throw new IllegalArgumentException("maxSizeBytes cannot be negative: " + maxSizeBytes);
        }
        if (minSizeBytes != null && maxSizeBytes != null && minSizeBytes > maxSizeBytes) {
            throw new IllegalArgumentException("minSizeBytes (" + minSizeBytes + ") cannot exceed maxSizeBytes (" + maxSizeBytes + ")");
        }

        String artifactId = UUID.randomUUID().toString();
        Page.WaitForDownloadOptions options = new Page.WaitForDownloadOptions();
        int effectiveTimeout = timeoutMs != null && timeoutMs > 0 ? timeoutMs : 30000;
        options.setTimeout(effectiveTimeout);

        Download download;
        try {
            download = page.waitForDownload(options, triggerAction::run);
        } catch (PlaywrightException pe) {
            String msg = pe.getMessage() != null ? pe.getMessage() : "";
            if (msg.toLowerCase().contains("timeout") || msg.toLowerCase().contains("exceeded")) {
                throw new DownloadExecutionException("DOWNLOAD_TIMEOUT",
                        "Timed out waiting for file download after " + effectiveTimeout + "ms", pe);
            }
            if (page.isClosed()) {
                throw new DownloadExecutionException("BROWSER_CLOSED_DURING_DOWNLOAD",
                        "Browser closed or crashed during file download", pe);
            }
            throw new DownloadExecutionException("DOWNLOAD_FAILED", "Download failed: " + msg, pe);
        }

        String failure = download.failure();
        if (failure != null && !failure.isBlank()) {
            throw new DownloadExecutionException("DOWNLOAD_FAILED", "Browser reported download failure: " + failure);
        }

        String originalFilename = download.suggestedFilename();
        String sanitizedFilename = sanitizeFilename(originalFilename);

        String partitionDir = "step_" + stepIndex + "_" + artifactId;
        String storageKey = "downloads/" + partitionDir + "/" + sanitizedFilename;
        Path destinationPath = artifactBaseDir.resolve(storageKey).normalize();

        // Enforce boundary containment
        if (!destinationPath.startsWith(artifactBaseDir)) {
            throw new SecurityException("Potential directory traversal detected for download storageKey: " + storageKey);
        }

        try {
            Files.createDirectories(destinationPath.getParent());
            download.saveAs(destinationPath);
            try {
                download.delete();
            } catch (Exception ignored) {
            }

            long fileSizeBytes = Files.size(destinationPath);

            // Validation checks
            boolean checkNotEmpty = verifyNotEmpty == null || verifyNotEmpty;
            if (checkNotEmpty && fileSizeBytes == 0) {
                deleteQuietly(destinationPath);
                throw new DownloadExecutionException("DOWNLOAD_VALIDATION_FAILED", "Downloaded file is empty (0 bytes)");
            }

            if (minSizeBytes != null && fileSizeBytes < minSizeBytes) {
                deleteQuietly(destinationPath);
                throw new DownloadExecutionException("DOWNLOAD_VALIDATION_FAILED",
                        "Downloaded file size (" + fileSizeBytes + " bytes) is less than minSizeBytes (" + minSizeBytes + " bytes)");
            }

            if (maxSizeBytes != null && fileSizeBytes > maxSizeBytes) {
                deleteQuietly(destinationPath);
                throw new DownloadExecutionException("DOWNLOAD_VALIDATION_FAILED",
                        "Downloaded file size (" + fileSizeBytes + " bytes) exceeds maxSizeBytes (" + maxSizeBytes + " bytes)");
            }

            if (expectedFileName != null && !expectedFileName.isBlank()) {
                if (!sanitizedFilename.equalsIgnoreCase(expectedFileName.trim())) {
                    deleteQuietly(destinationPath);
                    throw new DownloadExecutionException("DOWNLOAD_VALIDATION_FAILED",
                            "Downloaded filename '" + sanitizedFilename + "' does not match expected filename '" + expectedFileName.trim() + "'");
                }
            }

            if (expectedExtension != null && !expectedExtension.isBlank()) {
                String ext = expectedExtension.trim();
                if (!ext.startsWith(".")) {
                    ext = "." + ext;
                }
                if (!sanitizedFilename.toLowerCase().endsWith(ext.toLowerCase())) {
                    deleteQuietly(destinationPath);
                    throw new DownloadExecutionException("DOWNLOAD_VALIDATION_FAILED",
                            "Downloaded file extension does not match expected extension '" + expectedExtension.trim() + "'");
                }
            }

            // Calculate SHA-256
            String sha256 = calculateSha256(destinationPath);

            // Probe advisory content type
            String contentType = null;
            try {
                contentType = Files.probeContentType(destinationPath);
            } catch (Exception ex) {
                log.debug("Files.probeContentType failed for {}: {}", destinationPath, ex.getMessage());
            }

            log.info("Successfully captured file download: storageKey={}, size={}, sha256={}",
                    storageKey, fileSizeBytes, sha256);

            return new DownloadArtifact(
                    artifactId,
                    executionId,
                    stepIndex,
                    originalFilename,
                    sanitizedFilename,
                    storageKey,
                    fileSizeBytes,
                    sha256,
                    contentType,
                    "COMPLETED",
                    Instant.now()
            );

        } catch (IOException ioe) {
            deleteQuietly(destinationPath);
            throw new DownloadExecutionException("ARTIFACT_STORAGE_ERROR",
                    "Failed writing downloaded file to storage: " + ioe.getMessage(), ioe);
        }
    }

    public static String sanitizeFilename(String filename) {
        if (filename == null || filename.isBlank()) {
            return "downloaded_file";
        }
        // Extract plain filename without directory components
        String name = Paths.get(filename.trim()).getFileName().toString();
        // Replace prohibited characters
        String sanitized = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (sanitized.isEmpty() || sanitized.equals(".") || sanitized.equals("..")) {
            return "downloaded_file";
        }
        return sanitized;
    }

    private static String calculateSha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream is = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = is.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            if (path != null) {
                Files.deleteIfExists(path);
            }
        } catch (Exception ignored) {
        }
    }
}
