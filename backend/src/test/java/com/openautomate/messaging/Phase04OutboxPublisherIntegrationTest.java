package com.openautomate.messaging;

import com.openautomate.config.messaging.RabbitMqTopologyConfiguration;
import com.openautomate.dto.messaging.CloudEventsEnvelope;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.DlqArchiveRecordJpaRepository;
import com.openautomate.repository.InfrastructureIncidentJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.TransactionalOutboxJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.DlqArchiveRecordEntity;
import com.openautomate.repository.entity.TransactionalOutboxEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.messaging.OutboxRelayService;
import com.openautomate.service.persistence.DlqEvidenceService;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import com.openautomate.service.persistence.RelayAckResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;

import static com.openautomate.config.messaging.RabbitMqTopologyConfiguration.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Outbox Publisher Integration Test for DEP-02-P04-02 & DEP-03-P04-01.
 * Verifies Publisher Confirms, mandatory unroutable message detection,
 * complete retry eligibility lifecycle (PENDING -> IN_FLIGHT -> FAILED -> retry backoff -> IN_FLIGHT -> PUBLISHED),
 * 5-retry terminal dead-letter archival, stale confirm fencing, and replayed event ACK processing.
 * Executed against real PostgreSQL 18.3 and RabbitMQ 3.13+.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase04OutboxPublisherIntegrationTest {

    @Autowired
    private OutboxRelayService relayService;

    @Autowired
    private OutboxInboxPersistenceService persistenceService;

    @Autowired
    private DlqEvidenceService dlqEvidenceService;

    @Autowired
    private TransactionalOutboxJpaRepository outboxRepository;

    @Autowired
    private DlqArchiveRecordJpaRepository dlqRepository;

    @Autowired
    private InfrastructureIncidentJpaRepository incidentRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM transactional_outbox;");
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        jdbcTemplate.execute("DELETE FROM transactional_outbox;");
    }

    @Test
    @DisplayName("Verify successful outbox relay publication with broker confirm ACK")
    void testSuccessfulOutboxRelayPublication() {
        UUID eventId = persistenceService.stageEvent(
                "EXECUTION",
                "exec-publish-" + UUID.randomUUID(),
                "EXECUTION_STARTED",
                EXCHANGE_EXECUTION_EVENTS,
                ROUTING_KEY_EXECUTION_STARTED,
                "{\"status\":\"RUNNING\"}",
                Instant.now(),
                null
        );

        int published = relayService.relayBatch(10, 60);
        assertThat(published).isGreaterThanOrEqualTo(1);

        TransactionalOutboxEntity updated = outboxRepository.findById(eventId).orElseThrow();
        assertThat(updated.getStatus()).isEqualTo("PUBLISHED");
        assertThat(updated.getPublishedAt()).isNotNull();
        assertThat(updated.getClaimToken()).isNull();
        assertThat(updated.getClaimOwner()).isNull();
    }

    @Test
    @DisplayName("Verify unroutable message detection prevents false PUBLISHED transition")
    void testUnroutableMessageDetection() {
        // Publish to direct exchange with a non-existent routing key (no queue bound)
        String unboundRoutingKey = "unbound.route." + UUID.randomUUID();

        UUID eventId = persistenceService.stageEvent(
                "TASK",
                "task-unbound-" + UUID.randomUUID(),
                "TASK_UNROUTABLE",
                EXCHANGE_BACKGROUND_DIRECT,
                unboundRoutingKey,
                "{\"task\":\"unroutable\"}",
                Instant.now(),
                null
        );

        // Run relay batch
        relayService.relayBatch(10, 60);

        TransactionalOutboxEntity updated = outboxRepository.findById(eventId).orElseThrow();
        // Must NOT be PUBLISHED because message was returned unroutable
        assertThat(updated.getStatus()).isNotEqualTo("PUBLISHED");
        assertThat(updated.getStatus()).isIn("FAILED", "DEAD_LETTER");
        assertThat(updated.getLastError()).contains("UNROUTABLE_NO_MATCHING_QUEUE");
    }

    @Test
    @DisplayName("Verify publication retry exhaustion (5 retries) executes terminal DLQ archival")
    void testPublicationRetryExhaustionExecutesDlqArchival() {
        String unboundRoutingKey = "poison.route." + UUID.randomUUID();

        UUID eventId = persistenceService.stageEvent(
                "EXECUTION",
                "exec-poison-" + UUID.randomUUID(),
                "EXECUTION_POISON",
                EXCHANGE_WORKER_DISPATCH,
                unboundRoutingKey,
                "{\"payload\":\"critical_poison_payload\"}",
                Instant.now(),
                null
        );

        // Force retry_count to 4 so next failure triggers terminal archival (retry 5)
        TransactionalOutboxEntity entity = outboxRepository.findById(eventId).orElseThrow();
        entity.setRetryCount(4);
        outboxRepository.saveAndFlush(entity);

        // Execute relay: fails unroutable, exceeds 5 retries, triggers archival
        relayService.relayBatch(10, 60);

        TransactionalOutboxEntity deadLettered = outboxRepository.findById(eventId).orElseThrow();
        assertThat(deadLettered.getStatus()).isEqualTo("DEAD_LETTER");
        assertThat(deadLettered.getRetryCount()).isGreaterThanOrEqualTo(5);

        // Verify DLQ record was created
        DlqArchiveRecordEntity dlqRecord = dlqRepository.findByOriginalMessageId(eventId.toString()).orElseThrow();
        assertThat(dlqRecord.getStatus()).isEqualTo("ARCHIVED");
        assertThat(dlqRecord.getEncryptedPayloadStoragePath()).isNotBlank();
        assertThat(dlqRecord.getPayloadSha256()).isNotBlank();

        // Verify payload decryption and SHA-256 integrity check pass
        String decryptedPayload = dlqEvidenceService.readAndDecryptPayload(dlqRecord.getId());
        assertThat(decryptedPayload).contains("critical_poison_payload");
    }

    @Test
    @DisplayName("Verify replayed outbox message publication transitions parent DLQ to REPLAYED with audit log")
    void testReplayedOutboxMessagePublication() {
        // Create an audit user for replay
        UserEntity operator = new UserEntity();
        operator.setEmail("operator-" + UUID.randomUUID() + "@openautomate.local");
        operator.setFullName("Test Operator");
        operator.setPasswordHash("$2a$12$e0MYzXyjpJS7Pd0RVvHwHe1q.uU5n1zQjC68Jc/1d1JzQ8sF9Kz2.");
        operator.setStatus(UserStatus.ACTIVE);
        operator = userRepository.saveAndFlush(operator);

        // Create an original DLQ record in REPLAY_QUEUED state
        String origMsgId = "orig-" + UUID.randomUUID();
        UUID claimToken = UUID.randomUUID();
        DlqEvidenceService.EncryptedPayloadResult encResult = dlqEvidenceService.encryptAndStorePayload(
                origMsgId, claimToken, "{\"replayed\":\"payload\"}"
        );

        DlqArchiveRecordEntity dlqRecord = new DlqArchiveRecordEntity();
        dlqRecord.setOriginalMessageId(origMsgId);
        dlqRecord.setExchangeName(EXCHANGE_EXECUTION_EVENTS);
        dlqRecord.setRoutingKey(ROUTING_KEY_EXECUTION_COMPLETED);
        dlqRecord.setFailureReason("Pre-replay test failure");
        dlqRecord.setEncryptedPayloadStoragePath(encResult.storagePath());
        dlqRecord.setPayloadSha256(encResult.payloadSha256());
        dlqRecord.setStatus("REPLAY_QUEUED");
        dlqRecord.setReplayedBy(operator.getId());
        dlqRecord.setReplayedAt(Instant.now());
        dlqRecord.setReplayReason("Operator triggered manual recovery");
        dlqRecord = dlqRepository.saveAndFlush(dlqRecord);

        // Stage replayed event referencing parent DLQ record
        UUID replayedOutboxId = persistenceService.stageEvent(
                "EXECUTION",
                "exec-replayed-" + UUID.randomUUID(),
                "EXECUTION_COMPLETED",
                EXCHANGE_EXECUTION_EVENTS,
                ROUTING_KEY_EXECUTION_COMPLETED,
                "{\"replayed\":\"payload\"}",
                Instant.now(),
                dlqRecord.getId()
        );

        // Execute relay batch: successfully published to bound queue
        relayService.relayBatch(10, 60);

        // Verify outbox reached PUBLISHED
        TransactionalOutboxEntity published = outboxRepository.findById(replayedOutboxId).orElseThrow();
        assertThat(published.getStatus()).isEqualTo("PUBLISHED");

        // Verify parent DLQ transitioned from REPLAY_QUEUED to REPLAYED
        DlqArchiveRecordEntity updatedDlq = dlqRepository.findById(dlqRecord.getId()).orElseThrow();
        assertThat(updatedDlq.getStatus()).isEqualTo("REPLAYED");

        // Verify security audit record was inserted with truthful system actor attribution
        final String expectedTargetId = dlqRecord.getId().toString();
        List<com.openautomate.repository.entity.SecurityAuditEventEntity> auditEvents = auditRepository.findAll();
        boolean auditFound = auditEvents.stream().anyMatch(e ->
                "DLQ_MESSAGE_REPLAYED".equals(e.getEventType()) &&
                "system:outbox-relay".equals(e.getUserEmail()) &&
                expectedTargetId.equals(e.getProjectId())
        );
        assertThat(auditFound).isTrue();
    }

    @Test
    @DisplayName("Verify full retry eligibility lifecycle: PENDING -> IN_FLIGHT -> FAILED -> retry eligibility -> IN_FLIGHT -> PUBLISHED")
    void testFullLifecyclePendingToInFlightToFailedToEligibleToPublished() {
        // 1. Stage in PENDING state
        UUID eventId = persistenceService.stageEvent(
                "EXECUTION",
                "exec-cycle-" + UUID.randomUUID(),
                "EXECUTION_STARTED",
                EXCHANGE_EXECUTION_EVENTS,
                ROUTING_KEY_EXECUTION_STARTED,
                "{\"cycle\":\"verified\"}",
                Instant.now(),
                null
        );

        TransactionalOutboxEntity initial = outboxRepository.findById(eventId).orElseThrow();
        assertThat(initial.getStatus()).isEqualTo("PENDING");
        assertThat(initial.getRetryCount()).isEqualTo(0);
        assertThat(initial.getAttemptCount()).isEqualTo(0);

        // 2. Claim for relay: transitions to IN_FLIGHT, attempt_count = 1
        List<TransactionalOutboxEntity> claimed1 = persistenceService.claimBatchForRelay("relay-node-cycle", 100, 60);
        TransactionalOutboxEntity inFlight1 = claimed1.stream().filter(e -> e.getId().equals(eventId)).findFirst().orElseThrow();
        assertThat(inFlight1.getStatus()).isEqualTo("IN_FLIGHT");
        assertThat(inFlight1.getAttemptCount()).isEqualTo(1);
        UUID token1 = inFlight1.getClaimToken();
        assertThat(token1).isNotNull();

        // 3. Simulate publication failure: transitions to FAILED with exponential backoff
        boolean failed = persistenceService.executeFencedFailureTransition(
                eventId, token1, "relay-node-cycle", "Simulated transient network timeout"
        );
        assertThat(failed).isTrue();

        TransactionalOutboxEntity failedEntity = outboxRepository.findById(eventId).orElseThrow();
        assertThat(failedEntity.getStatus()).isEqualTo("FAILED");
        assertThat(failedEntity.getRetryCount()).isEqualTo(1);
        assertThat(failedEntity.getNextRetryAt()).isNotNull();
        assertThat(failedEntity.getClaimToken()).isNull();

        // 4. Verify NOT claimed while next_retry_at is in the future
        List<TransactionalOutboxEntity> prematurelyClaimed = persistenceService.claimBatchForRelay("relay-node-cycle", 100, 60);
        assertThat(prematurelyClaimed).noneMatch(e -> e.getId().equals(eventId));

        // 5. Fast-forward next_retry_at into the past to simulate backoff elapsing
        jdbcTemplate.update("UPDATE transactional_outbox SET next_retry_at = clock_timestamp() - INTERVAL '1 second' WHERE id = ?", eventId);

        // 6. Claim for second attempt: successfully claimed from FAILED state!
        List<TransactionalOutboxEntity> claimed2 = persistenceService.claimBatchForRelay("relay-node-cycle", 100, 60);
        TransactionalOutboxEntity inFlight2 = claimed2.stream().filter(e -> e.getId().equals(eventId)).findFirst().orElseThrow();
        assertThat(inFlight2.getStatus()).isEqualTo("IN_FLIGHT");
        assertThat(inFlight2.getAttemptCount()).isEqualTo(2);
        UUID token2 = inFlight2.getClaimToken();
        assertThat(token2).isNotEqualTo(token1);

        // 7. Successful broker ACK transition
        RelayAckResult ackResult = persistenceService.executeFencedAckTransition(
                eventId, token2, "relay-node-cycle", null
        );
        assertThat(ackResult).isEqualTo(RelayAckResult.SUCCESS);

        TransactionalOutboxEntity published = outboxRepository.findById(eventId).orElseThrow();
        assertThat(published.getStatus()).isEqualTo("PUBLISHED");
        assertThat(published.getPublishedAt()).isNotNull();
    }

    @Test
    @DisplayName("Verify delayed or stale confirm callback is fenced out by lease and token check")
    void testDelayedOrStaleConfirmCallbackFencedOut() {
        UUID eventId = persistenceService.stageEvent(
                "EXECUTION",
                "exec-stale-ack-" + UUID.randomUUID(),
                "EXECUTION_STARTED",
                EXCHANGE_EXECUTION_EVENTS,
                ROUTING_KEY_EXECUTION_STARTED,
                "{\"stale\":\"ack\"}",
                Instant.now(),
                null
        );

        List<TransactionalOutboxEntity> claimed = persistenceService.claimBatchForRelay("relay-node-fence", 100, 60);
        TransactionalOutboxEntity inFlight = claimed.stream().filter(e -> e.getId().equals(eventId)).findFirst().orElseThrow();

        // 1. Wrong claim token must be fenced out
        RelayAckResult wrongTokenResult = persistenceService.executeFencedAckTransition(
                eventId, UUID.randomUUID(), "relay-node-fence", null
        );
        assertThat(wrongTokenResult).isEqualTo(RelayAckResult.FENCED_OUT);

        // 2. Expired lease must be fenced out even with correct token
        jdbcTemplate.update("UPDATE transactional_outbox SET claim_expires_at = clock_timestamp() - INTERVAL '10 seconds' WHERE id = ?", eventId);

        RelayAckResult expiredLeaseResult = persistenceService.executeFencedAckTransition(
                eventId, inFlight.getClaimToken(), "relay-node-fence", null
        );
        assertThat(expiredLeaseResult).isEqualTo(RelayAckResult.FENCED_OUT);

        // Ensure status was NOT corrupted to PUBLISHED
        TransactionalOutboxEntity stillInFlight = outboxRepository.findById(eventId).orElseThrow();
        assertThat(stillInFlight.getStatus()).isEqualTo("IN_FLIGHT");
        assertThat(stillInFlight.getPublishedAt()).isNull();
    }

    @Test
    @DisplayName("Verify concurrent relay instances claim distinct disjoint event subsets")
    void testConcurrentRelayInstancesClaimDistinctDisjointBatches() throws Exception {
        List<UUID> stagedIds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            UUID id = persistenceService.stageEvent(
                    "CONCURRENCY",
                    "conc-" + UUID.randomUUID(),
                    "CONCURRENT_EVENT",
                    EXCHANGE_EXECUTION_EVENTS,
                    ROUTING_KEY_EXECUTION_STARTED,
                    "{\"index\":" + i + "}",
                    Instant.now(),
                    null
            );
            stagedIds.add(id);
        }

        Set<UUID> relay1Claimed = ConcurrentHashMap.newKeySet();
        Set<UUID> relay2Claimed = ConcurrentHashMap.newKeySet();

        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        executor.submit(() -> {
            try {
                startLatch.await();
                List<TransactionalOutboxEntity> batch = persistenceService.claimBatchForRelay("concurrent-relay-1", 5, 60);
                batch.forEach(e -> relay1Claimed.add(e.getId()));
            } catch (Exception e) {
                // ignore
            } finally {
                doneLatch.countDown();
            }
        });

        executor.submit(() -> {
            try {
                startLatch.await();
                List<TransactionalOutboxEntity> batch = persistenceService.claimBatchForRelay("concurrent-relay-2", 5, 60);
                batch.forEach(e -> relay2Claimed.add(e.getId()));
            } catch (Exception e) {
                // ignore
            } finally {
                doneLatch.countDown();
            }
        });

        startLatch.countDown();
        doneLatch.await(5, TimeUnit.SECONDS);
        executor.shutdown();

        // Verify zero overlap between batches claimed by concurrent instances
        Set<UUID> intersection = new HashSet<>(relay1Claimed);
        intersection.retainAll(relay2Claimed);
        assertThat(intersection).isEmpty();
    }
}
