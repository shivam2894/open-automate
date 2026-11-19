package com.openautomate.service.execution.wait;

/**
 * Common contract for evaluating wait conditions in Phase 6.
 */
public interface WaitCondition {

    /**
     * Evaluates this condition within the given execution context.
     *
     * @param context the wait execution context providing deadlines and cancellation checks
     * @return WaitResult indicating satisfaction or failure
     * @throws WaitExecutionException on timeout, cancellation, ambiguity, or failure
     */
    WaitResult evaluate(WaitExecutionContext context);

    /**
     * Human-readable description of this condition for diagnostics.
     */
    String getDescription();
}
