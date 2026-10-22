package com.openautomate.exception;

public class TestSuiteConflictException extends RuntimeException {

    public TestSuiteConflictException(String message) {
        super(message);
    }

    public TestSuiteConflictException(String projectId, String name, boolean isNameConflict) {
        super(isNameConflict
                ? String.format("A test suite with name '%s' already exists in project '%s'", name, projectId)
                : String.format("A test suite with ID '%s' already exists in project '%s'", name, projectId));
    }
}
