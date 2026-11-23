package com.openautomate.service.execution.advanced.exceptions;

/**
 * Thrown when calendar traversal fails (e.g. target date month/year unreachable
 * or month navigation click budget exhausted).
 */
public class CalendarTraversalException extends AdvancedElementException {

    public CalendarTraversalException(String message) {
        this(message, "[CALENDAR_TRAVERSAL_FAILED]", null, null);
    }

    public CalendarTraversalException(String message, String diagnosticCode) {
        this(message, diagnosticCode, null, null);
    }

    public CalendarTraversalException(String message, String diagnosticCode, String expectedValue, String actualValue) {
        super(message, "CALENDAR_TRAVERSAL_FAILED", diagnosticCode, expectedValue, actualValue);
    }

    public CalendarTraversalException(String message, String diagnosticCode, String expectedValue, String actualValue, Throwable cause) {
        super(message, "CALENDAR_TRAVERSAL_FAILED", diagnosticCode, expectedValue, actualValue, cause);
    }
}
