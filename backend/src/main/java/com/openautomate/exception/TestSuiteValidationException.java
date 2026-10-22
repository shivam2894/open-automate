package com.openautomate.exception;

public class TestSuiteValidationException extends RuntimeException {

    public TestSuiteValidationException(String message) {
        super(message);
    }

    public TestSuiteValidationException(String message, Throwable cause) {
        super(message, cause);
    }
}
