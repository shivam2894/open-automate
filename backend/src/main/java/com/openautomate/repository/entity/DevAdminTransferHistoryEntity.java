package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dev_admin_transfer_history")
public class DevAdminTransferHistoryEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "prior_dev_admin_id", nullable = false)
    private UUID priorDevAdminId;

    @Column(name = "new_dev_admin_id", nullable = false)
    private UUID newDevAdminId;

    @Column(name = "initiated_by")
    private UUID initiatedBy;

    @Column(name = "operator_id", length = 128)
    private String operatorId;

    @Column(name = "transfer_type", length = 32, nullable = false)
    private String transferType = "USER_INITIATED";

    @Column(name = "reason", columnDefinition = "TEXT", nullable = false)
    private String reason;

    @Column(name = "client_ip", length = 45)
    private String clientIp;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public DevAdminTransferHistoryEntity() {
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getPriorDevAdminId() {
        return priorDevAdminId;
    }

    public void setPriorDevAdminId(UUID priorDevAdminId) {
        this.priorDevAdminId = priorDevAdminId;
    }

    public UUID getNewDevAdminId() {
        return newDevAdminId;
    }

    public void setNewDevAdminId(UUID newDevAdminId) {
        this.newDevAdminId = newDevAdminId;
    }

    public UUID getInitiatedBy() {
        return initiatedBy;
    }

    public void setInitiatedBy(UUID initiatedBy) {
        this.initiatedBy = initiatedBy;
    }

    public String getOperatorId() {
        return operatorId;
    }

    public void setOperatorId(String operatorId) {
        this.operatorId = operatorId;
    }

    public String getTransferType() {
        return transferType;
    }

    public void setTransferType(String transferType) {
        this.transferType = transferType;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getClientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}

