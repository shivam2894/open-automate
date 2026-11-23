package com.openautomate.service.execution.advanced.exceptions;

/**
 * Thrown when an element resides inside a closed ShadowRoot (mode: 'closed')
 * which cannot be inspected or pierced by automation drivers per W3C web standards.
 */
public class ClosedShadowRootException extends AdvancedElementException {

    public ClosedShadowRootException(String message) {
        this(message, "[CLOSED_SHADOW_ROOT_NOT_ACCESSIBLE]", null, null);
    }

    public ClosedShadowRootException(String message, String diagnosticCode) {
        this(message, diagnosticCode, null, null);
    }

    public ClosedShadowRootException(String message, String diagnosticCode, String expectedValue, String actualValue) {
        super(message, "CLOSED_SHADOW_ROOT_NOT_ACCESSIBLE", diagnosticCode, expectedValue, actualValue);
    }

    public ClosedShadowRootException(String message, String diagnosticCode, String expectedValue, String actualValue, Throwable cause) {
        super(message, "CLOSED_SHADOW_ROOT_NOT_ACCESSIBLE", diagnosticCode, expectedValue, actualValue, cause);
    }
}
