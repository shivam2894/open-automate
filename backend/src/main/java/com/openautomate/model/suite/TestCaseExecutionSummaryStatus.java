package com.openautomate.model.suite;

/**
 * Status of an individual test case run within a suite execution.
 */
public enum TestCaseExecutionSummaryStatus {
    QUEUED,
    RUNNING,
    PASSED,
    FAILED,
    ERROR,
    NOT_RUN,
    CANCEL_PENDING,
    CANCELLED
}
