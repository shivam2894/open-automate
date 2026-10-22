package com.openautomate.dto.git;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitCredentialsPreviewResponse {

    private boolean hasSavedCredentials;
    private String authType;
    private String usernamePreview;
    private String tokenPreview;

    public GitCredentialsPreviewResponse() {
    }

    public GitCredentialsPreviewResponse(boolean hasSavedCredentials, String authType, String usernamePreview, String tokenPreview) {
        this.hasSavedCredentials = hasSavedCredentials;
        this.authType = authType;
        this.usernamePreview = usernamePreview;
        this.tokenPreview = tokenPreview;
    }

    public static GitCredentialsPreviewResponse none() {
        return new GitCredentialsPreviewResponse(false, null, null, null);
    }

    public boolean isHasSavedCredentials() {
        return hasSavedCredentials;
    }

    public void setHasSavedCredentials(boolean hasSavedCredentials) {
        this.hasSavedCredentials = hasSavedCredentials;
    }

    public String getAuthType() {
        return authType;
    }

    public void setAuthType(String authType) {
        this.authType = authType;
    }

    public String getUsernamePreview() {
        return usernamePreview;
    }

    public void setUsernamePreview(String usernamePreview) {
        this.usernamePreview = usernamePreview;
    }

    public String getTokenPreview() {
        return tokenPreview;
    }

    public void setTokenPreview(String tokenPreview) {
        this.tokenPreview = tokenPreview;
    }
}
