package com.openautomate.service.execution.flow;

import com.openautomate.model.flow.TestNode;

/**
 * Per-invocation execution metadata passed into {@link NodeExecutor}, {@link ActionStepPreparer},
 * and {@link ActionStepPostProcessor}.
 */
public class NodeExecutionContext {

    private final FlowExecutionContext flowContext;
    private final TestNode node;
    private final String invocationId;
    private final String parentInvocationId;
    private final String componentId;
    private final String executionPath;
    private final int depth;
    private final int executionSeq;
    private final Integer loopIteration;
    private final int attemptNumber;

    public NodeExecutionContext(
            FlowExecutionContext flowContext,
            TestNode node,
            String invocationId,
            String parentInvocationId,
            String componentId,
            String executionPath,
            int depth,
            int executionSeq,
            Integer loopIteration,
            int attemptNumber
    ) {
        this.flowContext = flowContext;
        this.node = node;
        this.invocationId = invocationId;
        this.parentInvocationId = parentInvocationId;
        this.componentId = componentId;
        this.executionPath = executionPath;
        this.depth = depth;
        this.executionSeq = executionSeq;
        this.loopIteration = loopIteration;
        this.attemptNumber = attemptNumber;
    }

    public FlowExecutionContext getFlowContext() {
        return flowContext;
    }

    public TestNode getNode() {
        return node;
    }

    public String getInvocationId() {
        return invocationId;
    }

    public String getParentInvocationId() {
        return parentInvocationId;
    }

    public String getComponentId() {
        return componentId;
    }

    public String getExecutionPath() {
        return executionPath;
    }

    public int getDepth() {
        return depth;
    }

    public int getExecutionSeq() {
        return executionSeq;
    }

    public Integer getLoopIteration() {
        return loopIteration;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public int getDataIterationIndex() {
        return flowContext != null ? flowContext.getDataIterationIndex() : 1;
    }
}
