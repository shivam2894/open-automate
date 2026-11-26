package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.TestNode;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.StepExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Unified AST execution runtime shared by local control-plane executions and distributed Grid Workers.
 * In Phase 1, executes sequential {@link ActionNode} sequences and explicitly rejects unimplemented
 * Phase 2+ structural/control node types with {@code UNSUPPORTED_NODE_TYPE}.
 */
public class FlowExecutionEngine {

    private static final Logger log = LoggerFactory.getLogger(FlowExecutionEngine.class);

    private final Map<NodeType, NodeExecutor> executors = new EnumMap<>(NodeType.class);

    public FlowExecutionEngine(StepExecutor stepExecutor, VariableInterpolator variableInterpolator) {
        this(stepExecutor, variableInterpolator, new PlaywrightConditionEvaluator(
                new com.openautomate.service.execution.PlaywrightLocatorResolver(),
                variableInterpolator
        ));
    }

    public FlowExecutionEngine(
            StepExecutor stepExecutor,
            VariableInterpolator variableInterpolator,
            ConditionEvaluator conditionEvaluator
    ) {
        if (stepExecutor == null) {
            throw new IllegalArgumentException("StepExecutor cannot be null");
        }
        registerExecutor(new ActionNodeExecutor(stepExecutor, variableInterpolator));
        registerExecutor(new VariableNodeExecutor(
                new com.openautomate.service.execution.PlaywrightLocatorResolver(),
                variableInterpolator
        ));
        if (conditionEvaluator != null) {
            registerExecutor(new ConditionalNodeExecutor(conditionEvaluator));
            registerExecutor(new WaitNodeExecutor(conditionEvaluator));
            registerExecutor(new LoopNodeExecutor(conditionEvaluator));
        }
        registerExecutor(new LoopControlNodeExecutor());
        registerExecutor(new RetryNodeExecutor());
        registerExecutor(new TryCatchNodeExecutor());
        registerExecutor(new CallComponentNodeExecutor(variableInterpolator));
    }

    public FlowExecutionEngine(List<NodeExecutor> customExecutors) {
        if (customExecutors != null) {
            for (NodeExecutor executor : customExecutors) {
                registerExecutor(executor);
            }
        }
    }

    public void registerExecutor(NodeExecutor executor) {
        if (executor != null && executor.supportedType() != null) {
            executors.put(executor.supportedType(), executor);
        }
    }

    /**
     * Executes a canonical hierarchical list of {@link TestNode}s within the supplied {@link FlowExecutionContext}.
     */
    public FlowExecutionResult execute(List<TestNode> rootNodes, FlowExecutionContext context) {
        FlowExecutionResult flowResult = new FlowExecutionResult();
        if (rootNodes == null || rootNodes.isEmpty()) {
            flowResult.setStatus(FlowExecutionStatus.PASSED);
            flowResult.setInvocationResults(context.getRecordedResults());
            return flowResult;
        }

        FlowControlSignal rootSignal = executeSequence(rootNodes, "nodes", 0, null, null, null, 1, context);
        if (rootSignal == FlowControlSignal.BREAK_LOOP || rootSignal == FlowControlSignal.CONTINUE_LOOP) {
            context.setAbortedByError(true);
            if (context.getFailureMessage() == null) {
                context.setFailureMessage("Loop control signal (" + rootSignal + ") escaped without an enclosing loop");
            }
        }

        flowResult.setInvocationResults(context.getRecordedResults());
        flowResult.setFailedInvocationId(context.getFailedInvocationId());
        flowResult.setFailedExecutionSeq(context.getFailedExecutionSeq());
        flowResult.setErrorMessage(context.getFailureMessage());

        if (context.isAbortedByCancellation()) {
            flowResult.setStatus(FlowExecutionStatus.CANCELLED);
        } else if (context.isAbortedByError()) {
            flowResult.setStatus(FlowExecutionStatus.ERROR);
        } else if (context.isAbortedByFailure()) {
            flowResult.setStatus(FlowExecutionStatus.FAILED);
        } else {
            flowResult.setStatus(FlowExecutionStatus.PASSED);
        }
        return flowResult;
    }

