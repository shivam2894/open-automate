package com.openautomate.exception;

public class WebSpySessionNotFoundException extends RuntimeException {

    private final String projectId;
    private final String sessionId;

    public WebSpySessionNotFoundException(String projectId, String sessionId) {
        super(String.format("Web Spy session '%s' not found in project '%s'", sessionId, projectId));
        this.projectId = projectId;
        this.sessionId = sessionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public String getSessionId() {
        return sessionId;
    }
}
