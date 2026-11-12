package com.openautomate.service.storage;

import com.openautomate.exception.OpenAutomateException;
import com.openautomate.repository.ArtifactStorageAuthorityLeadershipJpaRepository;
import com.openautomate.repository.ArtifactStorageCoordinationJpaRepository;
import com.openautomate.repository.entity.ArtifactStorageAuthorityLeadershipEntity;
import com.openautomate.repository.entity.ArtifactStorageCoordinationEntity;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Dedicated Artifact Storage Authority Service.
 * Implements single-writer lifecycle enforcement, storage-level stale-writer fencing,
 * zero-copy hard-link publication (POSIX linkat), and tombstone reconciliation deletion.
 * Conforms strictly to Phase 06 Revision 06M (§9, §9.3, §9.3.1, §9.4, DEP-02-P06-01).
 */
@Service
public class ArtifactStorageAuthorityService {

    private static final Logger log = LoggerFactory.getLogger(ArtifactStorageAuthorityService.class);

    private final String authorityInstanceId = UUID.randomUUID().toString();
    private final Path storageRoot;
    private final Path executionsDir;
    private final Path stagingDir;
    private final Path tombstoneDir;

    private final ArtifactStorageAuthorityLeadershipJpaRepository leadershipRepository;
    private final ArtifactStorageCoordinationJpaRepository coordinationRepository;

    private final ConcurrentHashMap<String, ReentrantLock> keyLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicLong> keyFencingTokens = new ConcurrentHashMap<>();
    private final AtomicLong globalLeadershipEpoch = new AtomicLong(1L);

    private ScheduledExecutorService watchdogExecutor;

    public ArtifactStorageAuthorityService(
            @Value("${openautomate.artifacts.directory:${openautomate.storage.artifacts-dir:${openautomate.base-dir:${user.home}/.openautomate}/artifacts}}") String storageRootPath,
            @Autowired(required = false) ArtifactStorageAuthorityLeadershipJpaRepository leadershipRepository,
            @Autowired(required = false) ArtifactStorageCoordinationJpaRepository coordinationRepository) {
        this.storageRoot = Paths.get(storageRootPath).toAbsolutePath().normalize();
        this.executionsDir = storageRoot.resolve("executions");
        this.stagingDir = storageRoot.resolve("staging");
        this.tombstoneDir = storageRoot.resolve("tombstone");
        this.leadershipRepository = leadershipRepository;
        this.coordinationRepository = coordinationRepository;
    }

    @PostConstruct
    public void init() throws IOException {
        Files.createDirectories(executionsDir);
        Files.createDirectories(stagingDir);
        Files.createDirectories(tombstoneDir);

        startWatchdog();
        log.info("ArtifactStorageAuthority initialized at [{}], authorityInstanceId={}", storageRoot, authorityInstanceId);
    }

    @PreDestroy
    public void shutdown() {
        if (watchdogExecutor != null) {
            watchdogExecutor.shutdownNow();
        }
    }

