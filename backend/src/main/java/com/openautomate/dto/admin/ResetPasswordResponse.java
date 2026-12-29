package com.openautomate.dto.admin;

import java.util.UUID;

public class ResetPasswordResponse {

    private UUID userId;
    private String email;
    private String temporaryPassword;
    private boolean emailSent;
    private String emailStatusMessage;

    public ResetPasswordResponse() {}

    public ResetPasswordResponse(UUID userId, String email, String temporaryPassword) {
        this(userId, email, temporaryPassword, false, null);
    }

    public ResetPasswordResponse(UUID userId, String email, String temporaryPassword, boolean emailSent, String emailStatusMessage) {
        this.userId = userId;
        this.email = email;
        this.temporaryPassword = temporaryPassword;
        this.emailSent = emailSent;
        this.emailStatusMessage = emailStatusMessage;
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

    public boolean isEmailSent() {
        return emailSent;
    }

    public void setEmailSent(boolean emailSent) {
        this.emailSent = emailSent;
    }

    public String getEmailStatusMessage() {
        return emailStatusMessage;
    }

    public void setEmailStatusMessage(String emailStatusMessage) {
        this.emailStatusMessage = emailStatusMessage;
    }
}
