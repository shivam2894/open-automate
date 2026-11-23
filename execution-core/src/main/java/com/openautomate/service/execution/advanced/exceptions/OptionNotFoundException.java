package com.openautomate.service.execution.advanced.exceptions;

/**
 * Thrown when a target option cannot be located in an open combobox, listbox, or custom dropdown.
 */
public class OptionNotFoundException extends AdvancedElementException {

    public OptionNotFoundException(String message) {
        this(message, "[OPTION_NOT_FOUND]", null, null);
    }

    public OptionNotFoundException(String message, String diagnosticCode) {
        this(message, diagnosticCode, null, null);
    }

    public OptionNotFoundException(String message, String diagnosticCode, String expectedValue, String actualValue) {
        super(message, "OPTION_NOT_FOUND", diagnosticCode, expectedValue, actualValue);
    }

    public OptionNotFoundException(String message, String diagnosticCode, String expectedValue, String actualValue, Throwable cause) {
        super(message, "OPTION_NOT_FOUND", diagnosticCode, expectedValue, actualValue, cause);
    }
}
