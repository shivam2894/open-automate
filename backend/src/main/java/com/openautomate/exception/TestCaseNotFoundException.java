package com.openautomate.exception;

public class TestCaseNotFoundException extends RuntimeException {

    public TestCaseNotFoundException(String message) {
        super(message);
    }

    public TestCaseNotFoundException(String projectId, String testCaseId) {
        super(String.format("Test case '%s' was not found in project '%s'", testCaseId, projectId));
    }
}
