package com.openautomate.persistence;

import com.openautomate.repository.DlqArchiveRecordJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.entity.DlqArchiveRecordEntity;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import com.openautomate.service.persistence.DlqEvidenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class Phase03DlqEvidenceIntegrationTest {

    @Autowired
    private DlqEvidenceService dlqEvidenceService;

    @Autowired
    private DlqArchiveRecordJpaRepository dlqRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
    }

    private DlqArchiveRecordEntity createAndStoreDlqRecord(String originalMessageId, String payloadContent) {
        DlqEvidenceService.EncryptedPayloadResult encResult = dlqEvidenceService.encryptAndStorePayload(
                originalMessageId, UUID.randomUUID(), payloadContent
        );

        DlqArchiveRecordEntity record = new DlqArchiveRecordEntity(
                originalMessageId,
                "openautomate.events",
                "execution.failed",
                "Connection timeout after 3 retries",
                encResult.storagePath(),
                encResult.payloadSha256()
        );
        record.setStatus("ARCHIVED");
        return dlqRepository.saveAndFlush(record);
    }

    @Test
    @DisplayName("Verify streaming AES-256-GCM encryption, storage, and SHA-256 integrity check on decryption")
    void testEncryptionStorageAndIntegrityVerification() {
        String originalMessageId = "msg-" + UUID.randomUUID();
        String payloadContent = "{\"event\":\"DLQ_TEST_EVENT\",\"data\":\"critical execution payload\"}";

        DlqArchiveRecordEntity archived = createAndStoreDlqRecord(originalMessageId, payloadContent);

        assertThat(archived).isNotNull();
        assertThat(archived.getPayloadSha256()).isNotBlank();
        assertThat(archived.getStatus()).isEqualTo("ARCHIVED");

        // Verify retrieval and decryption
        String decryptedContent = dlqEvidenceService.readAndDecryptPayload(archived.getId());
        assertThat(decryptedContent).isEqualTo(payloadContent);
    }

    @Test
    @DisplayName("Verify path containment check rejects path traversal attempts")
    void testPathTraversalDefense() {
        assertThatThrownBy(() -> {
            dlqEvidenceService.assertPathContainment(java.nio.file.Paths.get("../../etc/shadow"));
        }).isInstanceOf(SecurityException.class)
                .hasMessageContaining("Path traversal attempt detected");
    }

    @Test
    @DisplayName("Verify database triggers prevent DLQ deletion and original evidence modification")
    void testDlqTriggersPreventTampering() {
        String originalMessageId = "msg-tamper-" + UUID.randomUUID();
        String payloadContent = "{\"payload\":\"immutable\"}";

        DlqArchiveRecordEntity archived = createAndStoreDlqRecord(originalMessageId, payloadContent);

        // 1. Modifying original evidence fields (e.g. original_message_id) must fail via trigger
        assertThatThrownBy(() -> {
            tx.execute(status -> {
                jdbcTemplate.update(
                        "UPDATE dlq_archive_records SET original_message_id = 'altered-id' WHERE id = ?",
                        archived.getId()
                );
                return null;
            });
        }).isInstanceOf(DataIntegrityViolationException.class);

        // 2. Deleting DLQ record must fail via trigger
        assertThatThrownBy(() -> {
            tx.execute(status -> {
                jdbcTemplate.update(
                        "DELETE FROM dlq_archive_records WHERE id = ?",
                        archived.getId()
                );
                return null;
            });
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Verify operator replay queueing and discard record with audit trail")
    void testOperatorReplayAndDiscardLifecycle() {
        String msgId1 = "msg-replay-" + UUID.randomUUID();
        DlqArchiveRecordEntity record1 = createAndStoreDlqRecord(msgId1, "{\"data\":1}");

        // Operator queues replay
        UUID operatorId = UUID.randomUUID();
        tx.execute(status -> {
            jdbcTemplate.update(
                    "INSERT INTO users (id, email, full_name, password_hash, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                    operatorId, "operator-" + operatorId + "@test.local", "Operator User", "hash"
            );
            return null;
        });

        UUID newOutboxId = dlqEvidenceService.queueReplay(
                record1.getId(), operatorId, "test-op", "Retrying transient network partition", "127.0.0.1"
        );
        assertThat(newOutboxId).isNotNull();

        DlqArchiveRecordEntity replayedRecord = dlqRepository.findById(record1.getId()).orElseThrow();
        assertThat(replayedRecord.getStatus()).isEqualTo("REPLAY_QUEUED");
        assertThat(replayedRecord.getReplayedBy()).isEqualTo(operatorId);

        // Verify audit event was logged
        List<SecurityAuditEventEntity> replayAudits = auditRepository.findByUserId(operatorId);
        assertThat(replayAudits).isNotEmpty();
        assertThat(replayAudits.get(0).getEventType()).isEqualTo("DLQ_MESSAGE_REPLAY_QUEUED");

        // Operator discards a different record
        String msgId2 = "msg-discard-" + UUID.randomUUID();
        DlqArchiveRecordEntity record2 = createAndStoreDlqRecord(msgId2, "{\"data\":2}");

        dlqEvidenceService.discardRecord(record2.getId(), operatorId, "test-op", "Poison pill, cannot be processed", "127.0.0.1");
        DlqArchiveRecordEntity discardedRecord = dlqRepository.findById(record2.getId()).orElseThrow();
        assertThat(discardedRecord.getStatus()).isEqualTo("DISCARDED");
        assertThat(discardedRecord.getDiscardedBy()).isEqualTo(operatorId);
    }
}

