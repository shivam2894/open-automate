package com.openautomate.exception;

public class SuiteExecutionConflictException extends RuntimeException {

    public SuiteExecutionConflictException(String message) {
        super(message);
    }

    public SuiteExecutionConflictException(String projectId, String suiteId, String activeExecutionId) {
        super(String.format("Suite '%s' in project '%s' is already currently executing (Execution ID: %s)", suiteId, projectId, activeExecutionId));
    }
}
