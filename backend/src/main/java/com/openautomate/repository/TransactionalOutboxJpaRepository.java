package com.openautomate.repository;

import com.openautomate.repository.entity.TransactionalOutboxEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TransactionalOutboxJpaRepository extends JpaRepository<TransactionalOutboxEntity, UUID> {

    List<TransactionalOutboxEntity> findByStatus(String status);

    @Query(value = """
        WITH eligible_events AS (
            SELECT id
            FROM transactional_outbox
            WHERE (status = 'PENDING' AND (next_retry_at IS NULL OR next_retry_at <= clock_timestamp()))
               OR (status = 'FAILED' AND retry_count < 5 AND (next_retry_at IS NULL OR next_retry_at <= clock_timestamp()))
               OR (status = 'IN_FLIGHT' AND claim_expires_at <= clock_timestamp() AND attempt_count < 10)
            ORDER BY created_at ASC
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
        )
        UPDATE transactional_outbox o
        SET status = 'IN_FLIGHT',
            claim_owner = :relayNodeId,
            claim_token = gen_random_uuid(),
            claim_expires_at = clock_timestamp() + (CAST(:leaseSeconds AS TEXT) || ' seconds')::INTERVAL,
            attempt_count = o.attempt_count + 1
        FROM eligible_events e
        WHERE o.id = e.id
        RETURNING o.id, o.aggregate_type, o.aggregate_id, o.event_type, o.payload,
                  o.exchange_name, o.routing_key, o.status, o.retry_count, o.attempt_count,
                  o.claim_owner, o.claim_token, o.claim_expires_at, o.next_retry_at,
                  o.replayed_from_dlq_record_id, o.event_timestamp, o.created_at,
                  o.published_at, o.last_error
        """, nativeQuery = true)
    List<TransactionalOutboxEntity> claimBatchForRelay(@Param("relayNodeId") String relayNodeId,
                                                       @Param("limit") int limit,
                                                       @Param("leaseSeconds") int leaseSeconds);
}

