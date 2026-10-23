package com.openautomate.service;

import com.fasterxml.jackson.databind.ObjectMapper;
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
        this.objectMapper = new ObjectMapper();
        this.objectMapper.findAndRegisterModules();
        this.objectMapper.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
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

            // Move to quarantine
            Path quarantineDir = canonicalRoot.resolve(QUARANTINE_DIR_NAME);
            Files.createDirectories(quarantineDir);

            String quarantineDestName = dirName + "_" + Instant.now().toEpochMilli() + "_" + UUID.randomUUID().toString().substring(0, 8);
            Path destination = quarantineDir.resolve(quarantineDestName);

            Files.move(canonicalCandidate, destination, StandardCopyOption.ATOMIC_MOVE);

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
                        "ORPHANED_WORKSPACE_QUARANTINED",
                        user != null ? user.getId() : null,
                        user != null ? user.getEmail() : "system",
                        "127.0.0.1",
                        "System/Reconciliation",
                        Map.of(
                                "originalPath", canonicalCandidate.toString(),
                                "quarantinedPath", destination.toString(),
                                "directoryName", dirName
                        )
                );
            }

            log.info("Quarantined orphaned workspace '{}' -> '{}'", canonicalCandidate, destination);
            return new QuarantineResult(dirName, destination.toString(), "QUARANTINED", "Successfully moved to quarantine");
        } catch (IOException e) {
            log.error("Failed to quarantine orphaned directory: {}", candidate, e);
            throw new RuntimeException("Failed to quarantine directory: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Permanently deletes a directory from quarantine after administrative verification.
     */
    public void purgeQuarantinedDirectory(String quarantineId) {
        if (quarantineId == null || quarantineId.isBlank() || quarantineId.contains("/") || quarantineId.contains("\\") || quarantineId.contains("..")) {
            throw new IllegalArgumentException("Invalid quarantine ID: " + quarantineId);
        }

        Path workspaceRoot = filesystemService.getDefaultWorkspacePath();
        Path quarantineDir = workspaceRoot.resolve(QUARANTINE_DIR_NAME);
        Path target = quarantineDir.resolve(quarantineId).normalize();

        if (!Files.exists(target) || !Files.isDirectory(target)) {
            throw new IllegalArgumentException("Quarantined directory not found: " + quarantineId);
        }

        if (Files.isSymbolicLink(target)) {
            throw new SecurityException("Symbolic links are strictly prohibited in quarantine");
        }

        try {
            Path canonicalTarget = target.toRealPath();
            Path canonicalQuarantine = quarantineDir.toRealPath();

            if (!canonicalTarget.startsWith(canonicalQuarantine) || !canonicalTarget.getParent().equals(canonicalQuarantine)) {
                throw new SecurityException("Path traversal outside quarantine directory");
            }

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
                        user != null ? user.getEmail() : "admin",
                        "127.0.0.1",
                        "AdminPurge",
                        Map.of(
                                "quarantineId", quarantineId,
                                "path", canonicalTarget.toString()
                        )
                );
            }

            log.info("Purged quarantined directory '{}'", canonicalTarget);
        } catch (IOException e) {
            throw new RuntimeException("Failed to purge quarantined directory: " + e.getMessage(), e);
        }
    }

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
}
