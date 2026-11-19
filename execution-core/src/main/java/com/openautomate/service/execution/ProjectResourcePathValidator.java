package com.openautomate.service.execution;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Validates and canonicalizes project resource paths strictly on the node executing browser operations.
 * Enforces boundary containment, symlink escape rejection, path traversal rejection,
 * existence, and readability checks.
 */
@Component
public class ProjectResourcePathValidator {

    private static final Logger log = LoggerFactory.getLogger(ProjectResourcePathValidator.class);
    private static final Pattern WINDOWS_DRIVE_PATTERN = Pattern.compile("^[a-zA-Z]:.*");

    /**
     * Validates a project-relative resource reference before attempting any filesystem resolution or network download.
     * Enforces: non-blank, no null bytes, no unresolved variables (${...} or {...}), no absolute path escapes,
     * no parent traversal tokens (../, ..\, %252e%252e%252f).
     *
     * @param relativePath candidate project-relative path
     * @return trimmed relative path string
     * @throws ResourceSecurityException if reference violates security boundaries or is unresolvable
     */
    public String validateRelativeReference(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new ResourceSecurityException("Resource path must not be null or blank", relativePath, "BLANK_PATH");
        }

        // 1. Reject null bytes and illegal control characters
        if (relativePath.indexOf('\0') >= 0) {
            throw new ResourceSecurityException("Resource path contains null byte injection attempt", relativePath, "NULL_BYTE");
        }

        String trimmed = relativePath.trim();

        // 2. Reject unresolved variable expressions (${varName} or {varName})
        if (trimmed.contains("${") || (trimmed.contains("{") && trimmed.contains("}"))) {
            throw new ResourceSecurityException(
                    "Unresolved variable expression detected in resource path: " + relativePath,
                    relativePath,
                    "UNRESOLVED_VARIABLE"
            );
        }

        // Detect and decode nested percent-encoding to eliminate double-encoding bypass attempts (%252e%252e)
        String decoded = trimmed;
        try {
            while (decoded.contains("%")) {
                String next = java.net.URLDecoder.decode(decoded, java.nio.charset.StandardCharsets.UTF_8);
                if (next.equals(decoded)) break;
                decoded = next;
            }
        } catch (Exception ignored) {
        }

        if (decoded.indexOf('\0') >= 0) {
            throw new ResourceSecurityException("Resource path contains encoded null byte injection attempt", relativePath, "NULL_BYTE");
        }

        // 3. Reject absolute escapes (Unix, Windows UNC, Windows drive letters)
        if (trimmed.startsWith("/") || trimmed.startsWith("\\") || trimmed.startsWith("~") || WINDOWS_DRIVE_PATTERN.matcher(trimmed).matches()
                || decoded.startsWith("/") || decoded.startsWith("\\") || decoded.startsWith("~") || WINDOWS_DRIVE_PATTERN.matcher(decoded).matches()) {
            throw new ResourceSecurityException("Absolute paths are forbidden. Project-relative paths required: " + relativePath, relativePath, "ABSOLUTE_PATH");
        }

        // 4. Reject explicit parent traversal tokens across both literal and decoded paths
        for (String checkStr : List.of(trimmed, decoded)) {
            String normalizedSeparators = checkStr.replace('\\', '/');
            for (String seg : normalizedSeparators.split("/+")) {
                if ("..".equals(seg)) {
                    throw new ResourceSecurityException("Path traversal sequence '..' detected: " + relativePath, relativePath, "PATH_TRAVERSAL");
                }
            }
        }

