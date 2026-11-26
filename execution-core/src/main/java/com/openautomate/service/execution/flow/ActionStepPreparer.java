package com.openautomate.service.execution.flow;

import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;

/**
 * Optional hook executed after variable interpolation and before StepExecutor executes an ActionNode.
 * Primarily used by distributed workers to stage remote resources (e.g., file uploads) on demand.
 */
@FunctionalInterface
public interface ActionStepPreparer {

    /**
     * Prepare step resources before execution.
     *
     * @param interpolatedStep the interpolated step ready for execution
     * @param nodeContext      the active node invocation context
     * @return null if preparation succeeded, or a terminal StepExecutionResult indicating preparation failure
     */
    StepExecutionResult prepare(TestStep interpolatedStep, NodeExecutionContext nodeContext);
}
