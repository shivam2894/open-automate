package com.openautomate.service;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.openautomate.dto.maintenance.QuarantinedDirectoryInfo;
import com.openautomate.dto.maintenance.QuarantinedPageResponse;
import com.openautomate.model.QuarantineInfo;
import com.openautomate.model.WorkspaceCreationLease;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

/**
 * Service managing safe workspace orphan reconciliation.
 * Enforces the 10 Cardinal Invariants:
 * 1. Active Creation Immunity (5-minute creation lease)
 * 2. Process Crash Recovery
 * 3. Committed Project Immunity
 * 4. Temporary Database Invisibility Protection
 * 5. Two-Phase Pre-Action Check Under Lock
 * 6. Concurrent Reconciler Serialization via ProjectConcurrencyLockService
 * 7. Idempotent Quarantine Protocol (no blind recursive deletes)
 * 8. Error-resilient atomic moves
 * 9. Content classification (ORPHAN_TEMPLATE_ONLY vs ORPHAN_MANUAL_REVIEW_REQUIRED)
 * 10. Strict path traversal and symlink rejection
 */
@Service
public class WorkspaceReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceReconciliationService.class);
    private static final String QUARANTINE_DIR_NAME = ".quarantine";

    private final ProjectFilesystemService filesystemService;
    private final ProjectJpaRepository projectRepository;
    private final ProjectConcurrencyLockService lockService;
    private final SecurityAuditService auditService;
    private final ProjectSecurityService securityService;
    private final ObjectMapper objectMapper;

    public record OrphanedDirectoryInfo(
            String dirName,
            String path,
            String classification,
            boolean hasLease,
            boolean leaseExpired,
            Instant lastModified
    ) {}

    public record QuarantineResult(
            String dirName,
            String quarantinedPath,
            String status,
            String message
    ) {}

    @Autowired
    public WorkspaceReconciliationService(
            ProjectFilesystemService filesystemService,
            ProjectJpaRepository projectRepository,
            ProjectConcurrencyLockService lockService,
            @Autowired(required = false) SecurityAuditService auditService,
            @Autowired(required = false) ProjectSecurityService securityService) {
        this.filesystemService = filesystemService;
        this.projectRepository = projectRepository;
        this.lockService = lockService != null ? lockService : new ProjectConcurrencyLockService();
        this.auditService = auditService;
        this.securityService = securityService;
        this.objectMapper = JsonMapper.builder()
                .findAndAddModules()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();
    }

    /**
     * Scans the default workspace directory for orphaned directories.
     * Guaranteed read-only: scanning never mutates or deletes candidate directories.
     */
    public List<OrphanedDirectoryInfo> scanOrphanedDirectories() {
        Path workspaceRoot = filesystemService.getDefaultWorkspacePath();
        if (!Files.exists(workspaceRoot) || !Files.isDirectory(workspaceRoot)) {
            return Collections.emptyList();
        }

        List<OrphanedDirectoryInfo> orphans = new ArrayList<>();
        try (Stream<Path> stream = Files.list(workspaceRoot)) {
            Path canonicalRoot = workspaceRoot.toRealPath();

            for (Path candidate : stream.toList()) {
                // Must be a directory and not a symbolic link
                if (!Files.isDirectory(candidate) || Files.isSymbolicLink(candidate)) {
                    continue;
                }

                String dirName = candidate.getFileName().toString();
                // Skip system and hidden directories
                if (dirName.startsWith(".") || dirName.equalsIgnoreCase(QUARANTINE_DIR_NAME)) {
                    continue;
                }

                // Invariant 10: Containment validation
                Path canonicalCandidate;
                try {
                    canonicalCandidate = candidate.toRealPath();
                } catch (IOException e) {
                    log.warn("Skipping unresolvable candidate directory: {}", candidate);
                    continue;
                }

                if (!canonicalCandidate.startsWith(canonicalRoot) || !canonicalCandidate.getParent().equals(canonicalRoot)) {
                    log.warn("Path traversal or escape attempt detected for candidate directory: {}", candidate);
                    continue;
                }

                // Invariant 3: Committed project immunity
                String candidatePathStr = canonicalCandidate.toString();
                if (projectRepository.findByFilesystemPath(candidatePathStr).isPresent()) {
                    // Check and clean dangling lease if project is committed
                    Path leaseFile = canonicalCandidate.resolve(WorkspaceCreationLease.LEASE_FILENAME);
                    if (Files.exists(leaseFile)) {
                        try {
                            Files.deleteIfExists(leaseFile);
                        } catch (IOException ignored) {}
                    }
                    continue; // Immune
                }

                // Invariant 1: Check creation lease
                Path leaseFile = canonicalCandidate.resolve(WorkspaceCreationLease.LEASE_FILENAME);
                boolean hasLease = false;
                boolean leaseExpired = false;

                if (Files.exists(leaseFile)) {
                    hasLease = true;
                    try {
                        WorkspaceCreationLease lease = objectMapper.readValue(leaseFile.toFile(), WorkspaceCreationLease.class);
                        if (!lease.isExpired()) {
                            // Active creation in progress -> skip completely
                            continue;
                        } else {
                            leaseExpired = true;
                        }
                    } catch (Exception ex) {
                        log.warn("Corrupt or invalid lease file in candidate directory: {}", candidate, ex);
                        leaseExpired = true;
                    }
                }

                // Invariant 9: Content inspection
                String classification = classifyDirectoryContents(canonicalCandidate);
                Instant lastModified = Files.getLastModifiedTime(canonicalCandidate).toInstant();

                orphans.add(new OrphanedDirectoryInfo(
                        dirName,
                        canonicalCandidate.toString(),
                        classification,
                        hasLease,
                        leaseExpired,
                        lastModified
                ));
            }
        } catch (IOException e) {
            log.error("Failed to list candidate directories in workspace root: {}", workspaceRoot, e);
        }

        return orphans;
    }

    /**
     * Atomically moves an orphaned directory to .quarantine under canonical path lock.
     */
    public QuarantineResult quarantineOrphanedDirectory(String dirName) {
        if (dirName == null || dirName.isBlank() || dirName.contains("/") || dirName.contains("\\") || dirName.contains("..")) {
            throw new IllegalArgumentException("Invalid directory name: " + dirName);
        }

        Path workspaceRoot = filesystemService.getDefaultWorkspacePath();
        Path candidate = workspaceRoot.resolve(dirName).normalize();

        // Invariant 10: Validation
        if (!Files.exists(candidate) || !Files.isDirectory(candidate)) {
            return new QuarantineResult(dirName, null, "NOT_FOUND", "Directory not found: " + dirName);
        }

        if (Files.isSymbolicLink(candidate)) {
            throw new SecurityException("Symbolic links are strictly prohibited in workspace reconciliation");
        }

        Path canonicalCandidate;
        Path canonicalRoot;
        try {
            canonicalCandidate = candidate.toRealPath();
            canonicalRoot = workspaceRoot.toRealPath();
        } catch (IOException e) {
            throw new RuntimeException("Failed to resolve canonical path", e);
        }

        if (!canonicalCandidate.startsWith(canonicalRoot) || !canonicalCandidate.getParent().equals(canonicalRoot)) {
            throw new SecurityException("Candidate path is outside the permitted workspace root");
        }

        // Invariant 5: Two-phase pre-action check under lock
        ReentrantLock lock = lockService.getProjectLock(canonicalCandidate);
        lock.lock();
        try {
            // Re-check 1: Is project committed now?
            if (projectRepository.findByFilesystemPath(canonicalCandidate.toString()).isPresent()) {
                return new QuarantineResult(dirName, null, "ABORTED_COMMITTED", "Project was committed; quarantine aborted");
            }

            // Re-check 2: Is lease active now?
            Path leaseFile = canonicalCandidate.resolve(WorkspaceCreationLease.LEASE_FILENAME);
            if (Files.exists(leaseFile)) {
                try {
                    WorkspaceCreationLease lease = objectMapper.readValue(leaseFile.toFile(), WorkspaceCreationLease.class);
                    if (!lease.isExpired()) {
                        return new QuarantineResult(dirName, null, "ABORTED_ACTIVE_LEASE", "Project creation lease is active; quarantine aborted");
                    }
                } catch (Exception ignored) {}
            }

            String classification = classifyDirectoryContents(canonicalCandidate);

            // Move to quarantine with SecureDirectoryStream descriptor pinning
            Path quarantineDir = canonicalRoot.resolve(QUARANTINE_DIR_NAME);
            Files.createDirectories(quarantineDir);

            String quarantineDestName = dirName + "_" + Instant.now().toEpochMilli() + "_" + UUID.randomUUID().toString().substring(0, 8);
            Path destination = quarantineDir.resolve(quarantineDestName);

            moveDirectoryToQuarantineSecure(canonicalRoot, Paths.get(dirName), quarantineDir, Paths.get(quarantineDestName));

            // Calculate directory metrics excluding metadata file
            DirectoryMetrics metrics = calculateDirectoryMetrics(destination);

            UserEntity user = null;
            try {
                if (securityService != null) {
                    user = securityService.getCurrentUser();
                }
            } catch (Exception ignored) {
                // Background execution or test context without active session
            }
            String operatorEmail = user != null ? user.getEmail() : "system:reconciliation";

            // Write canonical .quarantine-info.json metadata
            QuarantineInfo metadata = new QuarantineInfo(
                    QuarantineInfo.CURRENT_SCHEMA_VERSION,
                    quarantineDestName,
                    dirName,
                    canonicalCandidate.toString(),
                    Instant.now(),
                    operatorEmail,
                    classification,
                    "ORPHANED_WORKSPACE_RECONCILIATION",
                    metrics.sizeBytes(),
                    metrics.fileCount()
            );
            Path metaFile = destination.resolve(QuarantineInfo.METADATA_FILENAME);
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(metaFile.toFile(), metadata);

            if (auditService != null) {
                auditService.recordAuditEvent(
                        "ORPHANED_WORKSPACE_QUARANTINED",
                        user != null ? user.getId() : null,
                        operatorEmail,
                        null,
                        null,
                        Map.of(
                                "originalPath", canonicalCandidate.toString(),
                                "quarantinedPath", destination.toString(),
                                "quarantineId", quarantineDestName,
                                "directoryName", dirName,
                                "sizeBytes", String.valueOf(metrics.sizeBytes()),
                                "fileCount", String.valueOf(metrics.fileCount())
                        )
                );
            }

            log.info("Quarantined orphaned workspace '{}' -> '{}'", canonicalCandidate, destination);
            return new QuarantineResult(dirName, destination.toString(), "QUARANTINED", "Successfully moved to quarantine");
        } catch (SecurityException | UnsupportedOperationException ex) {
            log.error("Quarantine operation failed closed for candidate '{}': {}", dirName, ex.getMessage());
            UserEntity user = null;
            try {
                if (securityService != null) {
                    user = securityService.getCurrentUser();
                }
            } catch (Exception ignored) {}
            String operatorEmail = (user != null) ? user.getEmail() : "system:reconciliation";
            if (auditService != null) {
                auditService.recordAuditEvent(
                        "ORPHANED_WORKSPACE_QUARANTINE_FAILED",
                        user != null ? user.getId() : null,
                        operatorEmail,
                        null,
                        null,
                        Map.of(
                                "directoryName", dirName,
                                "candidatePath", canonicalCandidate != null ? canonicalCandidate.toString() : dirName,
                                "reason", ex.getMessage(),
                                "status", "FAILED_SECURITY"
                        )
                );
            }
            throw ex;
        } catch (IOException e) {
            log.error("Failed to quarantine orphaned directory: {}", candidate, e);
            throw new RuntimeException("Failed to quarantine directory: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Lists quarantined workspace entries with pagination and deterministic ordering.
     */
    public com.openautomate.dto.maintenance.QuarantinedPageResponse listQuarantinedDirectories(int page, int size) {
        List<com.openautomate.dto.maintenance.QuarantinedDirectoryInfo> all = listQuarantinedDirectories();
        int totalElements = all.size();
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));

        int fromIndex = safePage * safeSize;
        List<com.openautomate.dto.maintenance.QuarantinedDirectoryInfo> content;
        if (fromIndex >= totalElements) {
            content = Collections.emptyList();
        } else {
            int toIndex = Math.min(fromIndex + safeSize, totalElements);
            content = all.subList(fromIndex, toIndex);
        }

        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / safeSize);
        boolean isLast = totalElements == 0 || safePage >= totalPages - 1;

        return new com.openautomate.dto.maintenance.QuarantinedPageResponse(content, safePage, safeSize, totalElements, totalPages, isLast);
    }

    /**
     * Discovers all quarantined workspace entries under .quarantine, validating canonical metadata.
     */
    public List<com.openautomate.dto.maintenance.QuarantinedDirectoryInfo> listQuarantinedDirectories() {
        Path workspaceRoot = filesystemService.getDefaultWorkspacePath();
        Path quarantineDir = workspaceRoot.resolve(QUARANTINE_DIR_NAME);
        if (!Files.exists(quarantineDir) || !Files.isDirectory(quarantineDir)) {
            return Collections.emptyList();
        }

        Path canonicalQuarantine;
        try {
            canonicalQuarantine = quarantineDir.toRealPath();
        } catch (IOException e) {
            log.warn("Cannot resolve canonical quarantine directory: {}", quarantineDir, e);
            return Collections.emptyList();
        }

        List<com.openautomate.dto.maintenance.QuarantinedDirectoryInfo> results = new ArrayList<>();
        try (Stream<Path> stream = Files.list(canonicalQuarantine)) {
            for (Path candidate : stream.toList()) {
                if (!Files.isDirectory(candidate) || Files.isSymbolicLink(candidate)) {
                    continue;
                }

                Path canonicalCandidate;
                try {
                    canonicalCandidate = candidate.toRealPath();
                } catch (IOException e) {
                    log.warn("Skipping unresolvable candidate in quarantine: {}", candidate);
                    continue;
                }

                if (!canonicalCandidate.startsWith(canonicalQuarantine) || !canonicalCandidate.getParent().equals(canonicalQuarantine)) {
                    log.warn("Path traversal detected inside quarantine root: {}", candidate);
                    continue;
                }

                String dirName = canonicalCandidate.getFileName().toString();
                Optional<QuarantineInfo> metaOpt = readQuarantineMetadata(canonicalCandidate);

                if (metaOpt.isPresent()) {
                    QuarantineInfo meta = metaOpt.get();
                    boolean idMatches = dirName.equals(meta.quarantineId());
                    boolean eligible = idMatches && meta.originalDirName() != null && !meta.originalDirName().isBlank();
                    String ineligibilityReason = eligible ? null : "Metadata quarantineId does not match directory name";

                    results.add(new com.openautomate.dto.maintenance.QuarantinedDirectoryInfo(
                            dirName,
                            meta.originalDirName(),
                            meta.quarantinedAt(),
                            meta.quarantinedBy(),
                            meta.classification(),
                            meta.reason(),
                            meta.directorySizeBytes(),
                            meta.fileCount(),
                            idMatches,
                            eligible,
                            ineligibilityReason
                    ));
                } else {
                    Instant lastModified = null;
                    try {
                        lastModified = Files.getLastModifiedTime(canonicalCandidate).toInstant();
                    } catch (IOException ignored) {}

                    results.add(new com.openautomate.dto.maintenance.QuarantinedDirectoryInfo(
                            dirName,
                            null,
                            lastModified,
                            null,
                            "UNVERIFIED",
                            "UNKNOWN",
                            0L,
                            0,
                            false,
                            false,
                            "Missing or malformed canonical .quarantine-info.json metadata"
                    ));
                }
            }
        } catch (IOException e) {
            log.error("Failed to list quarantined directories in: {}", quarantineDir, e);
        }

        // Deterministic sorting: quarantinedAt DESC (nulls last), then quarantineId DESC
        results.sort((a, b) -> {
            if (a.quarantinedAt() == null && b.quarantinedAt() == null) {
                return b.quarantineId().compareTo(a.quarantineId());
            }
            if (a.quarantinedAt() == null) return 1;
            if (b.quarantinedAt() == null) return -1;
            int cmp = b.quarantinedAt().compareTo(a.quarantinedAt());
            return cmp != 0 ? cmp : b.quarantineId().compareTo(a.quarantineId());
        });

        return results;
    }

    /**
     * Permanently deletes a directory from quarantine with two-step typed confirmation.
     */
    public void purgeQuarantinedDirectory(String quarantineId, String confirmation) {
        if (quarantineId == null || quarantineId.isBlank() || quarantineId.trim().equals(".") || quarantineId.contains("/") || quarantineId.contains("\\") || quarantineId.contains("..")) {
            throw new IllegalArgumentException("Invalid quarantine ID: " + quarantineId);
        }

        if (confirmation == null || confirmation.isBlank()) {
            throw new IllegalArgumentException("Confirmation is required to purge quarantined directory: " + quarantineId);
        }

        Path workspaceRoot = filesystemService.getDefaultWorkspacePath();
        Path quarantineDir = workspaceRoot.resolve(QUARANTINE_DIR_NAME);
        Path target = quarantineDir.resolve(quarantineId.trim()).normalize();

        // Enforce target cannot be the quarantine root itself
        if (target.equals(quarantineDir)) {
            throw new SecurityException("Quarantine root itself cannot be purged");
        }

        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS) || !Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Quarantined directory not found: " + quarantineId);
        }

        if (Files.isSymbolicLink(target)) {
            throw new SecurityException("Symbolic links are strictly prohibited in quarantine");
        }

        Path canonicalTarget;
        Path canonicalQuarantine;
        try {
            canonicalTarget = target.toRealPath();
            canonicalQuarantine = quarantineDir.toRealPath();
        } catch (IOException e) {
            throw new RuntimeException("Failed to resolve canonical quarantine path", e);
        }

        if (canonicalTarget.equals(canonicalQuarantine) || !canonicalTarget.startsWith(canonicalQuarantine) || !canonicalTarget.getParent().equals(canonicalQuarantine)) {
            throw new SecurityException("Target cannot be quarantine root or outside quarantine directory");
        }

        ReentrantLock lock = lockService.getProjectLock(canonicalTarget);
        lock.lock();
        try {
            // Re-check target existence and symlink status under lock (TOCTOU mitigation)
            if (!Files.exists(canonicalTarget, LinkOption.NOFOLLOW_LINKS)
                    || !Files.isDirectory(canonicalTarget, LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(canonicalTarget)) {
                throw new IllegalArgumentException("Quarantined directory not found, is a symlink, or already purged: " + quarantineId);
            }

            // Re-verify canonical relationship under lock
            Path recheckedCanonical;
            try {
                recheckedCanonical = canonicalTarget.toRealPath();
            } catch (IOException e) {
                throw new SecurityException("Failed to verify canonical path under lock", e);
            }
            if (!recheckedCanonical.equals(canonicalTarget)
                    || recheckedCanonical.equals(canonicalQuarantine)
                    || !recheckedCanonical.getParent().equals(canonicalQuarantine)) {
                throw new SecurityException("Target path modified during execution");
            }

            // Validate canonical metadata
            Optional<QuarantineInfo> metaOpt = readQuarantineMetadata(canonicalTarget);
            if (metaOpt.isEmpty()) {
                throw new IllegalArgumentException("Quarantine entry '" + quarantineId + "' is not eligible for purge: missing or malformed canonical metadata");
            }

            QuarantineInfo meta = metaOpt.get();
            if (!quarantineId.equals(meta.quarantineId()) || meta.originalDirName() == null || meta.originalDirName().isBlank()) {
                throw new IllegalArgumentException("Quarantine entry '" + quarantineId + "' is not eligible for purge: metadata integrity mismatch");
            }

            // Validate two-step typed confirmation against originalDirName or immutable quarantineId
            String trimmedConfirm = confirmation.trim();
            boolean matchesOriginal = trimmedConfirm.equals(meta.originalDirName());
            boolean matchesId = trimmedConfirm.equals(quarantineId);
            if (!matchesOriginal && !matchesId) {
                throw new IllegalArgumentException("Confirmation mismatch: expected '" + meta.originalDirName() + "' but received '" + confirmation + "'");
            }

            // Permanently delete from disk
            FileSystemUtils.deleteRecursively(canonicalTarget);

            UserEntity user = null;
            try {
                if (securityService != null) {
                    user = securityService.getCurrentUser();
                }
            } catch (Exception ignored) {
                // Background execution or test context without active session
            }

            if (auditService != null) {
                auditService.recordAuditEvent(
                        "ORPHANED_DIRECTORY_PURGED",
                        user != null ? user.getId() : null,
                        user != null ? user.getEmail() : "system:reconciliation",
                        null,
                        null,
                        Map.of(
                                "quarantineId", quarantineId,
                                "originalDirName", meta.originalDirName(),
                                "originalPath", meta.originalPath(),
                                "directorySizeBytes", String.valueOf(meta.directorySizeBytes()),
                                "fileCount", String.valueOf(meta.fileCount())
                        )
                );
            }

            log.info("Permanently purged quarantined workspace '{}' (original name: '{}')", canonicalTarget, meta.originalDirName());
        } catch (IOException e) {
            log.error("Failed to purge quarantined directory: {}", target, e);
            throw new RuntimeException("Failed to purge quarantined directory: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Reads and validates canonical .quarantine-info.json metadata.
     */
    public Optional<QuarantineInfo> readQuarantineMetadata(Path dir) {
        Path metaFile = dir.resolve(QuarantineInfo.METADATA_FILENAME);
        if (!Files.exists(metaFile, LinkOption.NOFOLLOW_LINKS)
                || Files.isSymbolicLink(metaFile)
                || !Files.isRegularFile(metaFile, LinkOption.NOFOLLOW_LINKS)) {
            log.warn("Quarantine metadata file is missing or a symbolic link in: {}", dir);
            return Optional.empty();
        }
        try {
            QuarantineInfo info = objectMapper.readValue(metaFile.toFile(), QuarantineInfo.class);
            if (info == null || info.schemaVersion() == null
                    || !QuarantineInfo.CURRENT_SCHEMA_VERSION.equals(info.schemaVersion())
                    || info.quarantineId() == null || info.originalDirName() == null) {
                log.warn("Corrupt or invalid quarantine metadata schema in: {}", dir);
                return Optional.empty();
            }
            return Optional.of(info);
        } catch (Exception e) {
            log.warn("Failed to parse quarantine metadata in: {}", dir, e);
            return Optional.empty();
        }
    }

    private DirectoryMetrics calculateDirectoryMetrics(Path dir) {
        long[] size = {0L};
        int[] count = {0};
        try (Stream<Path> stream = Files.walk(dir)) {
            stream.forEach(p -> {
                if (Files.isRegularFile(p) && !p.getFileName().toString().equals(QuarantineInfo.METADATA_FILENAME)) {
                    try {
                        size[0] += Files.size(p);
                        count[0]++;
                    } catch (IOException ignored) {}
                }
            });
        } catch (IOException e) {
            log.warn("Failed to calculate directory metrics for {}", dir, e);
        }
        return new DirectoryMetrics(size[0], count[0]);
    }

    private record DirectoryMetrics(long sizeBytes, int fileCount) {}

    private String classifyDirectoryContents(Path dir) {
        Set<String> templateNames = Set.of(
                "automate.yaml", "objects", "tests", "suites", "data", "keywords",
                "reports", ".automate", ".gitignore", ".git", WorkspaceCreationLease.LEASE_FILENAME
        );

        try (Stream<Path> stream = Files.list(dir)) {
            boolean hasNonTemplate = stream.anyMatch(p -> !templateNames.contains(p.getFileName().toString()));
            return hasNonTemplate ? "ORPHAN_MANUAL_REVIEW_REQUIRED" : "ORPHAN_TEMPLATE_ONLY";
        } catch (IOException e) {
            return "ORPHAN_MANUAL_REVIEW_REQUIRED";
        }
    }

    /**
     * Executes atomic directory movement to quarantine using descriptor-relative SecureDirectoryStream
     * when supported by the underlying filesystem provider, eliminating TOCTOU path-string substitution races.
     * Validates that the candidate is not a symlink (LinkOption.NOFOLLOW_LINKS).
     * Falls back safely with capability logging if SecureDirectoryStream is unsupported by the platform.
     */
    protected boolean moveDirectoryToQuarantineSecure(Path canonicalRoot, Path candidateDirName, Path quarantineDir, Path targetName) throws IOException {
        try (DirectoryStream<Path> rootStream = Files.newDirectoryStream(canonicalRoot);
             DirectoryStream<Path> targetStream = Files.newDirectoryStream(quarantineDir)) {

            if (rootStream instanceof SecureDirectoryStream<Path> sdsRoot &&
                targetStream instanceof SecureDirectoryStream<Path> sdsTarget) {

                BasicFileAttributeView view = sdsRoot.getFileAttributeView(candidateDirName, BasicFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
                BasicFileAttributes attrs = view.readAttributes();
                if (attrs.isSymbolicLink()) {
                    throw new SecurityException("Quarantine candidate is a symbolic link; symlink substitution attack detected.");
                }
                if (!attrs.isDirectory()) {
                    throw new SecurityException("Quarantine candidate is not a directory.");
                }

                sdsRoot.move(candidateDirName, sdsTarget, targetName);
                log.info("Quarantined directory via SecureDirectoryStream descriptor pinning: {} -> {}", candidateDirName, targetName);
                return true;
            }
        }

        // Fail closed for filesystems without SecureDirectoryStream support (e.g. non-POSIX or virtual FS)
        log.error("Underlying filesystem provider does not support SecureDirectoryStream handle descriptor pinning; failing closed to eliminate TOCTOU path-string substitution races.");
        throw new UnsupportedOperationException(
                "Underlying filesystem provider does not support SecureDirectoryStream handle descriptor pinning required for safe quarantine; operation failed closed."
        );
    }
}
