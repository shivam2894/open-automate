package com.openautomate.dto;

import java.util.List;

public class WorkspaceConfigResponse {

    private String defaultLocation;
    private List<String> allowedLocations;

    public WorkspaceConfigResponse() {
    }

    public WorkspaceConfigResponse(String defaultLocation, List<String> allowedLocations) {
        this.defaultLocation = defaultLocation;
        this.allowedLocations = allowedLocations;
    }

    public String getDefaultLocation() {
        return defaultLocation;
    }

    public void setDefaultLocation(String defaultLocation) {
        this.defaultLocation = defaultLocation;
    }

    public List<String> getAllowedLocations() {
        return allowedLocations;
    }

    public void setAllowedLocations(List<String> allowedLocations) {
        this.allowedLocations = allowedLocations;
    }
}
