package com.openautomate.service.execution.wait;

/**
 * Structured taxonomy of failure reasons for Phase 6 wait and synchronization actions.
 * Eliminates message-substring-based error classification.
 */
public enum WaitFailureReason {
    /** The specified condition was not satisfied before the monotonic timeout expired. */
    WAIT_TIMEOUT,

    /** The condition evaluated to a deterministic failure state. */
    WAIT_CONDITION_FAILED,

    /** Target element was not found in DOM or repository for an action requiring presence. */
    WAIT_TARGET_NOT_FOUND,

    /** Multiple elements matched an action requiring a unique element. */
    WAIT_TARGET_AMBIGUOUS,

    /** The target frame or iframe was detached or reloaded during wait evaluation. */
    WAIT_FRAME_DETACHED,

    /** Page navigation occurred before the wait condition could be satisfied. */
    WAIT_NAVIGATION_INTERRUPTED,

    /** Browser page or tab was closed during wait evaluation. */
    WAIT_PAGE_CLOSED,

    /** Browser engine disconnected or crashed during wait evaluation. */
    WAIT_BROWSER_DISCONNECTED,

    /** Execution was cancelled cooperatively by user or scheduler intervention. */
    WAIT_EXECUTION_CANCELLED,

    /** Step parameters or configuration were invalid. */
    WAIT_INVALID_CONFIGURATION
}
