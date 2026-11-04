package com.openautomate.service.execution;

/**
 * Thrown when an explicit test step assertion fails (e.g. text does not match, element not visible).
 * Results in a FAILED step rather than an ERROR.
 */
public class AssertionFailureException extends RuntimeException {

    private final String expectedValue;
    private final String actualValue;

    public AssertionFailureException(String message) {
        super(message);
        this.expectedValue = null;
        this.actualValue = null;
    }

    public AssertionFailureException(String message, String expectedValue, String actualValue) {
        super(message);
        this.expectedValue = expectedValue;
        this.actualValue = actualValue;
    }

    public String getExpectedValue() {
        return expectedValue;
    }

    public String getActualValue() {
        return actualValue;
    }
}
