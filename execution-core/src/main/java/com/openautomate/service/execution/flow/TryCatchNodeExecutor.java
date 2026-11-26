package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.TryCatchNode;
import com.openautomate.model.flow.VariableScope;

import java.util.List;
import java.util.UUID;

/**
 * Executes {@link TryCatchNode} with deterministic TRY / CATCH / FINALLY semantics:
 * <ul>
 *   <li>TRY executes first.</li>
 *   <li>CATCH executes only on catchable TRY failure, receiving scoped {@code ${_error}} context,
 *       while preserving failed TRY telemetry rows.</li>
 *   <li>Fatal conditions (cancellation, worker fencing, deadline exceeded, browser crash)
 *       bypass CATCH immediately.</li>
 *   <li>FINALLY executes exactly once for normal completion, handled failure, or unhandled failure
 *       (unless cancelled/fenced), preserving both original and FINALLY failures if FINALLY fails.</li>
 * </ul>
 */
public class TryCatchNodeExecutor implements NodeExecutor {

    public static final String DEFAULT_ERROR_VARIABLE = "_error";

    @Override
    public NodeType supportedType() {
        return NodeType.TRY_CATCH;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        TryCatchNode tcNode = (TryCatchNode) nodeContext.getNode();
        String invocationId = nodeContext.getInvocationId();

        if (tcNode.isDisabled()) {
            StepExecutionResult disabled = buildBaseResult(nodeContext, tcNode, 1L);
            disabled.setStatus(StepExecutionStatus.SKIPPED);
            disabled.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(disabled);
            return InvocationOutcome.normal(disabled);
        }

        if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
            StepExecutionResult cancelled = buildBaseResult(nodeContext, tcNode, 1L);
            cancelled.setStatus(StepExecutionStatus.CANCELLED);
            cancelled.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            cancelled.setErrorMessage(flowContext.getGuard().cancellationReason()
                    .orElse(flowContext.getGuard().fencingReason().orElse("Execution cancelled")));
            flowContext.getTelemetrySink().onInvocationCompleted(cancelled);
            return InvocationOutcome.cancelled(cancelled);
        }

        // Revision 1: RUNNING (before child invocations for parent_invocation_id FK integrity)
        StepExecutionResult running = buildBaseResult(nodeContext, tcNode, 1L);
        running.setStatus(StepExecutionStatus.RUNNING);
        flowContext.getTelemetrySink().onInvocationStarted(running);

        StepExecutionResult parentResult = buildBaseResult(nodeContext, tcNode, 2L);
        flowContext.getRecordedResults().add(parentResult);

        long startNano = System.nanoTime();
        boolean prevAbortFailure = flowContext.isAbortedByFailure();
        boolean prevAbortError = flowContext.isAbortedByError();
        String prevFailMsg = flowContext.getFailureMessage();
        String prevFailInvId = flowContext.getFailedInvocationId();
        Integer prevFailSeq = flowContext.getFailedExecutionSeq();

        String errorVarName = tcNode.getErrorVariableName() != null && !tcNode.getErrorVariableName().isBlank()
                ? tcNode.getErrorVariableName().trim()
                : DEFAULT_ERROR_VARIABLE;

        boolean hasUnhandledFailure = false;
        boolean unhandledIsError = false;
        String unhandledMessage = null;
        String unhandledErrorCode = null;
        String unhandledInvId = null;
        Integer unhandledSeq = null;
        boolean cancelled = false;
        FlowControlSignal loopSignal = null;

        // 1. Execute TRY
        int tryStartIdx = flowContext.getRecordedResults().size();
        flowContext.restoreAbortState(false, false, null, null, null);
        flowContext.getVariableStack().pushLocalScope();
        FlowControlSignal trySignal;
        try {
            trySignal = engine.executeSequence(
                    tcNode.getTryNodes(),
                    nodeContext.getExecutionPath() + ".tryNodes",
                    nodeContext.getDepth() + 1,
                    invocationId,
                    nodeContext.getComponentId(),
                    nodeContext.getLoopIteration(),
                    nodeContext.getAttemptNumber(),
                    flowContext
            );
        } finally {
            flowContext.getVariableStack().popLocalScope();
        }

