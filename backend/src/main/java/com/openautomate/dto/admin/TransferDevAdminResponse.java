package com.openautomate.dto.admin;

import java.time.Instant;
import java.util.UUID;

public class TransferDevAdminResponse {

    private UUID priorDevAdminId;
    private UUID newDevAdminId;
    private String message;
    private Instant transferredAt;

    public TransferDevAdminResponse() {
    }

    public TransferDevAdminResponse(UUID priorDevAdminId, UUID newDevAdminId, String message, Instant transferredAt) {
        this.priorDevAdminId = priorDevAdminId;
        this.newDevAdminId = newDevAdminId;
        this.message = message;
        this.transferredAt = transferredAt;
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

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Instant getTransferredAt() {
        return transferredAt;
    }

    public void setTransferredAt(Instant transferredAt) {
        this.transferredAt = transferredAt;
    }
}
