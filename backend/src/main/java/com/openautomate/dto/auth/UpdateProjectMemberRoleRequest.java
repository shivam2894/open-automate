package com.openautomate.dto.auth;

import com.openautomate.model.auth.ProjectRole;
import jakarta.validation.constraints.NotNull;

public class UpdateProjectMemberRoleRequest {

    @NotNull(message = "Project role is required")
    private ProjectRole role;

    public UpdateProjectMemberRoleRequest() {}

    public UpdateProjectMemberRoleRequest(ProjectRole role) {
        this.role = role;
    }

    public ProjectRole getRole() {
        return role;
    }

    public void setRole(ProjectRole role) {
        this.role = role;
    }
}
