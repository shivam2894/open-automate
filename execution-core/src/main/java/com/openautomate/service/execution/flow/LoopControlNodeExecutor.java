package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.LoopControlNode;
import com.openautomate.model.flow.LoopControlType;
import com.openautomate.model.flow.NodeType;

import java.util.UUID;

/**
 * Executes {@link LoopControlNode} ({@code BREAK} / {@code CONTINUE}) by emitting
 * invocation telemetry and returning the explicit {@link FlowControlSignal}.
 */
public class LoopControlNodeExecutor implements NodeExecutor {

    @Override
    public NodeType supportedType() {
        return NodeType.LOOP_CONTROL;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        LoopControlNode controlNode = (LoopControlNode) nodeContext.getNode();

        StepExecutionResult result = new StepExecutionResult(
                controlNode.getId(),
                nodeContext.getExecutionSeq(),
                controlNode.getName() != null && !controlNode.getName().isBlank()
                        ? controlNode.getName()
                        : (controlNode.getControlType() != null ? controlNode.getControlType().name() : "Loop Control"),
                null
        );
        result.setInvocationId(nodeContext.getInvocationId());
        result.setInvocationRevision(1L);
        result.setEventId(UUID.randomUUID().toString());
        result.setAuthoredNodeId(controlNode.getId());
        result.setParentInvocationId(nodeContext.getParentInvocationId());
        result.setComponentId(nodeContext.getComponentId());
        result.setExecutionPath(nodeContext.getExecutionPath());
        result.setDepth(nodeContext.getDepth());
        result.setNodeType(NodeType.LOOP_CONTROL);
        result.setLoopIteration(nodeContext.getLoopIteration());
        result.setAttemptNumber(nodeContext.getAttemptNumber());
        result.setExecutionSeq(nodeContext.getExecutionSeq());
        result.setStepIndex(nodeContext.getExecutionSeq());
        result.setDataIterationIndex(flowContext.getDataIterationIndex());
        result.setClaimGeneration(flowContext.getClaimGeneration());

        if (controlNode.isDisabled()) {
            result.setStatus(StepExecutionStatus.SKIPPED);
            result.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(result);
            return InvocationOutcome.normal(result);
        }

        if (controlNode.getControlType() == null) {
            result.setStatus(StepExecutionStatus.ERROR);
            result.setErrorCode("INVALID_LOOP_CONTROL");
            result.setErrorMessage("LoopControlNode requires controlType (BREAK or CONTINUE)");
            StepFailureDetails details = new StepFailureDetails();
            details.setErrorCategory("INVALID_LOOP_CONTROL");
            details.setDiagnosticCode("INVALID_LOOP_CONTROL");
            details.setMessage(result.getErrorMessage());
            result.setFailureDetails(details);
            flowContext.getTelemetrySink().onInvocationCompleted(result);
            return InvocationOutcome.abortFailed(result);
        }

        result.setBranchKey(controlNode.getControlType().name());
        result.setStatus(StepExecutionStatus.PASSED);
        result.setDiagnostic("Loop control signal: " + controlNode.getControlType().name());
        flowContext.getTelemetrySink().onInvocationCompleted(result);

        if (controlNode.getControlType() == LoopControlType.BREAK) {
            return InvocationOutcome.breakLoop(result);
        }
        return InvocationOutcome.continueLoop(result);
    }
}
