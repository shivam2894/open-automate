package com.openautomate.messaging;

import com.openautomate.repository.DlqArchiveRecordJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.entity.DlqArchiveRecordEntity;
import com.openautomate.service.persistence.DlqEvidenceService;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Security Integration Test for FINDING-P03-LOW-01 Resolution.
 * Verifies that DlqEvidenceService.assertPathContainment() prevents symlink dereferencing,
 * symlinked directory traversal, and path substitution attacks for both existing and not-yet-created files.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.redis.enabled=false",
        "openautomate.security.dlq.encryption-key=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
public class Phase04DlqSecurityHardeningIntegrationTest {

    @Autowired
    private DlqArchiveRecordJpaRepository dlqRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private OutboxInboxPersistenceService outboxService;

    @TempDir
    Path tempStorageRoot;

    private DlqEvidenceService securityService;
    private Path dlqRoot;

    @BeforeEach
    void setUp() throws IOException {
        securityService = new DlqEvidenceService(tempStorageRoot, dlqRepository, auditRepository, outboxService);
        dlqRoot = securityService.getDlqStorageRoot();
    }

    @Test
    @DisplayName("Verify legitimate existing file within DLQ directory passes containment")
    void testLegitimateExistingFileContainment() throws IOException {
        Path validFile = dlqRoot.resolve("valid-message.enc");
        Files.writeString(validFile, "encrypted-payload-bytes");

        assertThatCode(() -> securityService.assertPathContainment(validFile))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Verify legitimate not-yet-created destination file passes containment")
    void testLegitimateNonExistentDestinationContainment() {
        Path nonExistentDestination = dlqRoot.resolve("msg-future." + UUID.randomUUID() + ".enc");
        assertThat(Files.exists(nonExistentDestination)).isFalse();

        assertThatCode(() -> securityService.assertPathContainment(nonExistentDestination))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("Verify symbolic link file target inside DLQ is rejected with SecurityException")
    void testSymlinkFileTargetRejected() throws IOException {
        Path externalTarget = Files.createTempFile("external-target-", ".txt");
        Path symlinkInDlq = dlqRoot.resolve("symlink-escape.enc");

        try {
            Files.createSymbolicLink(symlinkInDlq, externalTarget);
        } catch (UnsupportedOperationException | SecurityException e) {
            // Some file systems or environments restrict symlink creation; skip if unsupported
            return;
        }

        assertThatThrownBy(() -> securityService.assertPathContainment(symlinkInDlq))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Symbolic links are strictly prohibited");

        Files.deleteIfExists(externalTarget);
        Files.deleteIfExists(symlinkInDlq);
    }

    @Test
    @DisplayName("Verify non-existent destination in a symlinked parent directory is rejected")
    void testSymlinkedParentDirectoryRejected() throws IOException {
        Path externalDir = Files.createTempDirectory("external-storage-");
        Path symlinkSubdir = dlqRoot.resolve("symlinked-subdir");

        try {
            Files.createSymbolicLink(symlinkSubdir, externalDir);
        } catch (UnsupportedOperationException | SecurityException e) {
            return;
        }

        Path escapedDestination = symlinkSubdir.resolve("payload.enc");

        assertThatThrownBy(() -> securityService.assertPathContainment(escapedDestination))
                .isInstanceOf(SecurityException.class);

        Files.deleteIfExists(symlinkSubdir);
        Files.deleteIfExists(externalDir);
    }

    @Test
    @DisplayName("Verify lexical path traversal outside root is rejected immediately")
    void testLexicalTraversalOutsideRootRejected() {
        Path traversedPath = dlqRoot.resolve("../../../etc/passwd");

        assertThatThrownBy(() -> securityService.assertPathContainment(traversedPath))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Path traversal attempt detected");
    }

    @Test
    @DisplayName("Verify normal payload encryption and storage succeeds under hardened containment")
    void testNormalPayloadEncryptionUnderHardenedContainment() {
        String messageId = "msg-sec-" + UUID.randomUUID();
        UUID claimToken = UUID.randomUUID();
        String jsonPayload = "{\"security\":\"verified\",\"timestamp\":\"2026-11-09T00:00:00Z\"}";

        DlqEvidenceService.EncryptedPayloadResult result = securityService.encryptAndStorePayload(
                messageId, claimToken, jsonPayload
        );

        assertThat(result.storagePath()).isNotBlank();
        assertThat(result.payloadSha256()).isNotBlank();
        assertThat(Path.of(result.storagePath())).exists();
    }

    @Test
    @DisplayName("F-08-03: Production profile fails closed if DLQ encryption key is missing")
    void testProductionFailClosedWhenKeyMissing() {
        assertThatThrownBy(() -> new DlqEvidenceService(null, dlqRepository, auditRepository, outboxService, null, null, "production"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Mandatory DLQ encryption key")
                .hasMessageContaining("is missing in production profile");
    }

    @Test
    @DisplayName("F-08-03: Invalid DLQ key length (< 32 bytes) is strictly rejected")
    void testInvalidKeyLengthRejected() {
        assertThatThrownBy(() -> new DlqEvidenceService(tempStorageRoot, dlqRepository, auditRepository, outboxService, "too-short-key", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Unable to decode DLQ encryption key");
    }

    @Test
    @DisplayName("F-08-03: Legacy record decryption succeeds with externally supplied legacy key")
    void testLegacyRecordDecryptionWithExternallySuppliedLegacyKey() throws IOException {
        String legacyKeyHex = "1111222233334444555566667777888811112222333344445555666677778888";
        String currentKeyHex = "aaaabbbbccccddddeeeeffff00001111aaaabbbbccccddddeeeeffff00001111";

        // 1. Service with legacyKey as primary encrypts a record
        DlqEvidenceService legacyEncryptor = new DlqEvidenceService(tempStorageRoot, dlqRepository, auditRepository, outboxService, legacyKeyHex, null);
        String msgId = "legacy-msg-" + UUID.randomUUID();
        UUID claimToken = UUID.randomUUID();
        String jsonPayload = "{\"legacy\":\"true\",\"evidence\":\"preserved\"}";

        DlqEvidenceService.EncryptedPayloadResult result = legacyEncryptor.encryptAndStorePayload(msgId, claimToken, jsonPayload);

        DlqArchiveRecordEntity entity = new DlqArchiveRecordEntity(
                msgId,
                "openautomate.worker.dispatch",
                "execution.dispatch.test",
                "Pre-rotation failure",
                result.storagePath(),
                result.payloadSha256()
        );
        entity.setStatus("ARCHIVED");
        final DlqArchiveRecordEntity savedEntity = dlqRepository.save(entity);

        // 2. Service with new primary key AND externally supplied legacy key decrypts successfully
        DlqEvidenceService rotatedService = new DlqEvidenceService(tempStorageRoot, dlqRepository, auditRepository, outboxService, currentKeyHex, legacyKeyHex);
        String decrypted = rotatedService.readAndDecryptPayload(savedEntity.getId());
        assertThat(decrypted).isEqualTo(jsonPayload);
    }

    @Test
    @DisplayName("F-08-03: Missing legacy key causes decryption failure when primary key rejects ciphertext")
    void testMissingLegacyKeyThrowsSecurityException() throws IOException {
        String legacyKeyHex = "1111222233334444555566667777888811112222333344445555666677778888";
        String currentKeyHex = "aaaabbbbccccddddeeeeffff00001111aaaabbbbccccddddeeeeffff00001111";

        DlqEvidenceService legacyEncryptor = new DlqEvidenceService(tempStorageRoot, dlqRepository, auditRepository, outboxService, legacyKeyHex, null);
        String msgId = "legacy-fail-" + UUID.randomUUID();
        UUID claimToken = UUID.randomUUID();
        String jsonPayload = "{\"legacy\":\"true\"}";

        DlqEvidenceService.EncryptedPayloadResult result = legacyEncryptor.encryptAndStorePayload(msgId, claimToken, jsonPayload);

        DlqArchiveRecordEntity entity = new DlqArchiveRecordEntity(
                msgId,
                "openautomate.worker.dispatch",
                "execution.dispatch.test",
                "Pre-rotation failure",
                result.storagePath(),
                result.payloadSha256()
        );
        entity.setStatus("ARCHIVED");
        final DlqArchiveRecordEntity savedEntity = dlqRepository.save(entity);

        // Service with current key but NO legacy key configured
        DlqEvidenceService unconfiguredLegacyService = new DlqEvidenceService(tempStorageRoot, dlqRepository, auditRepository, outboxService, currentKeyHex, null);
        assertThatThrownBy(() -> unconfiguredLegacyService.readAndDecryptPayload(savedEntity.getId()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("no legacy key is configured");
    }

    @Test
    @DisplayName("F-08-03: Ciphertext tampering or invalid GCM tag is detected and rejected")
    void testTamperedCiphertextThrowsSecurityException() throws IOException {
        String currentKeyHex = "aaaabbbbccccddddeeeeffff00001111aaaabbbbccccddddeeeeffff00001111";
        DlqEvidenceService service = new DlqEvidenceService(tempStorageRoot, dlqRepository, auditRepository, outboxService, currentKeyHex, null);

        String msgId = "tamper-msg-" + UUID.randomUUID();
        UUID claimToken = UUID.randomUUID();
        String jsonPayload = "{\"authentic\":\"payload\"}";

        DlqEvidenceService.EncryptedPayloadResult result = service.encryptAndStorePayload(msgId, claimToken, jsonPayload);

        DlqArchiveRecordEntity entity = new DlqArchiveRecordEntity(
                msgId,
                "openautomate.worker.dispatch",
                "execution.dispatch.test",
                "Tamper test",
                result.storagePath(),
                result.payloadSha256()
        );
        entity.setStatus("ARCHIVED");
        final DlqArchiveRecordEntity savedEntity = dlqRepository.save(entity);

        // Tamper with the last byte of the encrypted file (corrupting the GCM authentication tag)
        Path filePath = Path.of(result.storagePath());
        byte[] fileBytes = Files.readAllBytes(filePath);
        fileBytes[fileBytes.length - 1] ^= 0x55;
        Files.write(filePath, fileBytes);

        assertThatThrownBy(() -> service.readAndDecryptPayload(savedEntity.getId()))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("DLQ payload decryption failed");
    }
}

