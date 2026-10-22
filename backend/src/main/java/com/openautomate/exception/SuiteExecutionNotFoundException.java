package com.openautomate.exception;

public class SuiteExecutionNotFoundException extends RuntimeException {

    public SuiteExecutionNotFoundException(String message) {
        super(message);
    }

    public SuiteExecutionNotFoundException(String projectId, String executionId) {
        super(String.format("Suite execution '%s' was not found in project '%s'", executionId, projectId));
    }
}