        if (trySignal == FlowControlSignal.CANCELLED) {
            cancelled = true;
            unhandledMessage = flowContext.getFailureMessage();
        } else if (trySignal == FlowControlSignal.BREAK_LOOP || trySignal == FlowControlSignal.CONTINUE_LOOP) {
            parentResult.setBranchKey("try");
            parentResult.setDiagnostic("TRY exited via " + trySignal);
            loopSignal = trySignal;
        } else if (trySignal == FlowControlSignal.ABORT_FAILED) {
            StepExecutionResult tryFailure = findLastFailedChild(flowContext.getRecordedResults(), tryStartIdx);
            String tryErrMsg = tryFailure != null && tryFailure.getErrorMessage() != null
                    ? tryFailure.getErrorMessage()
                    : flowContext.getFailureMessage();
            String tryErrCode = tryFailure != null ? tryFailure.getErrorCode() : null;
            boolean isFatal = FatalFailureClassifier.isFatal(tryFailure, flowContext);

            if (isFatal || tcNode.getCatchNodes() == null || tcNode.getCatchNodes().isEmpty()) {
                hasUnhandledFailure = true;
                unhandledIsError = flowContext.isAbortedByError() || isFatal;
                unhandledMessage = tryErrMsg;
                unhandledErrorCode = tryErrCode;
                unhandledInvId = flowContext.getFailedInvocationId();
                unhandledSeq = flowContext.getFailedExecutionSeq();
                parentResult.setBranchKey("try");
            } else {
                // 2. Execute CATCH with scoped error context
                parentResult.setBranchKey("catch");
                int catchStartIdx = flowContext.getRecordedResults().size();
                flowContext.restoreAbortState(false, false, null, null, null);
                flowContext.getVariableStack().pushLocalScope();
                flowContext.getVariableStack().set(
                        errorVarName,
                        tryErrMsg != null ? tryErrMsg : "Execution failed",
                        VariableScope.LOCAL
                );
                flowContext.getVariableStack().set(
                        errorVarName + ".message",
                        tryErrMsg != null ? tryErrMsg : "Execution failed",
                        VariableScope.LOCAL
                );
                flowContext.getVariableStack().set(
                        errorVarName + ".code",
                        tryErrCode != null ? tryErrCode : "STEP_FAILED",
                        VariableScope.LOCAL
                );
                FlowControlSignal catchSignal;
                try {
                    catchSignal = engine.executeSequence(
                            tcNode.getCatchNodes(),
                            nodeContext.getExecutionPath() + ".catchNodes",
                            nodeContext.getDepth() + 1,
                            invocationId,
                            nodeContext.getComponentId(),
                            nodeContext.getLoopIteration(),
                            nodeContext.getAttemptNumber(),
                            flowContext
                    );
                } finally {
                    flowContext.getVariableStack().popLocalScope();
                }

                if (catchSignal == FlowControlSignal.CANCELLED) {
                    cancelled = true;
                    unhandledMessage = flowContext.getFailureMessage();
                } else if (catchSignal == FlowControlSignal.BREAK_LOOP || catchSignal == FlowControlSignal.CONTINUE_LOOP) {
                    parentResult.setDiagnostic("TRY failed and CATCH exited via " + catchSignal);
                    loopSignal = catchSignal;
                } else if (catchSignal == FlowControlSignal.ABORT_FAILED) {
                    StepExecutionResult catchFailure = findLastFailedChild(flowContext.getRecordedResults(), catchStartIdx);
                    hasUnhandledFailure = true;
                    unhandledIsError = flowContext.isAbortedByError();
                    unhandledMessage = catchFailure != null && catchFailure.getErrorMessage() != null
                            ? catchFailure.getErrorMessage()
                            : flowContext.getFailureMessage();
                    unhandledErrorCode = catchFailure != null ? catchFailure.getErrorCode() : null;
                    unhandledInvId = flowContext.getFailedInvocationId();
                    unhandledSeq = flowContext.getFailedExecutionSeq();
                } else {
                    parentResult.setDiagnostic("TRY failed (" + (tryErrCode != null ? tryErrCode : "FAILED")
                            + ") and was recovered by CATCH");
                }
            }
        } else {
            parentResult.setBranchKey("try");
            parentResult.setDiagnostic("TRY completed normally");
        }

        // 3. Execute FINALLY exactly once (unless execution was cancelled or worker fenced)
        boolean guardCancelledOrFenced = flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced();
        if (!cancelled && !guardCancelledOrFenced && tcNode.getFinallyNodes() != null && !tcNode.getFinallyNodes().isEmpty()) {
            int finallyStartIdx = flowContext.getRecordedResults().size();
            flowContext.restoreAbortState(false, false, null, null, null);
            flowContext.getVariableStack().pushLocalScope();
            FlowControlSignal finallySignal;
            try {
                finallySignal = engine.executeSequence(
                        tcNode.getFinallyNodes(),
                        nodeContext.getExecutionPath() + ".finallyNodes",
                        nodeContext.getDepth() + 1,
                        invocationId,
                        nodeContext.getComponentId(),
                        nodeContext.getLoopIteration(),
                        nodeContext.getAttemptNumber(),
                        flowContext
                );
            } finally {
                flowContext.getVariableStack().popLocalScope();
            }

            if (finallySignal == FlowControlSignal.CANCELLED) {
                cancelled = true;
                unhandledMessage = flowContext.getFailureMessage();
            } else if (finallySignal == FlowControlSignal.BREAK_LOOP || finallySignal == FlowControlSignal.CONTINUE_LOOP) {
                loopSignal = finallySignal;
            } else if (finallySignal == FlowControlSignal.ABORT_FAILED) {
                StepExecutionResult finallyFailure = findLastFailedChild(flowContext.getRecordedResults(), finallyStartIdx);
                String finMsg = finallyFailure != null && finallyFailure.getErrorMessage() != null
                        ? finallyFailure.getErrorMessage()
                        : flowContext.getFailureMessage();
                String finCode = finallyFailure != null ? finallyFailure.getErrorCode() : null;
                if (hasUnhandledFailure) {
                    unhandledMessage = "Original failure: " + unhandledMessage + " | FINALLY failure: " + finMsg;
                    unhandledIsError = unhandledIsError || flowContext.isAbortedByError();
                } else {
                    hasUnhandledFailure = true;
                    unhandledIsError = flowContext.isAbortedByError();
                    unhandledMessage = "FINALLY failure: " + finMsg;
                    unhandledErrorCode = finCode;
                    unhandledInvId = flowContext.getFailedInvocationId();
                    unhandledSeq = flowContext.getFailedExecutionSeq();
                }
            }
        }

