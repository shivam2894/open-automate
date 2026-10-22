package com.openautomate.dto.git;

import jakarta.validation.constraints.NotBlank;

public class SaveGitCredentialsRequest {

    private String authType = "TOKEN";
    private String username;

    @NotBlank(message = "Token/password cannot be blank")
    private String token;

    public SaveGitCredentialsRequest() {
    }

    public SaveGitCredentialsRequest(String authType, String username, String token) {
        this.authType = authType != null ? authType : "TOKEN";
        this.username = username;
        this.token = token;
    }

    public String getAuthType() {
        return authType;
    }

    public void setAuthType(String authType) {
        this.authType = authType;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    @Override
    public String toString() {
        return "SaveGitCredentialsRequest{" +
                "authType='" + authType + '\'' +
                ", username='" + username + '\'' +
                ", token='[REDACTED]'" +
                '}';
    }
}
