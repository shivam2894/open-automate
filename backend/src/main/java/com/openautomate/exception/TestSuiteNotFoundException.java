package com.openautomate.exception;

public class TestSuiteNotFoundException extends RuntimeException {

    public TestSuiteNotFoundException(String message) {
        super(message);
    }

    public TestSuiteNotFoundException(String projectId, String suiteId) {
        super(String.format("Test suite '%s' was not found in project '%s'", suiteId, projectId));
    }
}
