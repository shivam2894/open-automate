package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "artifact_storage_coordination")
public class ArtifactStorageCoordinationEntity {

    @Id
    @Column(name = "storage_key", length = 1024, nullable = false)
    private String storageKey;

    @Column(name = "fencing_generation", nullable = false)
    private long fencingGeneration = 1L;

    @Column(name = "active_owner_type", length = 32)
    private String activeOwnerType;

    @Column(name = "active_owner_id")
    private UUID activeOwnerId;

    @Column(name = "leadership_epoch", nullable = false)
    private long leadershipEpoch = 1L;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public ArtifactStorageCoordinationEntity() {
    }

    public ArtifactStorageCoordinationEntity(String storageKey, long fencingGeneration, long leadershipEpoch) {
        this.storageKey = storageKey;
        this.fencingGeneration = fencingGeneration;
        this.leadershipEpoch = leadershipEpoch;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public long getFencingGeneration() {
        return fencingGeneration;
    }

    public void setFencingGeneration(long fencingGeneration) {
        this.fencingGeneration = fencingGeneration;
    }

    public String getActiveOwnerType() {
        return activeOwnerType;
    }

    public void setActiveOwnerType(String activeOwnerType) {
        this.activeOwnerType = activeOwnerType;
    }

    public UUID getActiveOwnerId() {
        return activeOwnerId;
    }

    public void setActiveOwnerId(UUID activeOwnerId) {
        this.activeOwnerId = activeOwnerId;
    }

    public long getLeadershipEpoch() {
        return leadershipEpoch;
    }

    public void setLeadershipEpoch(long leadershipEpoch) {
        this.leadershipEpoch = leadershipEpoch;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

