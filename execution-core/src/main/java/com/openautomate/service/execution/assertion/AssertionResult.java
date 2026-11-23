package com.openautomate.service.execution.assertion;

/**
 * Encapsulates the outcome of an assertion evaluation with typed diagnostics.
 */
public class AssertionResult {

    private final boolean passed;
    private final String diagnosticCode;
    private final Object expectedValue;
    private final Object actualValue;
    private final String comparisonMode;
    private final String failureMessage;
    private final String evaluatedParamKey;

    public AssertionResult(boolean passed, String diagnosticCode, Object expectedValue,
                           Object actualValue, String comparisonMode, String failureMessage) {
        this(passed, diagnosticCode, expectedValue, actualValue, comparisonMode, failureMessage, null);
    }

    public AssertionResult(boolean passed, String diagnosticCode, Object expectedValue,
                           Object actualValue, String comparisonMode, String failureMessage,
                           String evaluatedParamKey) {
        this.passed = passed;
        this.diagnosticCode = diagnosticCode;
        this.expectedValue = expectedValue;
        this.actualValue = actualValue;
        this.comparisonMode = comparisonMode;
        this.failureMessage = failureMessage;
        this.evaluatedParamKey = evaluatedParamKey;
    }

    public static AssertionResult pass() {
        return new AssertionResult(true, null, null, null, null, null, null);
    }

    public static AssertionResult fail(String diagnosticCode, Object expectedValue, Object actualValue,
                                       String comparisonMode, String failureMessage) {
        return new AssertionResult(false, diagnosticCode, expectedValue, actualValue, comparisonMode, failureMessage, null);
    }

    public static AssertionResult fail(String diagnosticCode, Object expectedValue, Object actualValue,
                                       String comparisonMode, String failureMessage, String evaluatedParamKey) {
        return new AssertionResult(false, diagnosticCode, expectedValue, actualValue, comparisonMode, failureMessage, evaluatedParamKey);
    }

    public boolean isPassed() {
        return passed;
    }

    public String getDiagnosticCode() {
        return diagnosticCode;
    }

    public Object getExpectedValue() {
        return expectedValue;
    }

    public Object getActualValue() {
        return actualValue;
    }

    public String getComparisonMode() {
        return comparisonMode;
    }

    public String getFailureMessage() {
        return failureMessage;
    }

    public String getEvaluatedParamKey() {
        return evaluatedParamKey;
    }
}
