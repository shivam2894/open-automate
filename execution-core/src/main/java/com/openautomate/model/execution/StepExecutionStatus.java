package com.openautomate.model.execution;

/**
 * Lifecycle status for a runtime node/step invocation.
 */
public enum StepExecutionStatus {
    QUEUED(1, false),
    PENDING(1, false),
    STARTED(2, false),
    RUNNING(2, false),
    PASSED(3, true),
    FAILED(3, true),
    SKIPPED(3, true),
    CANCELLED(3, true),
    ERROR(3, true);

    private final int lifecycleRank;
    private final boolean terminal;

    StepExecutionStatus(int lifecycleRank, boolean terminal) {
        this.lifecycleRank = lifecycleRank;
        this.terminal = terminal;
    }

    /**
     * Monotonic lifecycle stage rank:
     * 1 = QUEUED / PENDING
     * 2 = STARTED / RUNNING
     * 3 = PASSED / FAILED / SKIPPED / CANCELLED / ERROR
     */
    public int lifecycleRank() {
        return lifecycleRank;
    }

    public boolean isTerminal() {
        return terminal;
    }

    public boolean isNonTerminal() {
        return !terminal;
    }
}
