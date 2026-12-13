package com.openautomate.model.execution;

/**
 * High-level execution status of a test case run in OpenAutomate.
 */
public enum ExecutionStatus {
    QUEUED,
    DISPATCHED,
    RUNNING,
    WAITING_FOR_USER,
    PASSED,
    FAILED,
    ERROR,
    CANCEL_PENDING,
    CANCELLED,
    SKIPPED;

    public boolean isTerminal() {
        return this == PASSED || this == FAILED || this == ERROR || this == CANCELLED || this == SKIPPED;
    }

    public boolean isCancellable() {
        return this == QUEUED || this == DISPATCHED || this == RUNNING || this == WAITING_FOR_USER || this == CANCEL_PENDING;
    }
}