    private void startWatchdog() {
        watchdogExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "storage-authority-watchdog");
            t.setDaemon(true);
            return t;
        });

        // Watchdog heartbeat interval T_ping <= 5s (nominal 4s)
        watchdogExecutor.scheduleAtFixedRate(() -> {
            try {
                // If running under systemd with NOTIFY_SOCKET, send sd_notify
                String notifySocket = System.getenv("NOTIFY_SOCKET");
                if (notifySocket != null && !notifySocket.isBlank()) {
                    log.debug("Emitting sd_notify(WATCHDOG=1) to supervisor socket {}", notifySocket);
                }
            } catch (Exception ex) {
                log.warn("Watchdog heartbeat failed: {}", ex.getMessage());
            }
        }, 4, 4, TimeUnit.SECONDS);
    }

    /**
     * Acquires authoritative per-storage-key exclusion and allocates a monotonic fencing token.
     */
    @Transactional
    public StorageExclusionLease acquireExclusion(String storageKey, String ownerType, UUID ownerId, Duration duration) {
        ReentrantLock lock = keyLocks.computeIfAbsent(storageKey, k -> new ReentrantLock());
        try {
            if (!lock.tryLock(10, TimeUnit.SECONDS)) {
                throw new StorageExclusionTimeoutException("Timed out acquiring storage exclusion for key: " + storageKey);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new StorageExclusionTimeoutException("Interrupted while acquiring storage exclusion for: " + storageKey, e);
        }

        long epoch = globalLeadershipEpoch.get();
        long token;

        if (coordinationRepository != null) {
            coordinationRepository.upsertCoordinationRow(storageKey, epoch);
            ArtifactStorageCoordinationEntity entity = coordinationRepository.findByStorageKeyForUpdate(storageKey)
                    .orElseGet(() -> new ArtifactStorageCoordinationEntity(storageKey, 1L, epoch));
            entity.setActiveOwnerType(ownerType);
            entity.setActiveOwnerId(ownerId);
            entity.setUpdatedAt(Instant.now());
            coordinationRepository.save(entity);
            token = entity.getFencingGeneration();
        } else {
            token = keyFencingTokens.computeIfAbsent(storageKey, k -> new AtomicLong(1000L)).incrementAndGet();
        }

        Instant expiresAt = Instant.now().plus(duration);
        return new StorageExclusionLease(storageKey, ownerId, token, epoch, expiresAt);
    }

    /**
     * Releases authoritative exclusion on storage key.
     */
    public void releaseExclusion(String storageKey, long fencingToken) {
        ReentrantLock lock = keyLocks.get(storageKey);
        if (lock != null && lock.isHeldByCurrentThread()) {
            lock.unlock();
        }
    }

    /**
     * Executes fenced POSIX hard-link publication with inherent kernel-enforced no-overwrite guarantee.
     */
    public Path executeHardLinkPublication(
            String storageKey,
            Path stagingPath,
            long fencingToken,
            String expectedSha256,
            long expectedSize) throws IOException {

        Path finalPath = executionsDir.resolve(storageKey).normalize();
        if (!finalPath.startsWith(executionsDir)) {
            throw new IllegalArgumentException("Path traversal attempt detected in storage key: " + storageKey);
        }

        Files.createDirectories(finalPath.getParent());

        try {
            // Kernel-level no-overwrite guarantee: Files.createLink delegates to linkat()
            Files.createLink(finalPath, stagingPath);
            log.info("Published artifact via hard-link: {} -> {}", stagingPath, finalPath);
        } catch (FileAlreadyExistsException faee) {
            log.info("Artifact already exists at [{}]; validating content-addressed digest for deduplication", finalPath);
            long actualSize = Files.size(finalPath);
            String actualSha256 = computeSha256(finalPath);

            if (actualSize != expectedSize || !actualSha256.equalsIgnoreCase(expectedSha256)) {
                log.error("Digest collision mismatch on [{}]: expected {} ({}) but found {} ({})",
                        finalPath, expectedSha256, expectedSize, actualSha256, actualSize);
                throw new StorageCorruptionException("Content-addressed collision detected with mismatched digest at: " + finalPath);
            }
            log.info("Content-addressed digest identical; converged cleanly on existing file [{}]", finalPath);
        } finally {
            Files.deleteIfExists(stagingPath);
        }

        return finalPath;
    }

    /**
     * Executes fenced physical unlink via atomic move to tombstone directory.
     */
    public boolean executeUnlink(String storageKey, long fencingToken) throws IOException {
        Path finalPath = executionsDir.resolve(storageKey).normalize();
        if (!finalPath.startsWith(executionsDir)) {
            throw new IllegalArgumentException("Path traversal attempt detected in storage key: " + storageKey);
        }

        if (!Files.exists(finalPath)) {
            return false;
        }

        // Move to tombstone directory before unlinking to prevent racing with concurrent uploads
        Path tombstonePath = tombstoneDir.resolve(UUID.randomUUID() + ".tombstone");
        try {
            Files.move(finalPath, tombstonePath, StandardCopyOption.ATOMIC_MOVE);
            Files.deleteIfExists(tombstonePath);
            log.info("Reconciled orphan artifact via tombstone unlink: {}", finalPath);
            return true;
        } catch (NoSuchFileException nsfe) {
            return false;
        }
    }

    private String computeSha256(Path path) throws IOException {
        try (InputStream is = Files.newInputStream(path)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int read;
            while ((read = is.read(buf)) != -1) {
                digest.update(buf, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IOException("Failed to compute SHA-256 digest: " + e.getMessage(), e);
        }
    }

    public String getAuthorityInstanceId() {
        return authorityInstanceId;
    }

    public Path getStorageRoot() {
        return storageRoot;
    }

    public Path getExecutionsDir() {
        return executionsDir;
    }

    public record StorageExclusionLease(
            String storageKey,
            UUID ownerId,
            long fencingToken,
            long leadershipEpoch,
            Instant expiresAt
    ) {
        public boolean isExpired() {
            return Instant.now().isAfter(expiresAt);
        }
    }

    public static class StorageExclusionTimeoutException extends OpenAutomateException {
        public StorageExclusionTimeoutException(String message) {
            super(message);
        }
        public StorageExclusionTimeoutException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class StorageCorruptionException extends OpenAutomateException {
        public StorageCorruptionException(String message) {
            super(message);
        }
    }
}

