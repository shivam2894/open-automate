package com.openautomate.exception;

public class TestCaseConflictException extends RuntimeException {

    public TestCaseConflictException(String message) {
        super(message);
    }

    public TestCaseConflictException(String projectId, String name, boolean duplicateName) {
        super(String.format("A test case with name '%s' already exists in project '%s'", name, projectId));
    }
}
