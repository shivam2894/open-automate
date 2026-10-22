package com.openautomate.model;

public enum ProjectType {
    WEB("Web UI Test Automation");

    private final String displayName;

    ProjectType(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
