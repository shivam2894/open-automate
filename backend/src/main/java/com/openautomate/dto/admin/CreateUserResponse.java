package com.openautomate.dto.admin;

public class CreateUserResponse {

    private AdminUserResponse user;
    private String temporaryPassword;

    public CreateUserResponse() {}

    public CreateUserResponse(AdminUserResponse user, String temporaryPassword) {
        this.user = user;
        this.temporaryPassword = temporaryPassword;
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
}
