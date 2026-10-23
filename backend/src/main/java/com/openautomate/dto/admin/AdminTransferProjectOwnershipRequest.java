package com.openautomate.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public class AdminTransferProjectOwnershipRequest {

    private UUID newOwnerUserId;
    private String newOwnerEmail;

    @NotBlank(message = "Reason for administrative ownership override is required")
    @Size(max = 500, message = "Reason cannot exceed 500 characters")
    private String reason;

    public AdminTransferProjectOwnershipRequest() {
    }

    public AdminTransferProjectOwnershipRequest(UUID newOwnerUserId, String newOwnerEmail, String reason) {
        this.newOwnerUserId = newOwnerUserId;
        this.newOwnerEmail = newOwnerEmail;
        this.reason = reason;
    }

    public UUID getNewOwnerUserId() {
        return newOwnerUserId;
    }

    public void setNewOwnerUserId(UUID newOwnerUserId) {
        this.newOwnerUserId = newOwnerUserId;
    }

    public String getNewOwnerEmail() {
        return newOwnerEmail;
    }

    public void setNewOwnerEmail(String newOwnerEmail) {
        this.newOwnerEmail = newOwnerEmail;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
