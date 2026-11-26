package com.openautomate.service.execution.flow;

import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;

/**
 * Optional hook executed after StepExecutor completes an ActionNode and before terminal telemetry is emitted.
 * Used by distributed workers to upload download artifacts and capture failure screenshots.
 */
@FunctionalInterface
public interface ActionStepPostProcessor {

    /**
     * Post-process the result of executing an ActionNode step.
     *
     * @param interpolatedStep the executed step
     * @param result           the mutable execution result produced by StepExecutor
     * @param nodeContext      the active node invocation context
     */
    void postProcess(TestStep interpolatedStep, StepExecutionResult result, NodeExecutionContext nodeContext);
}
