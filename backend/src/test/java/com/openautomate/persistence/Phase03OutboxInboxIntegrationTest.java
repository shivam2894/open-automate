package com.openautomate.persistence;

import com.openautomate.repository.InboxConsumedEventJpaRepository;
import com.openautomate.repository.TransactionalOutboxJpaRepository;
import com.openautomate.repository.entity.InboxConsumedEventEntity;
import com.openautomate.repository.entity.TransactionalOutboxEntity;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import com.openautomate.service.persistence.RelayAckResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class Phase03OutboxInboxIntegrationTest {

    @Autowired
    private OutboxInboxPersistenceService outboxInboxService;

    @Autowired
    private TransactionalOutboxJpaRepository outboxRepository;

    @Autowired
    private InboxConsumedEventJpaRepository inboxRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
    }

    @Test
    @DisplayName("Verify staging outbox messages and claiming via FOR UPDATE SKIP LOCKED")
    void testStageAndClaimOutboxMessages() {
        UUID msgId = outboxInboxService.stageEvent(
                "EXECUTION",
                "exec-" + UUID.randomUUID(),
                "EXECUTION_STARTED",
                "openautomate.events",
                "execution.started",
                "{\"status\":\"RUNNING\"}",
                Instant.now(),
                null
        );

        assertThat(msgId).isNotNull();

        List<TransactionalOutboxEntity> claimed = outboxInboxService.claimBatchForRelay("worker-1", 10, 60);
        assertThat(claimed).isNotEmpty();
        assertThat(claimed).extracting(TransactionalOutboxEntity::getId).contains(msgId);

        TransactionalOutboxEntity inFlight = outboxRepository.findById(msgId).orElseThrow();
        assertThat(inFlight.getStatus()).isEqualTo("IN_FLIGHT");
        assertThat(inFlight.getClaimOwner()).isEqualTo("worker-1");
        assertThat(inFlight.getAttemptCount()).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("Verify fenced ACK transition with lease fencing guarantees")
    void testFencedAckTransition() {
        UUID msgId = outboxInboxService.stageEvent(
                "EXECUTION",
                "exec-" + UUID.randomUUID(),
                "EXECUTION_COMPLETED",
                "openautomate.events",
                "execution.completed",
                "{\"status\":\"PASSED\"}",
                Instant.now(),
                null
        );

        List<TransactionalOutboxEntity> claimed = outboxInboxService.claimBatchForRelay("worker-1", 10, 60);
        TransactionalOutboxEntity message = claimed.stream().filter(m -> m.getId().equals(msgId)).findFirst().orElseThrow();

        // Legitimate worker ACK
        RelayAckResult result = outboxInboxService.executeFencedAckTransition(
                msgId,
                message.getClaimToken(),
                "worker-1",
                null
        );

        assertThat(result).isEqualTo(RelayAckResult.SUCCESS);

        TransactionalOutboxEntity published = outboxRepository.findById(msgId).orElseThrow();
        assertThat(published.getStatus()).isEqualTo("PUBLISHED");
        assertThat(published.getPublishedAt()).isNotNull();

        // Stale worker or wrong token attempt to ACK must be fenced
        RelayAckResult staleResult = outboxInboxService.executeFencedAckTransition(
                msgId,
                UUID.randomUUID(),
                "worker-1",
                null
        );
        assertThat(staleResult).isEqualTo(RelayAckResult.FENCED_OUT);
    }

    @Test
    @DisplayName("Verify idempotent inbox consumption with exactly-once deduplication")
    void testInboxIdempotentConsumption() {
        String messageId = "msg-" + UUID.randomUUID();
        String consumerName = "execution-event-consumer";
        String payload = "{\"event\":\"TEST_EVENT\"}";
        Instant eventTimestamp = Instant.now();

        // First delivery: should be accepted
        boolean firstClaim = outboxInboxService.claimInboxEvent(
                messageId,
                consumerName,
                "EXECUTION_EVENT",
                "payload-hash-123",
                eventTimestamp
        );
        assertThat(firstClaim).isTrue();

        // Duplicate delivery: should be deduplicated (return false)
        boolean duplicateClaim = outboxInboxService.claimInboxEvent(
                messageId,
                consumerName,
                "EXECUTION_EVENT",
                "payload-hash-123",
                eventTimestamp
        );
        assertThat(duplicateClaim).isFalse();

        InboxConsumedEventEntity record = inboxRepository.findById(
                new InboxConsumedEventEntity.InboxConsumedEventId(messageId, consumerName)
        ).orElseThrow();
        assertThat(record.getPayloadHash()).isNotBlank();
        assertThat(record.getConsumedAt()).isNotNull();
    }

    @Test
    @DisplayName("Verify inbox rejects messages older than 7-day retention horizon")
    void testInboxRejectsExpiredMessageBeyondRetention() {
        String messageId = "expired-" + UUID.randomUUID();
        String consumerName = "audit-consumer";
        Instant eightDaysAgo = Instant.now().minus(8, ChronoUnit.DAYS);

        assertThatThrownBy(() -> outboxInboxService.claimInboxEvent(
                messageId,
                consumerName,
                "AUDIT_EVENT",
                "payload-hash",
                eightDaysAgo
        )).hasMessageContaining("MESSAGE_EXPIRED_BEYOND_RETENTION");
    }
}
