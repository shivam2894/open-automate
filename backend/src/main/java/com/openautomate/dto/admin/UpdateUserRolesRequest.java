package com.openautomate.dto.admin;

import com.openautomate.model.auth.PlatformRole;

import java.util.Set;

public class UpdateUserRolesRequest {

    private Set<PlatformRole> roles;
    private Boolean admin;

    public UpdateUserRolesRequest() {}

    public UpdateUserRolesRequest(Set<PlatformRole> roles) {
        this.roles = roles;
    }

    public UpdateUserRolesRequest(boolean admin) {
        this.admin = admin;
    }

    public Set<PlatformRole> getRoles() {
        return roles;
    }

    public void setRoles(Set<PlatformRole> roles) {
        this.roles = roles;
    }

    public Boolean getAdmin() {
        return admin;
    }

    public void setAdmin(Boolean admin) {
        this.admin = admin;
    }
}