        return trimmed;
    }

    /**
     * Validates and resolves a single project-relative resource path against the node's resource base directory.
     *
     * @param resourceBaseDir canonical resources root on the executing host
     * @param relativePath    project-relative path specified by the step (after variable interpolation)
     * @return canonical real Path to the verified file
     * @throws ResourceSecurityException if the path violates security boundaries, does not exist, or is unreadable
     */
    public Path validateAndResolve(Path resourceBaseDir, String relativePath) {
        if (resourceBaseDir == null) {
            throw new ResourceSecurityException("Resource base directory cannot be null", relativePath, "NULL_BASE_DIR");
        }

        if (!Files.exists(resourceBaseDir) || !Files.isDirectory(resourceBaseDir)) {
            throw new ResourceSecurityException(
                    "Resource base directory does not exist or is not a directory: " + resourceBaseDir,
                    relativePath,
                    "INVALID_BASE_DIR"
            );
        }

        Path realBaseDir;
        try {
            realBaseDir = resourceBaseDir.toRealPath();
        } catch (IOException e) {
            throw new ResourceSecurityException(
                    "Failed to resolve real path of resource base directory: " + e.getMessage(),
                    relativePath,
                    "BASE_DIR_RESOLUTION_FAILED"
            );
        }

        String validRelPath = validateRelativeReference(relativePath);

        // Resolve against realBaseDir and normalize
        Path normalized = realBaseDir.resolve(validRelPath).normalize();

        // Check preliminary containment before inspecting filesystem
        if (!normalized.startsWith(realBaseDir)) {
            throw new ResourceSecurityException("Path resolves outside resource root: " + relativePath, relativePath, "OUTSIDE_ROOT");
        }

        // 5. Verify file exists
        if (!Files.exists(normalized)) {
            throw new ResourceSecurityException("Project resource does not exist: " + relativePath, relativePath, "FILE_NOT_FOUND");
        }

        // 6. Verify regular file, not a directory or special file
        if (Files.isDirectory(normalized)) {
            throw new ResourceSecurityException("Resource target is a directory, not a file: " + relativePath, relativePath, "DIRECTORY_TARGET");
        }

        if (!Files.isRegularFile(normalized)) {
            throw new ResourceSecurityException("Resource target is not a regular file: " + relativePath, relativePath, "NOT_REGULAR_FILE");
        }

        // 7. Verify readability
        if (!Files.isReadable(normalized)) {
            throw new ResourceSecurityException("Resource file is not readable: " + relativePath, relativePath, "UNREADABLE_FILE");
        }

        // 8. Canonical real-path resolution (resolves symlinks) and verify containment of final target
        Path realPath;
        try {
            realPath = normalized.toRealPath();
        } catch (IOException e) {
            throw new ResourceSecurityException("Failed to resolve canonical real path: " + e.getMessage(), relativePath, "REALPATH_FAILED");
        }

        if (!realPath.startsWith(realBaseDir)) {
            throw new ResourceSecurityException(
                    "Symlink escape detected. Canonical target resolves outside project resource root: " + relativePath,
                    relativePath,
                    "SYMLINK_ESCAPE"
            );
        }

        log.debug("Validated project resource '{}' -> '{}'", relativePath, realPath);
        return realPath;
    }

    /**
     * Validates and resolves multiple project-relative resource paths.
     * Enforces non-empty list, no duplicate paths, and validates each path individually.
     *
     * @param resourceBaseDir canonical resources root on the executing host
     * @param relativePaths   list of project-relative paths
     * @return list of canonical real Paths
     */
    public List<Path> validateAndResolveAll(Path resourceBaseDir, List<String> relativePaths) {
        if (relativePaths == null || relativePaths.isEmpty()) {
            throw new ResourceSecurityException("File paths list must not be null or empty", null, "EMPTY_FILE_LIST");
        }

        Set<String> seen = new HashSet<>();
        List<Path> resolvedPaths = new ArrayList<>(relativePaths.size());

        for (String relPath : relativePaths) {
            if (relPath == null || relPath.isBlank()) {
                throw new ResourceSecurityException("Resource path in list must not be null or blank", relPath, "BLANK_PATH_IN_LIST");
            }
            String trimmed = relPath.trim();
            if (!seen.add(trimmed)) {
                throw new ResourceSecurityException("Duplicate resource path in upload list: " + trimmed, trimmed, "DUPLICATE_FILE_PATH");
            }
            resolvedPaths.add(validateAndResolve(resourceBaseDir, trimmed));
        }

        return resolvedPaths;
    }
}
