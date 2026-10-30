package com.openautomate.service.extension;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.exception.ExtensionPackageException;
import com.openautomate.exception.ExtensionPackageNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Service managing deterministic, multi-tier resolution and integrity validation
 * of the distributable browser extension package (openautomate-extension.zip).
 *
 * Enforces strict precedence:
 * Tier 1: Explicitly configured path (openautomate.extension.zip-path / artifact-path).
 *         If explicitly configured but missing/invalid, fails immediately without silent fallback.
 * Tier 2: Self-contained classpath resource (classpath:extension/openautomate-extension.zip).
 * Tier 3: Base storage directory (<baseDir>/downloads/openautomate-extension.zip).
 * Tier 4: Local development fallback (extension/dist/openautomate-extension.zip).
 */
@Service
public class ExtensionDistributionService {

    private static final Logger log = LoggerFactory.getLogger(ExtensionDistributionService.class);

    private static final String DEFAULT_ZIP_FILENAME = "openautomate-extension.zip";
    private static final String CLASSPATH_LOCATION = "classpath:extension/" + DEFAULT_ZIP_FILENAME;
    private static final long MIN_ZIP_BYTES = 1024L; // Standard valid extension zip is ~48 KB

    private final OpenAutomateProperties properties;
    private final ResourceLoader resourceLoader;
    private final List<Path> devCandidates;

    @Autowired
    public ExtensionDistributionService(OpenAutomateProperties properties, ResourceLoader resourceLoader) {
        this(properties, resourceLoader, List.of(
                Paths.get("extension", "dist", DEFAULT_ZIP_FILENAME),
                Paths.get("..", "extension", "dist", DEFAULT_ZIP_FILENAME)
        ));
    }

    public ExtensionDistributionService(OpenAutomateProperties properties, ResourceLoader resourceLoader, List<Path> devCandidates) {
        this.properties = properties;
        this.resourceLoader = resourceLoader;
        this.devCandidates = devCandidates != null ? devCandidates : List.of();
    }

    /**
     * Resolves the distributable browser extension package according to documented precedence.
     *
     * @return ResolvedExtensionArtifact ready for HTTP streaming
     * @throws ExtensionPackageNotFoundException if no valid package is available
     * @throws ExtensionPackageException if package is corrupt, unreadable, or invalid
     */
    public ResolvedExtensionArtifact resolveExtensionPackage() {
        // Tier 1: Explicitly configured path override
        String configuredPathStr = properties.getExtension().getZipPath();
        if (configuredPathStr != null && !configuredPathStr.trim().isEmpty()) {
            Path configuredPath = Paths.get(configuredPathStr.trim()).toAbsolutePath().normalize();
            log.debug("Evaluating Tier 1 (Configured Path): {}", configuredPath);

            if (!Files.exists(configuredPath)) {
                log.warn("Tier 1 configuration failed: Configured extension package does not exist at {}", configuredPath);
                throw new ExtensionPackageNotFoundException(
                        "Configured browser extension package was not found. Please contact your administrator."
                );
            }

            if (!Files.isRegularFile(configuredPath) || !Files.isReadable(configuredPath)) {
                log.warn("Tier 1 configuration failed: Path {} is not a readable regular file", configuredPath);
                throw new ExtensionPackageException(
                        "Configured browser extension package is invalid or unreadable. Please check server configuration."
                );
            }

            validateZipFile(configuredPath);

            try {
                long size = Files.size(configuredPath);
                long lastModified = Files.getLastModifiedTime(configuredPath).toMillis();
                log.info("Resolved browser extension package from Tier 1 (Configured Path, {} bytes)", size);
                return new ResolvedExtensionArtifact(
                        new FileSystemResource(configuredPath),
                        size,
                        lastModified,
                        "CONFIGURED_PATH"
                );
            } catch (IOException e) {
                log.error("Failed to read attributes for configured extension package at {}: {}", configuredPath, e.getMessage());
                throw new ExtensionPackageException(
                        "Failed to read configured browser extension package. Please check server configuration.",
                        e
                );
            }
        }

        // Tier 2: Self-contained Classpath Resource
        log.debug("Evaluating Tier 2 (Classpath Resource): {}", CLASSPATH_LOCATION);
        Resource classpathResource = resourceLoader.getResource(CLASSPATH_LOCATION);
        if (classpathResource != null && classpathResource.exists() && classpathResource.isReadable()) {
            try {
                long size = classpathResource.contentLength();
                if (size >= MIN_ZIP_BYTES) {
                    validateZipResource(classpathResource);
                    long lastModified;
                    try {
                        lastModified = classpathResource.lastModified();
                    } catch (Exception ex) {
                        lastModified = System.currentTimeMillis();
                    }
                    log.info("Resolved browser extension package from Tier 2 (Classpath Resource, {} bytes)", size);
                    return new ResolvedExtensionArtifact(
                            classpathResource,
                            size,
                            lastModified,
                            "CLASSPATH"
                    );
                }
            } catch (IOException e) {
                log.debug("Classpath resource {} not usable: {}", CLASSPATH_LOCATION, e.getMessage());
            }
        }

        // Tier 3: Configured Base Directory (<baseDir>/downloads/openautomate-extension.zip)
        String baseDirStr = properties.getBaseDir();
        if (baseDirStr != null && !baseDirStr.trim().isEmpty()) {
            Path baseDirPath = Paths.get(baseDirStr.trim(), "downloads", DEFAULT_ZIP_FILENAME).toAbsolutePath().normalize();
            log.debug("Evaluating Tier 3 (Base Directory): {}", baseDirPath);
            if (Files.exists(baseDirPath) && Files.isRegularFile(baseDirPath) && Files.isReadable(baseDirPath)) {
                validateZipFile(baseDirPath);
                try {
                    long size = Files.size(baseDirPath);
                    long lastModified = Files.getLastModifiedTime(baseDirPath).toMillis();
                    log.info("Resolved browser extension package from Tier 3 (Base Directory, {} bytes)", size);
                    return new ResolvedExtensionArtifact(
                            new FileSystemResource(baseDirPath),
                            size,
                            lastModified,
                            "BASE_DIR"
                    );
                } catch (IOException e) {
                    log.error("Failed to read attributes for base directory extension package at {}: {}", baseDirPath, e.getMessage());
                    throw new ExtensionPackageException("Failed to read browser extension package from base directory.", e);
                }
            }
        }

        // Tier 4: Local Development Path Fallback
        for (Path candidate : this.devCandidates) {
            Path normalized = candidate.toAbsolutePath().normalize();
            log.debug("Evaluating Tier 4 (Local Dev Candidate): {}", normalized);
            if (Files.exists(normalized) && Files.isRegularFile(normalized) && Files.isReadable(normalized)) {
                validateZipFile(normalized);
                try {
                    long size = Files.size(normalized);
                    long lastModified = Files.getLastModifiedTime(normalized).toMillis();
                    log.info("Resolved browser extension package from Tier 4 (Local Dev Path: {}, {} bytes)", candidate, size);
                    return new ResolvedExtensionArtifact(
                            new FileSystemResource(normalized),
                            size,
                            lastModified,
                            "LOCAL_DEV"
                    );
                } catch (IOException e) {
                    log.error("Failed to read attributes for dev extension package at {}: {}", normalized, e.getMessage());
                    throw new ExtensionPackageException("Failed to read local development browser extension package.", e);
                }
            }
        }

        // If no resolution succeeds
        log.warn("Browser extension package could not be resolved from any tier (Configured, Classpath, BaseDir, LocalDev)");
        throw new ExtensionPackageNotFoundException(
                "Browser extension package is currently unavailable for download. Please contact your administrator."
        );
    }

