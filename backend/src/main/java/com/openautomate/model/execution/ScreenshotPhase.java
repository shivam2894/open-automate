package com.openautomate.model.execution;

/**
 * Execution phase at which a screenshot was captured.
 */
public enum ScreenshotPhase {
    /** Captured immediately upon step failure or error. */
    FAILURE,

    /** Captured before step execution begins. */
    BEFORE_STEP,

    /** Captured after successful step execution completes. */
    AFTER_STEP
}