        if (cancelled) {
            parentResult.setStatus(StepExecutionStatus.CANCELLED);
            parentResult.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            parentResult.setErrorMessage(unhandledMessage);
            parentResult.setDurationMs(elapsedMs(startNano));
            flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
            return InvocationOutcome.cancelled(null);
        }

        if (hasUnhandledFailure) {
            flowContext.restoreAbortState(
                    !unhandledIsError,
                    unhandledIsError,
                    unhandledMessage,
                    unhandledInvId,
                    unhandledSeq
            );
            parentResult.setStatus(unhandledIsError ? StepExecutionStatus.ERROR : StepExecutionStatus.FAILED);
            parentResult.setErrorCode(unhandledErrorCode);
            parentResult.setErrorMessage(unhandledMessage);
            StepFailureDetails details = new StepFailureDetails();
            details.setErrorCategory(unhandledIsError ? "RECOVERY_ERROR" : "RECOVERY_FAILED");
            details.setDiagnosticCode(unhandledErrorCode);
            details.setMessage(unhandledMessage);
            parentResult.setFailureDetails(details);
            parentResult.setDurationMs(elapsedMs(startNano));
            flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
            return InvocationOutcome.abortFailed(null);
        }

        flowContext.restoreAbortState(prevAbortFailure, prevAbortError, prevFailMsg, prevFailInvId, prevFailSeq);
        parentResult.setStatus(StepExecutionStatus.PASSED);
        parentResult.setDurationMs(elapsedMs(startNano));
        flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
        if (loopSignal == FlowControlSignal.BREAK_LOOP) {
            return InvocationOutcome.breakLoop(null);
        }
        if (loopSignal == FlowControlSignal.CONTINUE_LOOP) {
            return InvocationOutcome.continueLoop(null);
        }
        return InvocationOutcome.normal(null);
    }

    private StepExecutionResult findLastFailedChild(List<StepExecutionResult> results, int startIdx) {
        for (int i = results.size() - 1; i >= startIdx; i--) {
            StepExecutionResult r = results.get(i);
            if (r.getStatus() == StepExecutionStatus.FAILED
                    || r.getStatus() == StepExecutionStatus.ERROR
                    || r.getStatus() == StepExecutionStatus.CANCELLED) {
                return r;
            }
        }
        return null;
    }

    private StepExecutionResult buildBaseResult(NodeExecutionContext ctx, TryCatchNode node, long rev) {
        FlowExecutionContext fc = ctx.getFlowContext();
        StepExecutionResult r = new StepExecutionResult(
                node.getId(),
                ctx.getExecutionSeq(),
                node.getName() != null && !node.getName().isBlank() ? node.getName() : "Try / Catch / Finally",
                null
        );
        r.setInvocationId(ctx.getInvocationId());
        r.setInvocationRevision(rev);
        r.setEventId(UUID.randomUUID().toString());
        r.setAuthoredNodeId(node.getId());
        r.setParentInvocationId(ctx.getParentInvocationId());
        r.setComponentId(ctx.getComponentId());
        r.setExecutionPath(ctx.getExecutionPath());
        r.setDepth(ctx.getDepth());
        r.setNodeType(NodeType.TRY_CATCH);
        r.setLoopIteration(ctx.getLoopIteration());
        r.setAttemptNumber(ctx.getAttemptNumber());
        r.setExecutionSeq(ctx.getExecutionSeq());
        r.setStepIndex(ctx.getExecutionSeq());
        r.setDataIterationIndex(fc.getDataIterationIndex());
        r.setClaimGeneration(fc.getClaimGeneration());
        return r;
    }

    private long elapsedMs(long startNano) {
        return Math.max(0L, (System.nanoTime() - startNano) / 1_000_000L);
    }
}