    public FlowControlSignal executeSequence(
            List<TestNode> nodes,
            String containerPath,
            int depth,
            String parentInvocationId,
            String componentId,
            Integer loopIteration,
            int attemptNumber,
            FlowExecutionContext context
    ) {
        for (int i = 0; i < nodes.size(); i++) {
            TestNode node = nodes.get(i);
            if (node == null) {
                continue;
            }
            String nodePath = containerPath + "[" + i + "]";

            if (context.getGuard().isCancelled() || context.getGuard().isFenced()) {
                context.setAbortedByCancellation(true);
                context.setFailureMessage(context.getGuard().cancellationReason()
                        .orElse(context.getGuard().fencingReason().orElse("Execution cancelled")));
                emitRemainingAsSkipped(nodes, i, containerPath, depth, parentInvocationId, componentId,
                        loopIteration, attemptNumber, context,
                        context.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
                return FlowControlSignal.CANCELLED;
            }

            NodeType nodeType = node.getNodeType();
            NodeExecutor executor = executors.get(nodeType);
            int executionSeq = context.nextExecutionSeq();
            String invocationId = context.newInvocationId();

            if (executor == null) {
                String msg = "Node type " + nodeType + " is not supported in Phase 1";
                log.warn("Unsupported node encountered at {} (nodeId={}): {}", nodePath, node.getId(), msg);
                StepExecutionResult unsupported = new StepExecutionResult(
                        node.getId(),
                        executionSeq,
                        node.getName(),
                        null
                );
                unsupported.setInvocationId(invocationId);
                unsupported.setInvocationRevision(1L);
                unsupported.setEventId(UUID.randomUUID().toString());
                unsupported.setAuthoredNodeId(node.getId());
                unsupported.setParentInvocationId(parentInvocationId);
                unsupported.setComponentId(componentId);
                unsupported.setExecutionPath(nodePath);
                unsupported.setDepth(depth);
                unsupported.setNodeType(nodeType);
                unsupported.setLoopIteration(loopIteration);
                unsupported.setAttemptNumber(attemptNumber);
                unsupported.setExecutionSeq(executionSeq);
                unsupported.setStepIndex(executionSeq);
                unsupported.setDataIterationIndex(context.getDataIterationIndex());
                unsupported.setClaimGeneration(context.getClaimGeneration());
                unsupported.setStatus(StepExecutionStatus.ERROR);
                unsupported.setErrorCode("UNSUPPORTED_NODE_TYPE");
                unsupported.setErrorMessage(msg);

                context.getRecordedResults().add(unsupported);
                context.getTelemetrySink().onInvocationCompleted(unsupported);
                context.setAbortedByError(true);
                context.setFailureMessage(msg);
                context.setFailedInvocationId(invocationId);
                context.setFailedExecutionSeq(executionSeq);

                emitRemainingAsSkipped(nodes, i + 1, containerPath, depth, parentInvocationId, componentId,
                        loopIteration, attemptNumber, context, "UNSUPPORTED_NODE_TYPE");
                return FlowControlSignal.ABORT_FAILED;
            }

            NodeExecutionContext nodeContext = new NodeExecutionContext(
                    context,
                    node,
                    invocationId,
                    parentInvocationId,
                    componentId,
                    nodePath,
                    depth,
                    executionSeq,
                    loopIteration,
                    attemptNumber
            );

            InvocationOutcome outcome = executor.execute(nodeContext, this);
            StepExecutionResult result = outcome.result();
            if (result != null) {
                context.getRecordedResults().add(result);
            }

            if (outcome.signal() == FlowControlSignal.CANCELLED) {
                context.setAbortedByCancellation(true);
                if (context.getFailureMessage() == null && result != null) {
                    context.setFailureMessage(result.getErrorMessage());
                }
                emitRemainingAsSkipped(nodes, i + 1, containerPath, depth, parentInvocationId, componentId,
                        loopIteration, attemptNumber, context, "EXECUTION_CANCELLED");
                return FlowControlSignal.CANCELLED;
            }

            if (outcome.signal() == FlowControlSignal.BREAK_LOOP) {
                emitRemainingAsSkipped(nodes, i + 1, containerPath, depth, parentInvocationId, componentId,
                        loopIteration, attemptNumber, context, "LOOP_BREAK");
                return FlowControlSignal.BREAK_LOOP;
            }

            if (outcome.signal() == FlowControlSignal.CONTINUE_LOOP) {
                emitRemainingAsSkipped(nodes, i + 1, containerPath, depth, parentInvocationId, componentId,
                        loopIteration, attemptNumber, context, "LOOP_CONTINUE");
                return FlowControlSignal.CONTINUE_LOOP;
            }

            if (outcome.signal() == FlowControlSignal.ABORT_FAILED) {
                boolean isError = result != null && result.getStatus() == StepExecutionStatus.ERROR;
                if (isError) {
                    context.setAbortedByError(true);
                } else {
                    context.setAbortedByFailure(true);
                }
                if (result != null) {
                    context.setFailureMessage(result.getErrorMessage());
                    context.setFailedInvocationId(result.getInvocationId());
                    context.setFailedExecutionSeq(result.getExecutionSeq());
                }
                emitRemainingAsSkipped(nodes, i + 1, containerPath, depth, parentInvocationId, componentId,
                        loopIteration, attemptNumber, context, "PRECEDING_STEP_FAILED");
                return FlowControlSignal.ABORT_FAILED;
            }
        }
        return FlowControlSignal.NORMAL;
    }

    private void emitRemainingAsSkipped(
            List<TestNode> nodes,
            int startIndex,
            String containerPath,
            int depth,
            String parentInvocationId,
            String componentId,
            Integer loopIteration,
            int attemptNumber,
            FlowExecutionContext context,
            String skipReason
    ) {
        for (int j = startIndex; j < nodes.size(); j++) {
            TestNode rem = nodes.get(j);
            if (rem == null) continue;
            int seq = context.nextExecutionSeq();
            String invId = context.newInvocationId();
            StepExecutionResult skipped = new StepExecutionResult(
                    rem.getId(),
                    seq,
                    rem.getName(),
                    rem instanceof ActionNode a ? a.getAction() : null
            );
            skipped.setInvocationId(invId);
            skipped.setInvocationRevision(1L);
            skipped.setEventId(UUID.randomUUID().toString());
            skipped.setAuthoredNodeId(rem.getId());
            skipped.setParentInvocationId(parentInvocationId);
            skipped.setComponentId(componentId);
            skipped.setExecutionPath(containerPath + "[" + j + "]");
            skipped.setDepth(depth);
            skipped.setNodeType(rem.getNodeType());
            skipped.setLoopIteration(loopIteration);
            skipped.setAttemptNumber(attemptNumber);
            skipped.setExecutionSeq(seq);
            skipped.setStepIndex(seq);
            skipped.setSkipReason(skipReason);
            skipped.setDataIterationIndex(context.getDataIterationIndex());
            skipped.setClaimGeneration(context.getClaimGeneration());
            skipped.setStatus(StepExecutionStatus.SKIPPED);

            context.getRecordedResults().add(skipped);
            context.getTelemetrySink().onInvocationCompleted(skipped);
        }
    }
}
