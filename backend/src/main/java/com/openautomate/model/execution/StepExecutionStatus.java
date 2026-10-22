package com.openautomate.model.execution;

/**
 * Outcome status for an individual test step during execution.
 */
public enum StepExecutionStatus {
    PASSED,
    FAILED,
    SKIPPED,
    ERROR;

    public boolean isTerminal() {
        return true;
    }
}
