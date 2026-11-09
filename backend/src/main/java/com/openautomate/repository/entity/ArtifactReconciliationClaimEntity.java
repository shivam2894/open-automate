package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "artifact_reconciliation_claims")
public class ArtifactReconciliationClaimEntity {

    @Id
    @Column(name = "storage_key", length = 1024, nullable = false)
    private String storageKey;

    @Column(name = "claim_id", nullable = false)
    private UUID claimId = UUID.randomUUID();

    @Column(name = "reconciler_node_id", length = 64, nullable = false)
    private String reconcilerNodeId;

    @Column(name = "status", length = 32, nullable = false)
    private String status = "CLAIMED";

    @Column(name = "claimed_at", nullable = false)
    private Instant claimedAt = Instant.now();

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    public ArtifactReconciliationClaimEntity() {
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public UUID getClaimId() {
        return claimId;
    }

    public void setClaimId(UUID claimId) {
        this.claimId = claimId;
    }

    public String getReconcilerNodeId() {
        return reconcilerNodeId;
    }

    public void setReconcilerNodeId(String reconcilerNodeId) {
        this.reconcilerNodeId = reconcilerNodeId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getClaimedAt() {
        return claimedAt;
    }

    public void setClaimedAt(Instant claimedAt) {
        this.claimedAt = claimedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}

