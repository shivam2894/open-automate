package com.openautomate.messaging;

import com.openautomate.repository.DlqArchiveRecordJpaRepository;
import com.openautomate.repository.InfrastructureIncidentJpaRepository;
import com.openautomate.repository.TransactionalOutboxJpaRepository;
import com.openautomate.repository.entity.DlqArchiveRecordEntity;
import com.openautomate.repository.entity.TransactionalOutboxEntity;
import com.openautomate.service.messaging.OutboxExpiredClaimSweeper;
import com.openautomate.service.persistence.ArchivalResult;
import com.openautomate.service.persistence.DlqEvidenceService;
import com.openautomate.service.persistence.OutboxInboxPersistenceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static com.openautomate.config.messaging.RabbitMqTopologyConfiguration.*;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sweeper Integration Test for DEP-03-P04-01.
 * Verifies 10th-claim-exhaustion sweeping, AES-256-GCM stream encryption to unique destination paths,
 * claim recovery when attempt_count < 10, and lease-expiry fencing against stale claimants.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase04ExpiredClaimSweeperIntegrationTest {

    @Autowired
    private OutboxExpiredClaimSweeper claimSweeper;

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
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM transactional_outbox;");
    }

    @Test
    @DisplayName("Verify sweeper archives exhausted in-flight records (attempt_count >= 10, lease expired)")
    void testSweeperArchivesExhaustedInFlightClaims() {
        UUID eventId = persistenceService.stageEvent(
                "EXECUTION",
                "exec-sweeper-" + UUID.randomUUID(),
                "EXECUTION_PROGRESS",
                EXCHANGE_EXECUTION_EVENTS,
                ROUTING_KEY_EXECUTION_PROGRESS,
                "{\"step\":\"crashed_step_payload\"}",
                Instant.now(),
                null
        );

        // Simulate exhausted in-flight state with expired lease
        TransactionalOutboxEntity entity = outboxRepository.findById(eventId).orElseThrow();
        entity.setStatus("IN_FLIGHT");
        entity.setAttemptCount(10);
        entity.setClaimToken(UUID.randomUUID());
        entity.setClaimOwner("crashed-worker-node");
        entity.setClaimExpiresAt(Instant.now().minus(5, ChronoUnit.MINUTES));
        outboxRepository.saveAndFlush(entity);

        // Run sweeper
        int swept = claimSweeper.sweepExpiredClaims(10, 60);
        assertThat(swept).isGreaterThanOrEqualTo(1);

        TransactionalOutboxEntity deadLettered = outboxRepository.findById(eventId).orElseThrow();
        assertThat(deadLettered.getStatus()).isEqualTo("DEAD_LETTER");
        assertThat(deadLettered.getLastError()).contains("OUTBOX_CLAIM_ATTEMPTS_EXHAUSTED");

        // Verify DLQ evidence record created
        DlqArchiveRecordEntity dlq = dlqRepository.findByOriginalMessageId(eventId.toString()).orElseThrow();
        assertThat(dlq.getStatus()).isEqualTo("ARCHIVED");
        assertThat(dlq.getEncryptedPayloadStoragePath()).isNotBlank();

        // Verify payload decryption integrity
        String decrypted = dlqEvidenceService.readAndDecryptPayload(dlq.getId());
        assertThat(decrypted).contains("crashed_step_payload");
    }

    @Test
    @DisplayName("Verify sweeper ignores active in-flight claims whose lease has not expired")
    void testSweeperIgnoresActiveUnexpiredClaims() {
        UUID eventId = persistenceService.stageEvent(
                "TASK",
                "task-active-" + UUID.randomUUID(),
                "TASK_ACTIVE",
                EXCHANGE_BACKGROUND_DIRECT,
                ROUTING_KEY_TASK_DATASET,
                "{\"active\":true}",
                Instant.now(),
                null
        );

        // Set attempt_count >= 10, but lease is ACTIVE in the future
        TransactionalOutboxEntity entity = outboxRepository.findById(eventId).orElseThrow();
        entity.setStatus("IN_FLIGHT");
        entity.setAttemptCount(10);
        entity.setClaimToken(UUID.randomUUID());
        entity.setClaimOwner("active-relay-node");
        entity.setClaimExpiresAt(Instant.now().plus(10, ChronoUnit.MINUTES));
        outboxRepository.saveAndFlush(entity);

        // Run sweeper: must NOT sweep active lease
        claimSweeper.sweepExpiredClaims(10, 60);

        TransactionalOutboxEntity stillInFlight = outboxRepository.findById(eventId).orElseThrow();
        assertThat(stillInFlight.getStatus()).isEqualTo("IN_FLIGHT");
    }

    @Test
    @DisplayName("Verify expired in-flight claim with attempt_count < 10 is recovered by relay, not sweeper")
    void testExpiredInFlightClaimRecoveryByRelayWhenAttemptsUnderTen() {
        UUID eventId = persistenceService.stageEvent(
                "TASK",
                "task-recover-" + UUID.randomUUID(),
                "TASK_RECOVERY",
                EXCHANGE_BACKGROUND_DIRECT,
                ROUTING_KEY_TASK_DATASET,
                "{\"recover\":true}",
                Instant.now(),
                null
        );

        // Set attempt_count = 3 (< 10), and lease expired in the past
        TransactionalOutboxEntity entity = outboxRepository.findById(eventId).orElseThrow();
        entity.setStatus("IN_FLIGHT");
        entity.setAttemptCount(3);
        UUID oldToken = UUID.randomUUID();
        entity.setClaimToken(oldToken);
        entity.setClaimOwner("crashed-relay-node");
        entity.setClaimExpiresAt(Instant.now().minus(2, ChronoUnit.MINUTES));
        outboxRepository.saveAndFlush(entity);

        // Sweeper must NOT claim it because attempt_count < 10
        List<TransactionalOutboxEntity> swept = persistenceService.claimExpiredBatchForSweeper("sweeper-test", 10, 60);
        assertThat(swept).noneMatch(e -> e.getId().equals(eventId));

        // Relay CAN claim and recover it because attempt_count < 10 and lease expired
        List<TransactionalOutboxEntity> relayClaimed = persistenceService.claimBatchForRelay("recovering-relay-node", 100, 60);
        TransactionalOutboxEntity recovered = relayClaimed.stream().filter(e -> e.getId().equals(eventId)).findFirst().orElseThrow();

        assertThat(recovered.getStatus()).isEqualTo("IN_FLIGHT");
        assertThat(recovered.getAttemptCount()).isEqualTo(4);
        assertThat(recovered.getClaimOwner()).isEqualTo("recovering-relay-node");
        assertThat(recovered.getClaimToken()).isNotEqualTo(oldToken);
    }

    @Test
    @DisplayName("Verify stale claimant archival is fenced out if claim token or owner is superseded")
    void testStaleClaimantFencingOnTokenMismatch() {
        UUID eventId = persistenceService.stageEvent(
                "EXECUTION",
                "exec-fenced-" + UUID.randomUUID(),
                "EXECUTION_FENCED",
                EXCHANGE_EXECUTION_EVENTS,
                ROUTING_KEY_EXECUTION_STARTED,
                "{\"fenced\":true}",
                Instant.now(),
                null
        );

        TransactionalOutboxEntity entity = outboxRepository.findById(eventId).orElseThrow();
        entity.setStatus("IN_FLIGHT");
        entity.setClaimToken(UUID.randomUUID());
        entity.setClaimOwner("winning-node");
        entity.setClaimExpiresAt(Instant.now().plus(60, ChronoUnit.SECONDS));
        outboxRepository.saveAndFlush(entity);

        // A stale claimant with an old token attempts to execute archival transition
        UUID staleToken = UUID.randomUUID();
        ArchivalResult result = persistenceService.executeFencedArchivalTransition(
                eventId, staleToken, "stale-node",
                "STALE_ATTEMPT", "/dummy/path.enc", "sha256dummy",
                null, "StaleClaimant"
        );

        assertThat(result).isEqualTo(ArchivalResult.FENCED_OUT);

        // Ensure record is intact and was not corrupted by stale claimant
        TransactionalOutboxEntity intact = outboxRepository.findById(eventId).orElseThrow();
        assertThat(intact.getStatus()).isEqualTo("IN_FLIGHT");
        assertThat(intact.getClaimOwner()).isEqualTo("winning-node");
    }
}
