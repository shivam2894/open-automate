package com.openautomate.model.suite;

/**
 * Lifecycle status of a test suite execution.
 */
public enum SuiteExecutionStatus {
    QUEUED,
    RUNNING,
    PASSED,
    FAILED,
    CANCELLED
}
