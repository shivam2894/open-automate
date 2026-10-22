package com.openautomate.exception;

public class TestObjectNotFoundException extends OpenAutomateException {

    public TestObjectNotFoundException(String id) {
        super("Test object not found with ID: " + id);
    }
}
