package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dlq_archive_records")
public class DlqArchiveRecordEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "original_message_id", length = 128, nullable = false, unique = true)
    private String originalMessageId;

    @Column(name = "exchange_name", length = 128, nullable = false)
    private String exchangeName;

    @Column(name = "routing_key", length = 128, nullable = false)
    private String routingKey;

    @Column(name = "failure_reason", columnDefinition = "TEXT", nullable = false)
    private String failureReason;

    @Column(name = "encrypted_payload_storage_path", length = 1024, nullable = false)
    private String encryptedPayloadStoragePath;

    @Column(name = "payload_sha256", length = 64, nullable = false)
    private String payloadSha256;

    @Column(name = "status", length = 32, nullable = false)
    private String status = "ARCHIVED";

    @Column(name = "replayed_at")
    private Instant replayedAt;

    @Column(name = "replayed_as_message_id")
    private UUID replayedAsMessageId;

    @Column(name = "replayed_by")
    private UUID replayedBy;

    @Column(name = "replay_reason", columnDefinition = "TEXT")
    private String replayReason;

    @Column(name = "discarded_at")
    private Instant discardedAt;

    @Column(name = "discarded_by")
    private UUID discardedBy;

    @Column(name = "discard_reason", columnDefinition = "TEXT")
    private String discardReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public DlqArchiveRecordEntity() {
    }

    public DlqArchiveRecordEntity(String originalMessageId, String exchangeName, String routingKey,
                                 String failureReason, String encryptedPayloadStoragePath, String payloadSha256) {
        this.id = UUID.randomUUID();
        this.originalMessageId = originalMessageId;
        this.exchangeName = exchangeName;
        this.routingKey = routingKey;
        this.failureReason = failureReason;
        this.encryptedPayloadStoragePath = encryptedPayloadStoragePath;
        this.payloadSha256 = payloadSha256;
        this.status = "ARCHIVED";
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getOriginalMessageId() {
        return originalMessageId;
    }

    public void setOriginalMessageId(String originalMessageId) {
        this.originalMessageId = originalMessageId;
    }

    public String getExchangeName() {
        return exchangeName;
    }

    public void setExchangeName(String exchangeName) {
        this.exchangeName = exchangeName;
    }

    public String getRoutingKey() {
        return routingKey;
    }

    public void setRoutingKey(String routingKey) {
        this.routingKey = routingKey;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
    }

    public String getEncryptedPayloadStoragePath() {
        return encryptedPayloadStoragePath;
    }

    public void setEncryptedPayloadStoragePath(String encryptedPayloadStoragePath) {
        this.encryptedPayloadStoragePath = encryptedPayloadStoragePath;
    }

    public String getPayloadSha256() {
        return payloadSha256;
    }

    public void setPayloadSha256(String payloadSha256) {
        this.payloadSha256 = payloadSha256;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getReplayedAt() {
        return replayedAt;
    }

    public void setReplayedAt(Instant replayedAt) {
        this.replayedAt = replayedAt;
    }

    public UUID getReplayedAsMessageId() {
        return replayedAsMessageId;
    }

    public void setReplayedAsMessageId(UUID replayedAsMessageId) {
        this.replayedAsMessageId = replayedAsMessageId;
    }

    public UUID getReplayedBy() {
        return replayedBy;
    }

    public void setReplayedBy(UUID replayedBy) {
        this.replayedBy = replayedBy;
    }

    public String getReplayReason() {
        return replayReason;
    }

    public void setReplayReason(String replayReason) {
        this.replayReason = replayReason;
    }

    public Instant getDiscardedAt() {
        return discardedAt;
    }

    public void setDiscardedAt(Instant discardedAt) {
        this.discardedAt = discardedAt;
    }

    public UUID getDiscardedBy() {
        return discardedBy;
    }

    public void setDiscardedBy(UUID discardedBy) {
        this.discardedBy = discardedBy;
    }

    public String getDiscardReason() {
        return discardReason;
    }

    public void setDiscardReason(String discardReason) {
        this.discardReason = discardReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}

