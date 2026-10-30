package com.openautomate.service.cluster;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Deterministic 64-bit advisory lock key generator combining an 8-bit namespace
 * with a 56-bit SHA-256 digest, strictly enforcing the multi-stage filesystem security contract.
 */
public final class ClusteredLockKeyGenerator {

    public static final byte NS_PROJECT_MUTATION = 0x01;
    public static final byte NS_PATH_PROVISIONING = 0x02;
    public static final byte NS_SCHEDULER_LEADER = 0x03;
    public static final byte NS_SCHEDULER_MISFIRE = 0x04;
    public static final byte NS_WORKSPACE_QUARANTINE = 0x05;

    private static final long DIGEST_56_MASK = 0x00FFFFFFFFFFFFFFL;
    private static final Pattern SAFE_DIRECTORY_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]+$");

    private ClusteredLockKeyGenerator() {}

    /**
     * Generates a 64-bit advisory lock key for a Project ID (UUID or slug).
     * Locks logical project mutations independently of local filesystem mount paths.
     */
    public static long projectKey(String projectId) {
        Objects.requireNonNull(projectId, "projectId must not be null");
        String canonical = projectId.trim().toLowerCase(Locale.ROOT);
        return assembleKey(NS_PROJECT_MUTATION, sha256To56Bit(canonical));
    }

    /**
     * Generates a 64-bit advisory lock key for a filesystem Path during provisioning.
     *
     * Security Contract:
     * 1. canonicalWorkspaceRoot must be the pre-validated physical workspace root
     *    (verified via Path.toRealPath() during application startup).
     * 2. Lexical validation: relative paths are resolved against canonicalWorkspaceRoot;
     *    candidate must lexically start with canonicalWorkspaceRoot (rejecting ../ escapes).
     * 3. Nonexistent targets: toRealPath() cannot resolve a nonexistent final path.
     *    The algorithm finds the deepest existing ancestor, resolves it with
     *    toRealPath(LinkOption.NOFOLLOW_LINKS), and verifies physical containment.
     * 4. Strict symlink prohibition: all path components from canonicalWorkspaceRoot to
     *    existing ancestor are checked with Files.isSymbolicLink(); symlinks throw SecurityException.
     * 5. Uncreated leaf components are validated against SAFE_DIRECTORY_PATTERN.
     * 6. Normalized relative paths use POSIX forward slashes ('/') without trailing slashes.
     * 7. Character casing is preserved as-is.
     */
    public static long pathKey(Path path, Path canonicalWorkspaceRoot) {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(canonicalWorkspaceRoot, "canonicalWorkspaceRoot must not be null");

        // 1. Preliminary lexical normalization and containment check
        Path candidate = path.isAbsolute() ? path.normalize() : canonicalWorkspaceRoot.resolve(path).normalize();
        if (!candidate.startsWith(canonicalWorkspaceRoot)) {
            throw new IllegalArgumentException(
                    String.format("Path '%s' escapes permitted workspace root '%s'", path, canonicalWorkspaceRoot));
        }

        // 2. Physical ancestor resolution & symlink verification
        verifyPhysicalContainmentAndNoSymlinks(canonicalWorkspaceRoot, candidate);

        // 3. Compute canonical relative POSIX string
        Path relative = canonicalWorkspaceRoot.relativize(candidate).normalize();
        String normalizedPathString = relative.toString().replace('\\', '/');
        if (normalizedPathString.endsWith("/")) {
            normalizedPathString = normalizedPathString.substring(0, normalizedPathString.length() - 1);
        }

        return assembleKey(NS_PATH_PROVISIONING, sha256To56Bit(normalizedPathString));
    }

    private static void verifyPhysicalContainmentAndNoSymlinks(Path canonicalRoot, Path candidate) {
        Path existing = candidate;
        while (!Files.exists(existing, LinkOption.NOFOLLOW_LINKS) && existing.getParent() != null && !existing.equals(canonicalRoot)) {
            Path fileName = existing.getFileName();
            if (fileName != null && !SAFE_DIRECTORY_PATTERN.matcher(fileName.toString()).matches()) {
                throw new IllegalArgumentException("Invalid path segment name: " + fileName);
            }
            existing = existing.getParent();
        }

        // Verify existing component physically resides within canonicalRoot
        try {
            Path realExisting = existing.toRealPath(LinkOption.NOFOLLOW_LINKS);
            if (!realExisting.startsWith(canonicalRoot)) {
                throw new SecurityException(
                        String.format("Path '%s' resolves physically outside workspace root '%s'", candidate, canonicalRoot));
            }
        } catch (IOException e) {
            throw new SecurityException("Failed to resolve physical path for: " + existing, e);
        }

        // Verify no component along the path from canonicalRoot to existing is a symbolic link
        Path current = canonicalRoot;
        Path rel = canonicalRoot.relativize(existing);
        for (Path segment : rel) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw new SecurityException("Symbolic links are strictly prohibited in workspace paths: " + current);
            }
        }
    }

    public static long schedulerLeaderKey() {
        return assembleKey(NS_SCHEDULER_LEADER, 0L);
    }

    public static long schedulerMisfireKey() {
        return assembleKey(NS_SCHEDULER_MISFIRE, 0L);
    }

    public static long workspaceQuarantineKey() {
        return assembleKey(NS_WORKSPACE_QUARANTINE, 0L);
    }

    private static long assembleKey(byte namespace, long digest56) {
        return (((long) namespace & 0xFFL) << 56) | (digest56 & DIGEST_56_MASK);
    }

    private static long sha256To56Bit(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            long val = 0L;
            for (int i = 0; i < 7; i++) {
                val = (val << 8) | (hash[i] & 0xFFL);
            }
            return val & DIGEST_56_MASK;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}

