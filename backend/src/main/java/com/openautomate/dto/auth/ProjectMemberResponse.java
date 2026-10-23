package com.openautomate.dto.auth;

import com.openautomate.model.auth.ProjectRole;

import java.time.Instant;
import java.util.UUID;

public class ProjectMemberResponse {
    private UUID id;
    private String projectId;
    private UUID userId;
    private String email;
    private String fullName;
    private ProjectRole role;
    private boolean isOwner;
    private Instant createdAt;

    public ProjectMemberResponse() {}

    public ProjectMemberResponse(UUID id, String projectId, UUID userId, String email, String fullName, ProjectRole role, boolean isOwner, Instant createdAt) {
        this.id = id;
        this.projectId = projectId;
        this.userId = userId;
        this.email = email;
        this.fullName = fullName;
        this.role = role;
        this.isOwner = isOwner;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getMembershipId() { return id; }
    public void setMembershipId(UUID membershipId) { this.id = membershipId; }

    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public ProjectRole getRole() { return role; }
    public void setRole(ProjectRole role) { this.role = role; }

    public boolean isOwner() { return isOwner; }
    public void setOwner(boolean owner) { isOwner = owner; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
