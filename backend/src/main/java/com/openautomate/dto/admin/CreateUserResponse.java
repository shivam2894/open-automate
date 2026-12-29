package com.openautomate.dto.admin;

public class CreateUserResponse {

    private AdminUserResponse user;
    private String temporaryPassword;
    private boolean emailSent;
    private String emailStatusMessage;

    public CreateUserResponse() {}

    public CreateUserResponse(AdminUserResponse user, String temporaryPassword) {
        this(user, temporaryPassword, false, null);
    }

    public CreateUserResponse(AdminUserResponse user, String temporaryPassword, boolean emailSent, String emailStatusMessage) {
        this.user = user;
        this.temporaryPassword = temporaryPassword;
        this.emailSent = emailSent;
        this.emailStatusMessage = emailStatusMessage;
    }

    public AdminUserResponse getUser() {
        return user;
    }

    public void setUser(AdminUserResponse user) {
        this.user = user;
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
