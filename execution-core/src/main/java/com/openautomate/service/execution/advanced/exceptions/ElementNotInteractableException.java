package com.openautomate.service.execution.advanced.exceptions;

/**
 * Thrown when an advanced element exists in the DOM but is not interactable
 * (e.g. disabled, readonly, obscured, or lacks contenteditable capability).
 */
public class ElementNotInteractableException extends AdvancedElementException {

    public ElementNotInteractableException(String message) {
        this(message, "[ELEMENT_NOT_INTERACTABLE]", null, null);
    }

    public ElementNotInteractableException(String message, String diagnosticCode) {
        this(message, diagnosticCode, null, null);
    }

    public ElementNotInteractableException(String message, String diagnosticCode, String expectedValue, String actualValue) {
        super(message, "ELEMENT_NOT_INTERACTABLE", diagnosticCode, expectedValue, actualValue);
    }

    public ElementNotInteractableException(String message, String diagnosticCode, String expectedValue, String actualValue, Throwable cause) {
        super(message, "ELEMENT_NOT_INTERACTABLE", diagnosticCode, expectedValue, actualValue, cause);
    }
}
