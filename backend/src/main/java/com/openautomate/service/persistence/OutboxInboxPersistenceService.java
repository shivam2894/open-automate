package com.openautomate.service.persistence;

import com.openautomate.repository.InboxConsumedEventJpaRepository;
import com.openautomate.repository.TransactionalOutboxJpaRepository;
import com.openautomate.repository.entity.TransactionalOutboxEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Service managing Transactional Outbox staging, relay batch claiming,
 * fenced ACK/DLQ transitions, and idempotent inbox deduplication.
 */
@Service
public class OutboxInboxPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(OutboxInboxPersistenceService.class);
    private static final Duration SEVEN_DAYS = Duration.ofDays(7);

    private final JdbcTemplate jdbcTemplate;
    private final TransactionalOutboxJpaRepository outboxRepository;
    private final InboxConsumedEventJpaRepository inboxRepository;
    private final TransactionTemplate transactionTemplate;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.telemetry.PlatformExecutionMetricsService platformExecutionMetricsService;

    public OutboxInboxPersistenceService(JdbcTemplate jdbcTemplate,
                                         TransactionalOutboxJpaRepository outboxRepository,
                                         InboxConsumedEventJpaRepository inboxRepository,
                                         PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.outboxRepository = outboxRepository;
        this.inboxRepository = inboxRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Stages a new event in transactional_outbox.
     * Can participate in existing ambient transaction (e.g. business mutation).
     */
    @Transactional
    public UUID stageEvent(String aggregateType, String aggregateId, String eventType,
                           String exchangeName, String routingKey, String payload,
                           Instant eventTimestamp, UUID replayedFromDlqRecordId) {
        UUID id = UUID.randomUUID();
        Instant timestamp = eventTimestamp != null ? eventTimestamp : Instant.now();

        jdbcTemplate.update("""
            INSERT INTO transactional_outbox (
                id, aggregate_type, aggregate_id, event_type, exchange_name, routing_key,
                payload, event_timestamp, status, retry_count, attempt_count,
                replayed_from_dlq_record_id, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, CAST(? AS JSONB), ?, 'PENDING', 0, 0, ?, clock_timestamp())
        """, id, aggregateType, aggregateId, eventType, exchangeName, routingKey,
                payload, Timestamp.from(timestamp), replayedFromDlqRecordId);

        return id;
    }

    /**
     * Claims a batch of eligible records for relay under FOR UPDATE SKIP LOCKED.
     * Commits immediately in an isolated transaction to release database locks before network I/O.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<TransactionalOutboxEntity> claimBatchForRelay(String relayNodeId, int limit, int leaseSeconds) {
        return outboxRepository.claimBatchForRelay(relayNodeId, limit, leaseSeconds);
    }

    /**
     * Claims a batch of expired, exhausted records (attempt_count >= 10) for sweeper under FOR UPDATE SKIP LOCKED.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<TransactionalOutboxEntity> claimExpiredBatchForSweeper(String sweeperNodeId, int limit, int leaseSeconds) {
        return jdbcTemplate.query("""
            WITH eligible_expired AS (
                SELECT id
                FROM transactional_outbox
                WHERE status = 'IN_FLIGHT' 
                  AND claim_expires_at <= clock_timestamp() 
                  AND attempt_count >= 10
                ORDER BY created_at ASC
                LIMIT ?
                FOR UPDATE SKIP LOCKED
            )
            UPDATE transactional_outbox o
            SET claim_token = gen_random_uuid(),
                claim_owner = ?,
                claim_expires_at = clock_timestamp() + (CAST(? AS TEXT) || ' seconds')::INTERVAL,
                attempt_count = o.attempt_count + 1
            FROM eligible_expired e
            WHERE o.id = e.id
            RETURNING o.id, o.aggregate_type, o.aggregate_id, o.event_type, o.payload,
                      o.exchange_name, o.routing_key, o.status, o.retry_count, o.attempt_count,
                      o.claim_owner, o.claim_token, o.claim_expires_at, o.next_retry_at,
                      o.replayed_from_dlq_record_id, o.event_timestamp, o.created_at,
                      o.published_at, o.last_error
        """, (rs, rowNum) -> {
            TransactionalOutboxEntity entity = new TransactionalOutboxEntity();
            entity.setId(rs.getObject("id", UUID.class));
            entity.setAggregateType(rs.getString("aggregate_type"));
            entity.setAggregateId(rs.getString("aggregate_id"));
            entity.setEventType(rs.getString("event_type"));
            entity.setPayload(rs.getString("payload"));
            entity.setExchangeName(rs.getString("exchange_name"));
            entity.setRoutingKey(rs.getString("routing_key"));
            entity.setStatus(rs.getString("status"));
            entity.setRetryCount(rs.getInt("retry_count"));
            entity.setAttemptCount(rs.getInt("attempt_count"));
            entity.setClaimOwner(rs.getString("claim_owner"));
            entity.setClaimToken(rs.getObject("claim_token", UUID.class));
            entity.setClaimExpiresAt(rs.getTimestamp("claim_expires_at") != null ? rs.getTimestamp("claim_expires_at").toInstant() : null);
            entity.setNextRetryAt(rs.getTimestamp("next_retry_at") != null ? rs.getTimestamp("next_retry_at").toInstant() : null);
            entity.setReplayedFromDlqRecordId(rs.getObject("replayed_from_dlq_record_id", UUID.class));
            entity.setEventTimestamp(rs.getTimestamp("event_timestamp") != null ? rs.getTimestamp("event_timestamp").toInstant() : null);
            entity.setCreatedAt(rs.getTimestamp("created_at") != null ? rs.getTimestamp("created_at").toInstant() : null);
            entity.setPublishedAt(rs.getTimestamp("published_at") != null ? rs.getTimestamp("published_at").toInstant() : null);
            entity.setLastError(rs.getString("last_error"));
            return entity;
        }, limit, sweeperNodeId, leaseSeconds);
    }

    /**
     * Executes the fenced broker ACK transition with gated DLQ transition and security audit logging.
     * Evaluates CTE projection counts inside a TransactionTemplate callback before commit.
     */
    public RelayAckResult executeFencedAckTransition(UUID id, UUID claimToken, String relayNodeId, UUID replayedFromDlqRecordId) {
        return transactionTemplate.execute(status -> {
            String sql = """
                WITH published_outbox AS (
                    UPDATE transactional_outbox 
                    SET status = 'PUBLISHED',
                        published_at = clock_timestamp(),
                        claim_token = NULL,
                        claim_expires_at = NULL,
                        claim_owner = NULL,
                        last_error = NULL
                    WHERE id = ? 
                      AND claim_token = ? 
                      AND claim_owner = ?
                      AND (claim_expires_at IS NULL OR claim_expires_at > clock_timestamp())
                    RETURNING id, replayed_from_dlq_record_id
                ),
                updated_dlq AS (
                    UPDATE dlq_archive_records d
                    SET status = 'REPLAYED'
                    FROM published_outbox p
                    WHERE d.id = p.replayed_from_dlq_record_id
                      AND d.status = 'REPLAY_QUEUED'
                    RETURNING d.id, d.replayed_by, d.original_message_id
                ),
                ins_audit AS (
                    INSERT INTO security_audit_events (
                        id, event_type, actor_user_id, actor_username, target_resource, target_id,
                        client_ip, user_agent, description, metadata, created_at
                    )
                    SELECT 
                        gen_random_uuid(),
                        'DLQ_MESSAGE_REPLAYED',
                        NULL,
                        'system:outbox-relay',
                        'dlq_archive_records',
                        u.id::text,
                        NULL,
                        'OpenAutomate-OutboxRelay/' || ?,
                        'Replayed DLQ message confirmed published to broker (ACK)',
                        jsonb_build_object(
                            'original_message_id', u.original_message_id,
                            'replayed_outbox_id', p.id,
                            'broker_confirm', 'ACK',
                            'relay_node_id', ?,
                            'initiated_by_user_id', u.replayed_by
                        ),
                        clock_timestamp()
                    FROM updated_dlq u
                    CROSS JOIN published_outbox p
                    RETURNING id
                )
                SELECT 
                    (SELECT count(*) FROM published_outbox) AS outbox_updated_count,
                    (SELECT count(*) FROM updated_dlq) AS dlq_updated_count,
                    (SELECT count(*) FROM ins_audit) AS audit_inserted_count
            """;

            AckCounts counts = jdbcTemplate.queryForObject(sql, (rs, rowNum) -> new AckCounts(
                    rs.getInt("outbox_updated_count"),
                    rs.getInt("dlq_updated_count"),
                    rs.getInt("audit_inserted_count")
            ), id, claimToken, relayNodeId, relayNodeId, relayNodeId);

            if (counts == null || counts.outboxUpdatedCount == 0) {
                return RelayAckResult.FENCED_OUT;
            }

            // Ordinary Outbox Event
            if (replayedFromDlqRecordId == null) {
                if (counts.outboxUpdatedCount == 1 && counts.dlqUpdatedCount == 0 && counts.auditInsertedCount == 0) {
                    return RelayAckResult.SUCCESS;
                }
                status.setRollbackOnly();
                throw new InconsistentLifecycleStateException(
                        "Ordinary outbox ACK touched unexpected DLQ or audit records: " + counts);
            }

            // Replayed Outbox Event
            if (counts.outboxUpdatedCount == 1 && counts.dlqUpdatedCount == 1 && counts.auditInsertedCount == 1) {
                return RelayAckResult.SUCCESS;
            }

            status.setRollbackOnly();
            throw new InconsistentLifecycleStateException(
                    "Replayed outbox ACK failed to transition parent DLQ to REPLAYED or insert audit record: " + counts);
        });
    }

    /**
     * Executes publication failure transition (for retries < 5).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean executeFencedFailureTransition(UUID id, UUID claimToken, String relayNodeId, String errorMessage) {
        int updated = jdbcTemplate.update("""
            UPDATE transactional_outbox 
            SET status = 'FAILED',
                retry_count = retry_count + 1,
                next_retry_at = clock_timestamp() + (POWER(2, LEAST(retry_count + 1, 6)) * INTERVAL '1 second'),
                claim_token = NULL,
                claim_expires_at = NULL,
                claim_owner = NULL,
                last_error = ?
            WHERE id = ? 
              AND claim_token = ? 
              AND claim_owner = ?
              AND (claim_expires_at IS NULL OR claim_expires_at > clock_timestamp())
        """, errorMessage, id, claimToken, relayNodeId);

        return updated == 1;
    }

    /**
     * Executes the Shared Durable Archival Contract (for retry exhaustion >= 5 or sweeper exhaustion >= 10).
     */
    public ArchivalResult executeFencedArchivalTransition(UUID id, UUID claimToken, String relayNodeId,
                                                         String errorMessage, String encryptedStoragePath,
                                                         String payloadSha256, UUID replayedFromDlqRecordId,
                                                         String sourceService) {
        return transactionTemplate.execute(status -> {
            String sql = """
                WITH failed_outbox AS (
                    UPDATE transactional_outbox
                    SET status = 'DEAD_LETTER',
                        retry_count = retry_count + 1,
                        claim_token = NULL,
                        claim_expires_at = NULL,
                        claim_owner = NULL,
                        last_error = ?
                    WHERE id = ? 
                      AND claim_token = ? 
                      AND claim_owner = ?
                      AND (claim_expires_at IS NULL OR claim_expires_at > clock_timestamp())
                    RETURNING id, replayed_from_dlq_record_id, exchange_name, routing_key, event_type
                ),
                ins_dlq AS (
                    INSERT INTO dlq_archive_records (
                        id, original_message_id, exchange_name, routing_key, failure_reason,
                        encrypted_payload_storage_path, payload_sha256, status, created_at
                    )
                    SELECT gen_random_uuid(), f.id::text, f.exchange_name, f.routing_key, ?,
                           ?, ?, 'ARCHIVED', clock_timestamp()
                    FROM failed_outbox f
                    WHERE f.replayed_from_dlq_record_id IS NULL
                    ON CONFLICT (original_message_id) DO NOTHING
                    RETURNING id
                ),
                revert_dlq AS (
                    UPDATE dlq_archive_records r
                    SET status = 'ARCHIVED',
                        replay_reason = COALESCE(r.replay_reason, '') || E'\\n[Replay Publication Failed]: ' || ?
                    FROM failed_outbox f
                    WHERE r.id = f.replayed_from_dlq_record_id
                      AND r.status = 'REPLAY_QUEUED'
                    RETURNING r.id
                ),
                ins_incident AS (
                    INSERT INTO infrastructure_incidents (
                        id, fingerprint, incident_type, severity, source_service, title, description, status, created_at, updated_at
                    )
                    SELECT gen_random_uuid(), 'OUTBOX_DEAD_LETTER:' || f.id::text, 'OUTBOX_DEAD_LETTER', 'WARNING',
                           ?, 'Transactional Outbox Event Dead-Lettered: ' || f.event_type,
                           ?, 'OPEN', clock_timestamp(), clock_timestamp()
                    FROM failed_outbox f
                    ON CONFLICT (fingerprint) WHERE status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING') DO UPDATE
                    SET updated_at = clock_timestamp(), last_seen_at = clock_timestamp(), description = EXCLUDED.description
                    RETURNING id
                )
                SELECT 
                    (SELECT count(*) FROM failed_outbox) AS outbox_updated_count,
                    (SELECT count(*) FROM ins_dlq) AS dlq_inserted_count,
                    (SELECT count(*) FROM revert_dlq) AS dlq_reverted_count,
                    (SELECT count(*) FROM ins_incident) AS incident_count
            """;

            ArchivalCounts counts = jdbcTemplate.queryForObject(sql, (rs, rowNum) -> new ArchivalCounts(
                    rs.getInt("outbox_updated_count"),
                    rs.getInt("dlq_inserted_count"),
                    rs.getInt("dlq_reverted_count"),
                    rs.getInt("incident_count")
            ), errorMessage, id, claimToken, relayNodeId,
                    errorMessage, encryptedStoragePath, payloadSha256,
                    errorMessage,
                    sourceService, errorMessage);

            if (counts == null || counts.outboxUpdatedCount == 0) {
                return ArchivalResult.FENCED_OUT;
            }

            // Case 2: Ordinary Outbox Event Dead-Lettered
            if (replayedFromDlqRecordId == null) {
                if (counts.outboxUpdatedCount == 1 && counts.dlqRevertedCount == 0 && counts.incidentCount == 1) {
                    return ArchivalResult.SUCCESS;
                }
                status.setRollbackOnly();
                throw new InconsistentLifecycleStateException(
                        "Ordinary dead-letter archival violated count expectations: " + counts);
            }

            // Case 3: Replayed Outbox Event Dead-Lettered
            if (counts.outboxUpdatedCount == 1 && counts.dlqInsertedCount == 0 &&
                    counts.dlqRevertedCount == 1 && counts.incidentCount == 1) {
                return ArchivalResult.SUCCESS;
            }

            status.setRollbackOnly();
            if (platformExecutionMetricsService != null) {
                platformExecutionMetricsService.recordDlqArchivalFailure();
            }
            throw new InconsistentLifecycleStateException(
                    "Replayed dead-letter archival failed to revert parent DLQ record: " + counts);
        });
    }

    public enum InboxConsumptionResult {
        SUCCESS_COMMITTED,
        DUPLICATE_ALREADY_COMMITTED,
        EXPIRED_BEYOND_RETENTION
    }

    /**
     * Atomically claims an inbox event and executes its business processing within a single durable transaction.
     * Enforces the authoritative 7-day retention horizon via PostgreSQL clock_timestamp().
     * If the business handler fails or throws an exception, the entire transaction rolls back,
     * ensuring the inbox entry is not committed without the required durable business outcome.
     *
     * @return InboxConsumptionResult indicating whether newly committed, already committed duplicate, or expired
     */
    @Transactional
    public InboxConsumptionResult processInboxEventTransactionally(
            String messageId,
            String consumerName,
            String eventType,
            String payloadHash,
            Instant eventTimestamp,
            Consumer<JsonNode> businessHandler,
            JsonNode payloadData) {

        if (isMessageBeyondRetentionHorizon(eventTimestamp)) {
            return InboxConsumptionResult.EXPIRED_BEYOND_RETENTION;
        }

        int rows = inboxRepository.insertIfAbsent(messageId, consumerName, eventType, payloadHash, eventTimestamp);
        if (rows == 0) {
            // Already claimed and committed by a prior transaction
            return InboxConsumptionResult.DUPLICATE_ALREADY_COMMITTED;
        }

        if (businessHandler != null) {
            businessHandler.accept(payloadData);
        }

        return InboxConsumptionResult.SUCCESS_COMMITTED;
    }

    /**
     * Atomically claims an inbox event for idempotent processing.
     * Enforces the 7-day retention horizon rule.
     * Returns true if newly claimed, false if duplicate.
     */
    @Transactional
    public boolean claimInboxEvent(String messageId, String consumerName, String eventType,
                                   String payloadHash, Instant eventTimestamp) {
        if (isMessageBeyondRetentionHorizon(eventTimestamp)) {
            throw new IllegalArgumentException("MESSAGE_EXPIRED_BEYOND_RETENTION: Message " + messageId +
                    " timestamp is beyond the 7-day retention horizon");
        }

        int rows = inboxRepository.insertIfAbsent(messageId, consumerName, eventType, payloadHash, eventTimestamp);
        return rows == 1;
    }

    /**
     * Evaluates whether the event timestamp exceeds the 7-day inbox retention horizon.
     * Authoritative decision made by PostgreSQL database clock: clock_timestamp() - eventTimestamp > INTERVAL '7 days'.
     */
    public boolean isMessageBeyondRetentionHorizon(Instant eventTimestamp) {
        if (eventTimestamp == null) {
            return false;
        }
        Boolean expired = jdbcTemplate.queryForObject(
                "SELECT (clock_timestamp() - ? > INTERVAL '7 days')",
                Boolean.class,
                Timestamp.from(eventTimestamp)
        );
        return Boolean.TRUE.equals(expired);
    }

    /**
     * Returns the authoritative PostgreSQL clock timestamp.
     */
    public Instant getDatabaseClockTimestamp() {
        Timestamp ts = jdbcTemplate.queryForObject("SELECT clock_timestamp()", Timestamp.class);
        return ts != null ? ts.toInstant() : Instant.now();
    }

    private record AckCounts(int outboxUpdatedCount, int dlqUpdatedCount, int auditInsertedCount) {}
    private record ArchivalCounts(int outboxUpdatedCount, int dlqInsertedCount, int dlqRevertedCount, int incidentCount) {}
}

