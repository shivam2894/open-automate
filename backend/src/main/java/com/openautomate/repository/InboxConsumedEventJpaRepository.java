package com.openautomate.repository;

import com.openautomate.repository.entity.InboxConsumedEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface InboxConsumedEventJpaRepository extends JpaRepository<InboxConsumedEventEntity, InboxConsumedEventEntity.InboxConsumedEventId> {

    Optional<InboxConsumedEventEntity> findByMessageIdAndConsumerName(String messageId, String consumerName);

    @Modifying
    @Query(value = """
        INSERT INTO inbox_consumed_events (message_id, consumer_name, event_type, payload_hash, event_timestamp, consumed_at)
        SELECT :messageId, :consumerName, :eventType, :payloadHash, :eventTimestamp, clock_timestamp()
        WHERE clock_timestamp() - CAST(:eventTimestamp AS TIMESTAMPTZ) <= INTERVAL '7 days'
        ON CONFLICT (message_id, consumer_name) DO NOTHING
        """, nativeQuery = true)
    int insertIfAbsent(@Param("messageId") String messageId,
                       @Param("consumerName") String consumerName,
                       @Param("eventType") String eventType,
                       @Param("payloadHash") String payloadHash,
                       @Param("eventTimestamp") Instant eventTimestamp);
}

