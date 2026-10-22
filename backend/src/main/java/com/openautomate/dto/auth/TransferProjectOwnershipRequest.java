package com.openautomate.dto.auth;

import java.util.UUID;

public class TransferProjectOwnershipRequest {

    private UUID newOwnerUserId;
    private String newOwnerEmail;

    public TransferProjectOwnershipRequest() {}

    public TransferProjectOwnershipRequest(UUID newOwnerUserId) {
        this.newOwnerUserId = newOwnerUserId;
    }

    public TransferProjectOwnershipRequest(String newOwnerEmail) {
        this.newOwnerEmail = newOwnerEmail;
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
}
