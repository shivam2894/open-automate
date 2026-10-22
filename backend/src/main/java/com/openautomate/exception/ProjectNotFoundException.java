package com.openautomate.exception;

public class ProjectNotFoundException extends OpenAutomateException {

    public ProjectNotFoundException(String id) {
        super("Project not found with ID: " + id);
    }
}
