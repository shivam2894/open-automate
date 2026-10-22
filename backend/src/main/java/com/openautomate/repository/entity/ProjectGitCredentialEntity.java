package com.openautomate.repository.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "project_git_credentials")
public class ProjectGitCredentialEntity {

    @Id
    @Column(name = "project_id", length = 64, nullable = false)
    private String projectId;

    @Column(name = "auth_type", length = 32, nullable = false)
    private String authType = "TOKEN";

    @Column(name = "encrypted_username", length = 1024)
    private String encryptedUsername;

    @Column(name = "encrypted_token", nullable = false, columnDefinition = "TEXT")
    private String encryptedToken;

    @Column(name = "username_preview", length = 64)
    private String usernamePreview;

    @Column(name = "token_preview", length = 32)
    private String tokenPreview;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public ProjectGitCredentialEntity() {
    }

    public ProjectGitCredentialEntity(String projectId, String authType, String encryptedUsername,
                                      String encryptedToken, String usernamePreview, String tokenPreview,
                                      Instant createdAt, Instant updatedAt) {
        this.projectId = projectId;
        this.authType = authType;
        this.encryptedUsername = encryptedUsername;
        this.encryptedToken = encryptedToken;
        this.usernamePreview = usernamePreview;
        this.tokenPreview = tokenPreview;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getAuthType() {
        return authType;
    }

    public void setAuthType(String authType) {
        this.authType = authType;
    }

    public String getEncryptedUsername() {
        return encryptedUsername;
    }

    public void setEncryptedUsername(String encryptedUsername) {
        this.encryptedUsername = encryptedUsername;
    }

    public String getEncryptedToken() {
        return encryptedToken;
    }

    public void setEncryptedToken(String encryptedToken) {
        this.encryptedToken = encryptedToken;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
