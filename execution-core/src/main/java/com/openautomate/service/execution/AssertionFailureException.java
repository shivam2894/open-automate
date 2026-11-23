package com.openautomate.service.execution;

/**
 * Thrown when an explicit test step assertion fails (e.g. text does not match, element not visible).
 * Results in a FAILED step rather than an ERROR.
 */
public class AssertionFailureException extends RuntimeException {

    private final String expectedValue;
    private final String actualValue;
    private final String diagnosticCode;
    private final String comparisonMode;

    public AssertionFailureException(String message) {
        this(message, null, null, null, null);
    }

    public AssertionFailureException(String message, String expectedValue, String actualValue) {
        this(message, expectedValue, actualValue, null, null);
    }

    public AssertionFailureException(String message, String expectedValue, String actualValue, String diagnosticCode, String comparisonMode) {
        super(message);
        this.expectedValue = expectedValue;
        this.actualValue = actualValue;
        this.diagnosticCode = diagnosticCode;
        this.comparisonMode = comparisonMode;
    }

    public String getExpectedValue() {
        return expectedValue;
    }

    public String getActualValue() {
        return actualValue;
    }

    public String getDiagnosticCode() {
        return diagnosticCode;
    }

    public String getComparisonMode() {
        return comparisonMode;
    }
}