    /**
     * Validates that a filesystem path is a non-empty, valid ZIP archive by inspecting magic bytes.
     */
    public void validateZipFile(Path path) {
        try {
            long size = Files.size(path);
            if (size < MIN_ZIP_BYTES) {
                log.warn("Extension package at {} has invalid size: {} bytes (minimum required: {})", path, size, MIN_ZIP_BYTES);
                throw new ExtensionPackageException(
                        "Browser extension package is corrupt or incomplete (size too small). Please check server configuration."
                );
            }

            try (InputStream is = Files.newInputStream(path)) {
                validateZipMagicBytes(is, path.toString());
            }
        } catch (IOException e) {
            log.error("IO error validating extension package at {}: {}", path, e.getMessage());
            throw new ExtensionPackageException(
                    "Failed to validate browser extension package integrity. Please check server configuration.",
                    e
            );
        }
    }

    /**
     * Validates that a Spring Resource contains a valid ZIP archive by inspecting magic bytes.
     */
    public void validateZipResource(Resource resource) {
        try (InputStream is = resource.getInputStream()) {
            validateZipMagicBytes(is, resource.getDescription());
        } catch (IOException e) {
            log.error("IO error validating extension package resource {}: {}", resource.getDescription(), e.getMessage());
            throw new ExtensionPackageException(
                    "Failed to validate browser extension package resource integrity.",
                    e
            );
        }
    }

    private void validateZipMagicBytes(InputStream is, String locationDescription) throws IOException {
        byte[] magic = new byte[4];
        int bytesRead = is.read(magic);
        if (bytesRead < 4) {
            log.warn("Corrupt ZIP at {}: stream ended before reading 4 magic bytes", locationDescription);
            throw new ExtensionPackageException(
                    "Browser extension package is corrupt or incomplete. Please check server configuration."
            );
        }

        // Standard ZIP header signature: 0x50, 0x4B, 0x03, 0x04 (PK\x03\x04)
        // Spanned/Empty archive headers: 0x50, 0x4B, 0x05, 0x06 or 0x50, 0x4B, 0x07, 0x08
        boolean isZip = magic[0] == 0x50 && magic[1] == 0x4B &&
                ((magic[2] == 0x03 && magic[3] == 0x04) ||
                 (magic[2] == 0x05 && magic[3] == 0x06) ||
                 (magic[2] == 0x07 && magic[3] == 0x08));

        if (!isZip) {
            log.warn("Invalid ZIP signature at {}: [0x{:02X}, 0x{:02X}, 0x{:02X}, 0x{:02X}]",
                    locationDescription, magic[0], magic[1], magic[2], magic[3]);
            throw new ExtensionPackageException(
                    "Browser extension package is corrupt or invalid format. Please check server configuration."
            );
        }
    }
}
