package com.openautomate.dto.admin;

import java.util.UUID;

public class ResetPasswordResponse {

    private UUID userId;
    private String email;
    private String temporaryPassword;

    public ResetPasswordResponse() {}

    public ResetPasswordResponse(UUID userId, String email, String temporaryPassword) {
        this.userId = userId;
        this.email = email;
        this.temporaryPassword = temporaryPassword;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getTemporaryPassword() {
        return temporaryPassword;
    }

    public void setTemporaryPassword(String temporaryPassword) {
        this.temporaryPassword = temporaryPassword;
    }
}
