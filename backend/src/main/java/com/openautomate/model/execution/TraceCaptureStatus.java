package com.openautomate.model.execution;

/**
 * Lifecycle status of Playwright execution trace capture.
 */
public enum TraceCaptureStatus {
    /** Tracing was recorded and saved as an archive. */
    RECORDED,

    /** Tracing was collected in memory and safely discarded because execution succeeded in ON_FAILURE mode. */
    DISCARDED,

    /** Tracing was disabled by configuration. */
    DISABLED,

    /** Tracing failed to start or export due to an engine or filesystem error. */
    FAILED
}
