package com.openautomate.service.persistence;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.repository.DlqArchiveRecordJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.entity.DlqArchiveRecordEntity;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Service managing Dead-Letter Queue (DLQ) encrypted payload storage,
 * SHA-256 cryptographic digests, path containment defense,
 * and 4-state operational lifecycle transitions (ARCHIVED, REPLAY_QUEUED, REPLAYED, DISCARDED).
 */
@Service
public class DlqEvidenceService {

    private static final Logger log = LoggerFactory.getLogger(DlqEvidenceService.class);
    private static final int GCM_IV_LENGTH_BYTES = 12;
    private static final int GCM_TAG_LENGTH_BITS = 128;
    private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]+$");

    private final Path dlqStorageRoot;
    private final Path realDlqStorageRoot;
    private final SecretKey secretKey;
    private final SecureRandom secureRandom = new SecureRandom();
    private final DlqArchiveRecordJpaRepository dlqRepository;
    private final SecurityAuditEventJpaRepository auditRepository;
    private final OutboxInboxPersistenceService outboxService;

    public record EncryptedPayloadResult(String storagePath, String payloadSha256) {}

    @Autowired
    public DlqEvidenceService(OpenAutomateProperties properties,
                              DlqArchiveRecordJpaRepository dlqRepository,
                              SecurityAuditEventJpaRepository auditRepository,
                              OutboxInboxPersistenceService outboxService) {
        this.dlqRepository = dlqRepository;
        this.auditRepository = auditRepository;
        this.outboxService = outboxService;

        Path artifactsRoot;
        if (properties != null && properties.getStorage() != null && properties.getStorage().getArtifactsDirPath() != null) {
            artifactsRoot = properties.getStorage().getArtifactsDirPath();
        } else {
            artifactsRoot = Paths.get(System.getProperty("user.home"), ".openautomate", "artifacts");
        }
        this.dlqStorageRoot = artifactsRoot.resolve("dlq").toAbsolutePath().normalize();
        ensureDirectoryExists(this.dlqStorageRoot);
        try {
            this.realDlqStorageRoot = this.dlqStorageRoot.toRealPath();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to resolve real path for DLQ storage root: " + this.dlqStorageRoot, e);
        }

        // AES-256 key initialization
        byte[] keyBytes = new byte[32];
        byte[] seed = "OpenAutomate-ClusterStorageRootKey-Phase03".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(seed, 0, keyBytes, 0, Math.min(seed.length, 32));
        this.secretKey = new SecretKeySpec(keyBytes, "AES");
    }

    public DlqEvidenceService(Path storageRoot,
                              DlqArchiveRecordJpaRepository dlqRepository,
                              SecurityAuditEventJpaRepository auditRepository,
                              OutboxInboxPersistenceService outboxService) {
        this.dlqRepository = dlqRepository;
        this.auditRepository = auditRepository;
        this.outboxService = outboxService;
        this.dlqStorageRoot = storageRoot.resolve("dlq").toAbsolutePath().normalize();
        ensureDirectoryExists(this.dlqStorageRoot);
        try {
            this.realDlqStorageRoot = this.dlqStorageRoot.toRealPath();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to resolve real path for DLQ storage root: " + this.dlqStorageRoot, e);
        }

        byte[] keyBytes = new byte[32];
        byte[] seed = "OpenAutomate-ClusterStorageRootKey-Phase03".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(seed, 0, keyBytes, 0, Math.min(seed.length, 32));
        this.secretKey = new SecretKeySpec(keyBytes, "AES");
    }

    /**
     * Stream-encrypts the raw JSON payload with AES-256-GCM, computes its SHA-256 digest,
     * writes to a temporary file, and atomically renames to &lt;messageId&gt;.&lt;claimToken&gt;.enc.
     */
    public EncryptedPayloadResult encryptAndStorePayload(String messageId, UUID claimToken, String rawJsonPayload) {
        Objects.requireNonNull(messageId, "messageId must not be null");
        Objects.requireNonNull(claimToken, "claimToken must not be null");
        Objects.requireNonNull(rawJsonPayload, "rawJsonPayload must not be null");

        String tmpFileName = messageId + "." + claimToken + ".tmp";
        String encFileName = messageId + "." + claimToken + ".enc";

        validateFilename(tmpFileName);
        validateFilename(encFileName);

        Path tmpPath = dlqStorageRoot.resolve(tmpFileName).normalize();
        Path encPath = dlqStorageRoot.resolve(encFileName).normalize();

        assertPathContainment(tmpPath);
        assertPathContainment(encPath);

        byte[] plaintext = rawJsonPayload.getBytes(StandardCharsets.UTF_8);
        String sha256Hex = computeSha256(plaintext);

        byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
        secureRandom.nextBytes(iv);

        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, spec);
            byte[] ciphertextWithTag = cipher.doFinal(plaintext);

            // Output format: IV (12 bytes) + Ciphertext + Tag
            byte[] output = new byte[iv.length + ciphertextWithTag.length];
            System.arraycopy(iv, 0, output, 0, iv.length);
            System.arraycopy(ciphertextWithTag, 0, output, iv.length, ciphertextWithTag.length);

            Files.write(tmpPath, output);
            Files.move(tmpPath, encPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);

            log.info("Persisted encrypted DLQ payload to {}", encPath);
            return new EncryptedPayloadResult(encPath.toString(), sha256Hex);
        } catch (Exception e) {
            try {
                Files.deleteIfExists(tmpPath);
            } catch (IOException ignored) {}
            throw new RuntimeException("Failed to stream encrypt and persist DLQ payload: " + e.getMessage(), e);
        }
    }

    /**
     * Reads and decrypts an archived DLQ payload, validating its SHA-256 digest.
     */
    public String readAndDecryptPayload(UUID dlqRecordId) {
        DlqArchiveRecordEntity record = dlqRepository.findById(dlqRecordId)
                .orElseThrow(() -> new IllegalArgumentException("DLQ archive record not found: " + dlqRecordId));

        Path storagePath = Paths.get(record.getEncryptedPayloadStoragePath()).toAbsolutePath().normalize();
        assertPathContainment(storagePath);

        if (!Files.exists(storagePath)) {
            throw new IllegalStateException("Encrypted DLQ payload file not found on disk: " + storagePath);
        }

        try {
            byte[] fileBytes = Files.readAllBytes(storagePath);
            if (fileBytes.length <= GCM_IV_LENGTH_BYTES) {
                throw new IllegalStateException("Corrupt encrypted DLQ payload: file too short");
            }

            byte[] iv = new byte[GCM_IV_LENGTH_BYTES];
            byte[] ciphertextWithTag = new byte[fileBytes.length - GCM_IV_LENGTH_BYTES];
            System.arraycopy(fileBytes, 0, iv, 0, GCM_IV_LENGTH_BYTES);
            System.arraycopy(fileBytes, GCM_IV_LENGTH_BYTES, ciphertextWithTag, 0, ciphertextWithTag.length);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            GCMParameterSpec spec = new GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec);
            byte[] decrypted = cipher.doFinal(ciphertextWithTag);

            String computedSha256 = computeSha256(decrypted);
            if (!computedSha256.equalsIgnoreCase(record.getPayloadSha256())) {
                throw new SecurityException("Cryptographic SHA-256 digest mismatch on DLQ record " + dlqRecordId +
                        ": expected=" + record.getPayloadSha256() + ", computed=" + computedSha256);
            }

            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (SecurityException se) {
            throw se;
        } catch (Exception e) {
            throw new RuntimeException("Failed to read and decrypt DLQ payload: " + e.getMessage(), e);
        }
    }

    /**
     * Operator-initiated DLQ replay workflow:
     * Transitions DLQ record from ARCHIVED to REPLAY_QUEUED, stages a new outbox event,
     * and appends DLQ_MESSAGE_REPLAY_QUEUED audit event.
     */
    @Transactional
    public UUID queueReplay(UUID dlqRecordId, UUID operatorUserId, String operatorUsername,
                            String replayReason, String clientIp) {
        if (replayReason == null || replayReason.trim().isBlank()) {
            throw new IllegalArgumentException("Replay justification reason is mandatory");
        }

        DlqArchiveRecordEntity record = dlqRepository.findByIdForUpdate(dlqRecordId)
                .orElseThrow(() -> new IllegalArgumentException("DLQ archive record not found: " + dlqRecordId));

        if (!"ARCHIVED".equals(record.getStatus())) {
            throw new IllegalStateException("Cannot replay DLQ record with status " + record.getStatus() +
                    " (only ARCHIVED records can be replayed)");
        }

        String decryptedPayload = readAndDecryptPayload(dlqRecordId);

        // Stage new event into transactional_outbox
        UUID newOutboxId = outboxService.stageEvent(
                "DLQ_REPLAY",
                record.getOriginalMessageId(),
                "EXECUTION_DISPATCH",
                record.getExchangeName(),
                record.getRoutingKey(),
                decryptedPayload,
                Instant.now(),
                dlqRecordId
        );

        // Update DLQ record to REPLAY_QUEUED
        record.setStatus("REPLAY_QUEUED");
        record.setReplayedAt(Instant.now());
        record.setReplayedBy(operatorUserId);
        record.setReplayReason(replayReason.trim());
        record.setReplayedAsMessageId(newOutboxId);
        dlqRepository.saveAndFlush(record);

        // Append audit log
        SecurityAuditEventEntity audit = new SecurityAuditEventEntity();
        audit.setEventType("DLQ_MESSAGE_REPLAY_QUEUED");
        audit.setUserId(operatorUserId);
        audit.setUserEmail(operatorUsername != null ? operatorUsername : "system:operator");
        audit.setTargetResource("dlq_archive_records");
        audit.setProjectId(dlqRecordId.toString());
        audit.setIpAddress(clientIp);
        audit.setDescription("Operator initiated DLQ message replay");
        audit.setDetails(String.format("{\"original_message_id\":\"%s\",\"new_outbox_id\":\"%s\",\"replay_reason\":\"%s\"}",
                record.getOriginalMessageId(), newOutboxId, replayReason.trim()));
        auditRepository.save(audit);

        log.info("Queued DLQ message replay for record {} as new outbox {}", dlqRecordId, newOutboxId);
        return newOutboxId;
    }

    /**
     * Operator-initiated discard workflow:
     * Transitions DLQ record from ARCHIVED to DISCARDED, recording justification and audit event.
     */
    @Transactional
    public void discardRecord(UUID dlqRecordId, UUID operatorUserId, String operatorUsername,
                              String discardReason, String clientIp) {
        if (discardReason == null || discardReason.trim().isBlank()) {
            throw new IllegalArgumentException("Discard justification reason is mandatory");
        }

        DlqArchiveRecordEntity record = dlqRepository.findByIdForUpdate(dlqRecordId)
                .orElseThrow(() -> new IllegalArgumentException("DLQ archive record not found: " + dlqRecordId));

        if (!"ARCHIVED".equals(record.getStatus())) {
            throw new IllegalStateException("Cannot discard DLQ record with status " + record.getStatus() +
                    " (only ARCHIVED records can be discarded)");
        }

        record.setStatus("DISCARDED");
        record.setDiscardedAt(Instant.now());
        record.setDiscardedBy(operatorUserId);
        record.setDiscardReason(discardReason.trim());
        dlqRepository.saveAndFlush(record);

        SecurityAuditEventEntity audit = new SecurityAuditEventEntity();
        audit.setEventType("DLQ_MESSAGE_DISCARDED");
        audit.setUserId(operatorUserId);
        audit.setUserEmail(operatorUsername != null ? operatorUsername : "system:operator");
        audit.setTargetResource("dlq_archive_records");
        audit.setProjectId(dlqRecordId.toString());
        audit.setIpAddress(clientIp);
        audit.setDescription("Operator discarded DLQ message");
        audit.setDetails(String.format("{\"original_message_id\":\"%s\",\"discard_reason\":\"%s\"}",
                record.getOriginalMessageId(), discardReason.trim()));
        auditRepository.save(audit);

        log.info("Discarded DLQ message record {}", dlqRecordId);
    }

    public Optional<DlqArchiveRecordEntity> findById(UUID id) {
        return dlqRepository.findById(id);
    }

    public Optional<DlqArchiveRecordEntity> findByOriginalMessageId(String originalMessageId) {
        return dlqRepository.findByOriginalMessageId(originalMessageId);
    }

    public Path getDlqStorageRoot() {
        return dlqStorageRoot;
    }

    public Path getRealDlqStorageRoot() {
        return realDlqStorageRoot;
    }

    /**
     * Hardened path containment asserting lexical containment and real-path resolution,
     * protecting against symlink dereferencing, path substitution, and directory escapes.
     * Distinguishes between existing files and not-yet-created destinations.
     */
    public void assertPathContainment(Path path) {
        if (path == null) {
            throw new IllegalArgumentException("Path must not be null");
        }

        Path normalized = path.toAbsolutePath().normalize();

        // 1. Lexical prefix containment check
        if (!normalized.startsWith(dlqStorageRoot) && !normalized.startsWith(realDlqStorageRoot)) {
            throw new SecurityException("Path traversal attempt detected: " + path + " is outside " + dlqStorageRoot);
        }

        // 2. Reject symbolic link targets immediately (regardless of whether they exist)
        if (Files.isSymbolicLink(path) || Files.isSymbolicLink(normalized)) {
            throw new SecurityException("Symbolic links are strictly prohibited in DLQ storage: " + path);
        }

        // 3. Case A: Target path exists on disk
        if (Files.exists(normalized, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            try {
                Path realPath = normalized.toRealPath();
                if (!realPath.startsWith(realDlqStorageRoot)) {
                    throw new SecurityException("Path substitution / symlink escape detected: " + path +
                            " resolves to " + realPath + " outside " + realDlqStorageRoot);
                }
            } catch (IOException e) {
                throw new SecurityException("Failed to resolve real path for existing file: " + path, e);
            }
        } else {
            // 4. Case B: Target path does not exist yet (destination file)
            Path parent = normalized.getParent();
            if (parent == null || !Files.exists(parent)) {
                throw new SecurityException("Parent directory does not exist for destination file: " + path);
            }
            if (Files.isSymbolicLink(parent)) {
                throw new SecurityException("Symbolic links in directory structure are prohibited: " + parent);
            }
            try {
                Path realParent = parent.toRealPath();
                if (!realParent.startsWith(realDlqStorageRoot)) {
                    throw new SecurityException("Parent directory resolves outside storage root: " + realParent +
                            " outside " + realDlqStorageRoot);
                }
            } catch (IOException e) {
                throw new SecurityException("Failed to resolve real path for parent directory: " + parent, e);
            }
        }
    }

    private void validateFilename(String filename) {
        if (!SAFE_FILENAME_PATTERN.matcher(filename).matches() || filename.contains("..")) {
            throw new IllegalArgumentException("Unsafe filename: " + filename);
        }
    }

    private void ensureDirectoryExists(Path dir) {
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to create DLQ directory: " + dir, e);
        }
    }

    private String computeSha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }
}

