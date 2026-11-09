package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "inbox_consumed_events")
@IdClass(InboxConsumedEventEntity.InboxConsumedEventId.class)
public class InboxConsumedEventEntity {

    @Id
    @Column(name = "message_id", length = 128, nullable = false)
    private String messageId;

    @Id
    @Column(name = "consumer_name", length = 128, nullable = false)
    private String consumerName;

    @Column(name = "event_type", length = 64, nullable = false)
    private String eventType;

    @Column(name = "payload_hash", length = 64)
    private String payloadHash;

    @Column(name = "event_timestamp", nullable = false)
    private Instant eventTimestamp = Instant.now();

    @Column(name = "consumed_at", nullable = false)
    private Instant consumedAt = Instant.now();

    public InboxConsumedEventEntity() {
    }

    public InboxConsumedEventEntity(String messageId, String consumerName, String eventType, String payloadHash, Instant eventTimestamp) {
        this.messageId = messageId;
        this.consumerName = consumerName;
        this.eventType = eventType;
        this.payloadHash = payloadHash;
        this.eventTimestamp = eventTimestamp != null ? eventTimestamp : Instant.now();
        this.consumedAt = Instant.now();
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public String getConsumerName() {
        return consumerName;
    }

    public void setConsumerName(String consumerName) {
        this.consumerName = consumerName;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public void setPayloadHash(String payloadHash) {
        this.payloadHash = payloadHash;
    }

    public Instant getEventTimestamp() {
        return eventTimestamp;
    }

    public void setEventTimestamp(Instant eventTimestamp) {
        this.eventTimestamp = eventTimestamp;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public void setConsumedAt(Instant consumedAt) {
        this.consumedAt = consumedAt;
    }

    public static class InboxConsumedEventId implements Serializable {
        private String messageId;
        private String consumerName;

        public InboxConsumedEventId() {
        }

        public InboxConsumedEventId(String messageId, String consumerName) {
            this.messageId = messageId;
            this.consumerName = consumerName;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            InboxConsumedEventId that = (InboxConsumedEventId) o;
            return Objects.equals(messageId, that.messageId) && Objects.equals(consumerName, that.consumerName);
        }

        @Override
        public int hashCode() {
            return Objects.hash(messageId, consumerName);
        }
    }
}

