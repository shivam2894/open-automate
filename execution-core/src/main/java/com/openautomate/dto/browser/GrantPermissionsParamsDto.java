package com.openautomate.dto.browser;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Canonical parameter DTO for GRANT_PERMISSIONS actions in Phase 10.
 * Supports context-wide or origin-scoped permission grants.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class GrantPermissionsParamsDto {

    private List<String> permissions = new ArrayList<>();
    private String origin;

    public GrantPermissionsParamsDto() {
    }

    public GrantPermissionsParamsDto(List<String> permissions, String origin) {
        if (permissions != null) {
            this.permissions = new ArrayList<>(permissions);
        }
        this.origin = origin;
    }

    public List<String> getPermissions() {
        return permissions != null ? permissions : Collections.emptyList();
    }

    public void setPermissions(List<String> permissions) {
        this.permissions = permissions != null ? new ArrayList<>(permissions) : new ArrayList<>();
    }

    public String getOrigin() {
        return origin;
    }

    public void setOrigin(String origin) {
        this.origin = origin;
    }
}
