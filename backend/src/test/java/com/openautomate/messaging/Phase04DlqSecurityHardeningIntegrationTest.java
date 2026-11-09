package com.openautomate.messaging;

import com.openautomate.repository.DlqArchiveRecordJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.service.persistence.DlqEvidenceService;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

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
}

