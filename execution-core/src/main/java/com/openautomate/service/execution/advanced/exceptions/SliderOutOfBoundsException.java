package com.openautomate.service.execution.advanced.exceptions;

/**
 * Thrown when a target slider value violates min, max, step, or tolerance constraints.
 */
public class SliderOutOfBoundsException extends AdvancedElementException {

    public SliderOutOfBoundsException(String message) {
        this(message, "[SLIDER_OUT_OF_BOUNDS]", null, null);
    }

    public SliderOutOfBoundsException(String message, String diagnosticCode) {
        this(message, diagnosticCode, null, null);
    }

    public SliderOutOfBoundsException(String message, String diagnosticCode, String expectedValue, String actualValue) {
        super(message, "SLIDER_OUT_OF_BOUNDS", diagnosticCode, expectedValue, actualValue);
    }

    public SliderOutOfBoundsException(String message, String diagnosticCode, double expectedValue, double actualValue) {
        super(message, "SLIDER_OUT_OF_BOUNDS", diagnosticCode, String.valueOf(expectedValue), String.valueOf(actualValue));
    }

    public SliderOutOfBoundsException(String message, String diagnosticCode, String expectedValue, String actualValue, Throwable cause) {
        super(message, "SLIDER_OUT_OF_BOUNDS", diagnosticCode, expectedValue, actualValue, cause);
    }
}
