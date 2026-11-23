package com.openautomate.service.execution.advanced.exceptions;

/**
 * Base abstract exception for all Phase 9 advanced element interaction failures.
 * Encapsulates structured category, diagnostic code, expected value, and actual value
 * without leaking sensitive parameter values or unbounded DOM trees.
 */
public abstract class AdvancedElementException extends RuntimeException {

    private final String errorCategory;
    private final String diagnosticCode;
    private final String expectedValue;
    private final String actualValue;

    public AdvancedElementException(String message, String errorCategory, String diagnosticCode,
                                    String expectedValue, String actualValue) {
        super(formatMessage(message, diagnosticCode));
        this.errorCategory = errorCategory != null ? errorCategory : "ADVANCED_ELEMENT_ERROR";
        this.diagnosticCode = diagnosticCode != null ? diagnosticCode : "[ADVANCED_ELEMENT_ERROR]";
        this.expectedValue = expectedValue;
        this.actualValue = actualValue;
    }

    public AdvancedElementException(String message, String errorCategory, String diagnosticCode,
                                    String expectedValue, String actualValue, Throwable cause) {
        super(formatMessage(message, diagnosticCode), cause);
        this.errorCategory = errorCategory != null ? errorCategory : "ADVANCED_ELEMENT_ERROR";
        this.diagnosticCode = diagnosticCode != null ? diagnosticCode : "[ADVANCED_ELEMENT_ERROR]";
        this.expectedValue = expectedValue;
        this.actualValue = actualValue;
    }

    private static String formatMessage(String message, String diagnosticCode) {
        if (diagnosticCode != null && !diagnosticCode.isBlank() && (message == null || !message.contains(diagnosticCode))) {
            return diagnosticCode + " " + (message != null ? message : "");
        }
        return message;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public String getDiagnosticCode() {
        return diagnosticCode;
    }

    public String getExpectedValue() {
        return expectedValue;
    }

    public String getActualValue() {
        return actualValue;
    }
}
