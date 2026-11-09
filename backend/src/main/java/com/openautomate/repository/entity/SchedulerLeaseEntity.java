package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "scheduler_leases")
public class SchedulerLeaseEntity {

    @Id
    @Column(name = "name", length = 64, nullable = false)
    private String name;

    @Column(name = "owner_node_id", length = 64, nullable = false)
    private String ownerNodeId;

    @Column(name = "acquired_at", nullable = false)
    private Instant acquiredAt = Instant.now();

    @Column(name = "renewed_at", nullable = false)
    private Instant renewedAt = Instant.now();

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    public SchedulerLeaseEntity() {
    }

    public SchedulerLeaseEntity(String name, String ownerNodeId, Instant expiresAt) {
        this.name = name;
        this.ownerNodeId = ownerNodeId;
        this.acquiredAt = Instant.now();
        this.renewedAt = Instant.now();
        this.expiresAt = expiresAt;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getOwnerNodeId() {
        return ownerNodeId;
    }

    public void setOwnerNodeId(String ownerNodeId) {
        this.ownerNodeId = ownerNodeId;
    }

    public Instant getAcquiredAt() {
        return acquiredAt;
    }

    public void setAcquiredAt(Instant acquiredAt) {
        this.acquiredAt = acquiredAt;
    }

    public Instant getRenewedAt() {
        return renewedAt;
    }

    public void setRenewedAt(Instant renewedAt) {
        this.renewedAt = renewedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }
}

