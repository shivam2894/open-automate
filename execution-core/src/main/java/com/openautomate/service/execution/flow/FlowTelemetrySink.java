package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;

/**
 * Structured lifecycle telemetry listener invoked by {@link FlowExecutionEngine}
 * when node invocations start or finish.
 */
public interface FlowTelemetrySink {

    FlowTelemetrySink NOOP = new FlowTelemetrySink() {
        @Override
        public void onInvocationStarted(StepExecutionResult startedEvent) {
        }

        @Override
        public void onInvocationCompleted(StepExecutionResult terminalEvent) {
        }
    };

    default void onInvocationQueued(StepExecutionResult queuedEvent) {
    }

    void onInvocationStarted(StepExecutionResult startedEvent);

    void onInvocationCompleted(StepExecutionResult terminalEvent);
}
