package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;

/**
 * Outcome pair returned by executing a single AST node invocation.
 */
public record InvocationOutcome(
        StepExecutionResult result,
        FlowControlSignal signal
) {
    public static InvocationOutcome normal(StepExecutionResult result) {
        return new InvocationOutcome(result, FlowControlSignal.NORMAL);
    }

    public static InvocationOutcome abortFailed(StepExecutionResult result) {
        return new InvocationOutcome(result, FlowControlSignal.ABORT_FAILED);
    }

    public static InvocationOutcome cancelled(StepExecutionResult result) {
        return new InvocationOutcome(result, FlowControlSignal.CANCELLED);
    }

    public static InvocationOutcome breakLoop(StepExecutionResult result) {
        return new InvocationOutcome(result, FlowControlSignal.BREAK_LOOP);
    }

    public static InvocationOutcome continueLoop(StepExecutionResult result) {
        return new InvocationOutcome(result, FlowControlSignal.CONTINUE_LOOP);
    }
}
