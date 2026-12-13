package com.openautomate.service.execution.flow;

import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.VariableScope;
import com.openautomate.model.flow.NodeType;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.ConsoleMessageCollector;
import com.openautomate.service.execution.StepExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

/**
 * Executes leaf {@link ActionNode} invocations by interpolating variables, invoking optional
 * resource preparers, delegating to Playwright {@link StepExecutor}, running optional post-processors,
 * and publishing lifecycle telemetry events.
 */
public class ActionNodeExecutor implements NodeExecutor {

    private static final Logger log = LoggerFactory.getLogger(ActionNodeExecutor.class);

    private final StepExecutor stepExecutor;
    private final VariableInterpolator variableInterpolator;

    public ActionNodeExecutor(StepExecutor stepExecutor, VariableInterpolator variableInterpolator) {
        this.stepExecutor = stepExecutor;
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new VariableInterpolator();
    }

    @Override
    public NodeType supportedType() {
        return NodeType.ACTION;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        ActionNode actionNode = (ActionNode) nodeContext.getNode();
        String invocationId = nodeContext.getInvocationId();
        int seq = nodeContext.getExecutionSeq();

        if (actionNode.isDisabled()) {
            StepExecutionResult disabledResult = buildBaseResult(nodeContext, actionNode, 1L);
            disabledResult.setStatus(StepExecutionStatus.SKIPPED);
            disabledResult.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(disabledResult);
            return InvocationOutcome.normal(disabledResult);
        }

        if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
            StepExecutionResult cancelledResult = buildBaseResult(nodeContext, actionNode, 1L);
            cancelledResult.setStatus(StepExecutionStatus.CANCELLED);
            cancelledResult.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            cancelledResult.setErrorMessage(
                    flowContext.getGuard().cancellationReason()
                            .orElse(flowContext.getGuard().fencingReason().orElse("Execution was cancelled")));
            flowContext.getTelemetrySink().onInvocationCompleted(cancelledResult);
            return InvocationOutcome.cancelled(cancelledResult);
        }

        TestStep rawStep = actionNode.toTestStep();
        TestStep interpolatedStep = variableInterpolator.interpolateStep(
                rawStep,
                flowContext.getVariableStack().flattenForInterpolation(),
                flowContext.getColumnMapping()
        );

        // Revision 1: RUNNING
        StepExecutionResult runningEvent = buildBaseResult(nodeContext, actionNode, 1L);
        runningEvent.setStatus(StepExecutionStatus.RUNNING);
        if (!interpolatedStep.getSensitiveParameterKeys().isEmpty()) {
            runningEvent.setSensitive(true);
            runningEvent.setSensitiveParameterKeys(interpolatedStep.getSensitiveParameterKeys());
        }
        flowContext.getTelemetrySink().onInvocationStarted(runningEvent);

        BrowserSessionContext sessionContext = flowContext.getSessionContext();
        ConsoleMessageCollector collector = sessionContext != null ? sessionContext.getConsoleMessageCollector() : null;
        if (collector != null) {
            collector.setCurrentInvocationContext(invocationId, seq);
        }

        StepExecutionResult terminalResult = null;
        try {
            if (flowContext.getStepPreparer() != null) {
                StepExecutionResult prepFailure = flowContext.getStepPreparer().prepare(interpolatedStep, nodeContext);
                if (prepFailure != null) {
                    terminalResult = prepFailure;
                }
            }

            if (terminalResult == null) {
                terminalResult = stepExecutor.executeStep(
                        sessionContext,
                        flowContext.getProjectId(),
                        interpolatedStep,
                        seq,
                        flowContext.getDefaultStepTimeoutMs(),
                        flowContext.getObjectResolver(),
                        flowContext.getResourceBaseDir()
                );
            }

            enrichInvocationMetadata(terminalResult, nodeContext, actionNode, 2L);

            if (terminalResult.getCapturedVariableName() != null
                    && !terminalResult.getCapturedVariableName().isBlank()
                    && terminalResult.getCapturedVariableValue() != null) {
                flowContext.getVariableStack().set(
                        terminalResult.getCapturedVariableName(),
                        terminalResult.getCapturedVariableValue(),
                        VariableScope.FLOW);
            }

            if (flowContext.getStepPostProcessor() != null) {
                flowContext.getStepPostProcessor().postProcess(interpolatedStep, terminalResult, nodeContext);
            }
        } catch (Exception ex) {
            log.error("Unhandled exception executing ActionNode '{}' (invocation {}): {}",
                    actionNode.getId(), invocationId, ex.getMessage(), ex);
            terminalResult = buildBaseResult(nodeContext, actionNode, 2L);
            terminalResult.setStatus(StepExecutionStatus.ERROR);
            terminalResult.setErrorCode("EXECUTION_EXCEPTION");
            terminalResult.setErrorMessage(ex.getMessage());
            if (flowContext.getStepPostProcessor() != null) {
                try {
                    flowContext.getStepPostProcessor().postProcess(interpolatedStep, terminalResult, nodeContext);
                } catch (Exception postEx) {
                    log.warn("Post-processor failed after ActionNode exception for '{}' (invocation {}): {}",
                            actionNode.getId(), invocationId, postEx.getMessage());
                }
            }
        } finally {
            if (collector != null) {
                collector.clearCurrentInvocationContext();
            }
        }

        flowContext.getTelemetrySink().onInvocationCompleted(terminalResult);

        if (terminalResult.getStatus() == StepExecutionStatus.CANCELLED) {
            return InvocationOutcome.cancelled(terminalResult);
        }
        if (terminalResult.getStatus() == StepExecutionStatus.FAILED
                || terminalResult.getStatus() == StepExecutionStatus.ERROR) {
            return InvocationOutcome.abortFailed(terminalResult);
        }
        return InvocationOutcome.normal(terminalResult);
    }

    private StepExecutionResult buildBaseResult(NodeExecutionContext nodeContext, ActionNode node, long revision) {
        StepExecutionResult res = new StepExecutionResult(
                node.getId(),
                nodeContext.getExecutionSeq(),
                node.getName(),
                node.getAction()
        );
        enrichInvocationMetadata(res, nodeContext, node, revision);
        return res;
    }

    private void enrichInvocationMetadata(
            StepExecutionResult res,
            NodeExecutionContext nodeContext,
            ActionNode node,
            long revision
    ) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        res.setInvocationId(nodeContext.getInvocationId());
        res.setInvocationRevision(revision);
        res.setEventId(UUID.randomUUID().toString());
        res.setAuthoredNodeId(node.getId());
        res.setParentInvocationId(nodeContext.getParentInvocationId());
        res.setComponentId(nodeContext.getComponentId());
        res.setExecutionPath(nodeContext.getExecutionPath());
        res.setDepth(nodeContext.getDepth());
        res.setNodeType(NodeType.ACTION);
        res.setExecutionSeq(nodeContext.getExecutionSeq());
        res.setStepIndex(nodeContext.getExecutionSeq());
        res.setStepId(node.getId());
        res.setStepName(node.getName());
        res.setAction(node.getAction());
        res.setAttemptNumber(nodeContext.getAttemptNumber());
        res.setLoopIteration(nodeContext.getLoopIteration());
        res.setDataIterationIndex(flowContext.getDataIterationIndex());
        res.setClaimGeneration(flowContext.getClaimGeneration());
    }
}
