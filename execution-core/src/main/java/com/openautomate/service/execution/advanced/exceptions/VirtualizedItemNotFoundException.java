package com.openautomate.service.execution.advanced.exceptions;

/**
 * Thrown when an item in a virtualized list or infinite scroll container fails to materialize
 * within the configured maximum scroll iterations, or when the container cannot be scrolled.
 */
public class VirtualizedItemNotFoundException extends AdvancedElementException {

    public VirtualizedItemNotFoundException(String message) {
        this(message, "[VIRTUAL_ITEM_NOT_FOUND]", null, null);
    }

    public VirtualizedItemNotFoundException(String message, String diagnosticCode) {
        this(message, diagnosticCode, null, null);
    }

    public VirtualizedItemNotFoundException(String message, String diagnosticCode, String expectedValue, String actualValue) {
        super(message, "VIRTUAL_ITEM_NOT_FOUND", diagnosticCode, expectedValue, actualValue);
    }

    public VirtualizedItemNotFoundException(String message, String diagnosticCode, String expectedValue, String actualValue, Throwable cause) {
        super(message, "VIRTUAL_ITEM_NOT_FOUND", diagnosticCode, expectedValue, actualValue, cause);
    }

    public static VirtualizedItemNotFoundException containerNotFound(String message) {
        return new VirtualizedItemNotFoundException(message, "[VIRTUAL_CONTAINER_NOT_FOUND]");
    }

    public static VirtualizedItemNotFoundException containerNotScrollable(String message, String expected, String actual) {
        return new VirtualizedItemNotFoundException(message, "[VIRTUAL_CONTAINER_NOT_SCROLLABLE]", expected, actual);
    }

    public static VirtualizedItemNotFoundException itemNotFound(String message, String expected, String actual) {
        return new VirtualizedItemNotFoundException(message, "[VIRTUAL_ITEM_NOT_FOUND]", expected, actual);
    }

    public static VirtualizedItemNotFoundException searchTimeout(String message, String expected, String actual) {
        return new VirtualizedItemNotFoundException(message, "[VIRTUAL_SEARCH_TIMEOUT]", expected, actual);
    }

    public static VirtualizedItemNotFoundException budgetExhausted(String message, String expected, String actual) {
        return new VirtualizedItemNotFoundException(message, "[VIRTUAL_SEARCH_BUDGET_EXHAUSTED]", expected, actual);
    }

    public static VirtualizedItemNotFoundException loadingFailed(String message, String expected, String actual) {
        return new VirtualizedItemNotFoundException(message, "[VIRTUAL_LOADING_FAILED]", expected, actual);
    }
}
