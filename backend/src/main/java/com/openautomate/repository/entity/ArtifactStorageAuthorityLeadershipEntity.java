package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "artifact_storage_authority_leadership")
public class ArtifactStorageAuthorityLeadershipEntity {

    @Id
    @Column(name = "singleton_id", nullable = false)
    private Integer singletonId = 1;

    @Column(name = "current_leader_instance_id", length = 64, nullable = false)
    private String currentLeaderInstanceId;

    @Column(name = "current_leadership_epoch", nullable = false)
    private long currentLeadershipEpoch = 1L;

    @Column(name = "lease_expires_at", nullable = false)
    private Instant leaseExpiresAt;

    @Column(name = "last_heartbeat_at", nullable = false)
    private Instant lastHeartbeatAt = Instant.now();

    @Column(name = "fencing_token_sequence", nullable = false)
    private long fencingTokenSequence = 1000L;

    public ArtifactStorageAuthorityLeadershipEntity() {
    }

    public Integer getSingletonId() {
        return singletonId;
    }

    public void setSingletonId(Integer singletonId) {
        this.singletonId = singletonId;
    }

    public String getCurrentLeaderInstanceId() {
        return currentLeaderInstanceId;
    }

    public void setCurrentLeaderInstanceId(String currentLeaderInstanceId) {
        this.currentLeaderInstanceId = currentLeaderInstanceId;
    }

    public long getCurrentLeadershipEpoch() {
        return currentLeadershipEpoch;
    }

    public void setCurrentLeadershipEpoch(long currentLeadershipEpoch) {
        this.currentLeadershipEpoch = currentLeadershipEpoch;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public void setLeaseExpiresAt(Instant leaseExpiresAt) {
        this.leaseExpiresAt = leaseExpiresAt;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(Instant lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public long getFencingTokenSequence() {
        return fencingTokenSequence;
    }

    public void setFencingTokenSequence(long fencingTokenSequence) {
        this.fencingTokenSequence = fencingTokenSequence;
    }
}

