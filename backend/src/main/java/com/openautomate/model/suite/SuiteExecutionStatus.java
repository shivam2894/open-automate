package com.openautomate.model.suite;

/**
 * Lifecycle status of a test suite execution.
 */
public enum SuiteExecutionStatus {
    QUEUED,
    RUNNING,
    PASSED,
    FAILED,
    ERROR,
    CANCEL_PENDING,
    CANCELLED;

    public boolean isTerminal() {
        return this == PASSED || this == FAILED || this == ERROR || this == CANCELLED;
    }

    public boolean isCancellable() {
        return this == QUEUED || this == RUNNING || this == CANCEL_PENDING;
    }
}
