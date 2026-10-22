package com.openautomate.model.execution;

/**
 * Playwright execution trace recording mode.
 */
public enum TraceRecordingMode {
    /** Tracing is disabled for executions. */
    OFF,

    /** Tracing is captured in memory and saved to disk only when execution fails or encounters an error. */
    ON_FAILURE,

    /** Tracing is recorded and saved to disk for all executions regardless of outcome. */
    ALL
}
