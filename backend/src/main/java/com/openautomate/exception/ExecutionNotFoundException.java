package com.openautomate.exception;

/**
 * Thrown when an execution ID is not found in the project's execution history.
 */
public class ExecutionNotFoundException extends RuntimeException {

    private final String projectId;
    private final String executionId;

    public ExecutionNotFoundException(String projectId, String executionId) {
        super(String.format("Execution '%s' not found in project '%s'", executionId, projectId));
        this.projectId = projectId;
        this.executionId = executionId;
    }

    public ExecutionNotFoundException(String executionId) {
        super(String.format("Execution '%s' not found", executionId));
        this.projectId = null;
        this.executionId = executionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public String getExecutionId() {
        return executionId;
    }
}
