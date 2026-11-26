package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.RetryNode;
import com.openautomate.model.flow.RetryPolicy;

import java.util.List;
import java.util.UUID;

/**
 * Executes {@link RetryNode} with bounded attempts, bounded delay/backoff,
 * fatal-error bypass, per-attempt telemetry preservation, and deadline/cancellation safety.
 */
public class RetryNodeExecutor implements NodeExecutor {

    public static final int MAX_ATTEMPTS_LIMIT = 10;
    public static final long MAX_BACKOFF_MS = 30_000L;

    @Override
    public NodeType supportedType() {
        return NodeType.RETRY;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        RetryNode retryNode = (RetryNode) nodeContext.getNode();
        String invocationId = nodeContext.getInvocationId();

        if (retryNode.isDisabled()) {
            StepExecutionResult disabled = buildBaseResult(nodeContext, retryNode, 1L);
            disabled.setStatus(StepExecutionStatus.SKIPPED);
            disabled.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(disabled);
            return InvocationOutcome.normal(disabled);
        }

        if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
            StepExecutionResult cancelled = buildBaseResult(nodeContext, retryNode, 1L);
            cancelled.setStatus(StepExecutionStatus.CANCELLED);
            cancelled.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            cancelled.setErrorMessage(flowContext.getGuard().cancellationReason()
                    .orElse(flowContext.getGuard().fencingReason().orElse("Execution cancelled")));
            flowContext.getTelemetrySink().onInvocationCompleted(cancelled);
            return InvocationOutcome.cancelled(cancelled);
        }

        RetryPolicy policy = retryNode.getPolicy() != null ? retryNode.getPolicy() : new RetryPolicy();
        int maxAttempts = policy.getMaxAttempts();
        long backoffMs = policy.getBackoffMs();

        if (maxAttempts < 1 || maxAttempts > MAX_ATTEMPTS_LIMIT) {
            StepExecutionResult err = buildErrorResult(nodeContext, retryNode, 1,
                    "INVALID_RETRY_POLICY", "INVALID_RETRY_MAX_ATTEMPTS",
                    "Retry maxAttempts must be between 1 and " + MAX_ATTEMPTS_LIMIT + ", got: " + maxAttempts);
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }
        if (backoffMs < 0L || backoffMs > MAX_BACKOFF_MS) {
            StepExecutionResult err = buildErrorResult(nodeContext, retryNode, 1,
                    "INVALID_RETRY_POLICY", "INVALID_RETRY_BACKOFF",
                    "Retry backoffMs must be between 0 and " + MAX_BACKOFF_MS + ", got: " + backoffMs);
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        // Revision 1: RUNNING (emitted before child attempts for parent_invocation_id FK order)
        StepExecutionResult running = buildBaseResult(nodeContext, retryNode, 1L);
        running.setStatus(StepExecutionStatus.RUNNING);
        flowContext.getTelemetrySink().onInvocationStarted(running);

        StepExecutionResult parentResult = buildBaseResult(nodeContext, retryNode, 2L);
        flowContext.getRecordedResults().add(parentResult);

        long startNano = System.nanoTime();
        boolean prevAbortFailure = flowContext.isAbortedByFailure();
        boolean prevAbortError = flowContext.isAbortedByError();
        String prevFailMsg = flowContext.getFailureMessage();
        String prevFailInvId = flowContext.getFailedInvocationId();
        Integer prevFailSeq = flowContext.getFailedExecutionSeq();

        String lastFailureMessage = null;
        String lastErrorCode = null;
        int attemptsExecuted = 0;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
                parentResult.setAttemptNumber(attempt);
                parentResult.setStatus(StepExecutionStatus.CANCELLED);
                parentResult.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
                parentResult.setErrorMessage(flowContext.getGuard().cancellationReason()
                        .orElse(flowContext.getGuard().fencingReason().orElse("Retry cancelled")));
                parentResult.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                return InvocationOutcome.cancelled(null);
            }
            if (flowContext.isDeadlineExceeded()) {
                parentResult.setAttemptNumber(attempt);
                parentResult.setStatus(StepExecutionStatus.ERROR);
                parentResult.setErrorCode("DEADLINE_EXCEEDED");
                parentResult.setErrorMessage("Execution deadline exceeded before retry attempt " + attempt);
                parentResult.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                return InvocationOutcome.abortFailed(null);
            }

            attemptsExecuted = attempt;
            flowContext.restoreAbortState(false, false, null, null, null);
            int recordedStartIdx = flowContext.getRecordedResults().size();

            flowContext.getVariableStack().pushLocalScope();
            FlowControlSignal signal;
            try {
                signal = engine.executeSequence(
                        retryNode.getNodes(),
                        nodeContext.getExecutionPath() + ".nodes",
                        nodeContext.getDepth() + 1,
                        invocationId,
                        nodeContext.getComponentId(),
                        nodeContext.getLoopIteration(),
                        attempt,
                        flowContext
                );
            } finally {
                flowContext.getVariableStack().popLocalScope();
            }

            if (signal == FlowControlSignal.NORMAL) {
                flowContext.restoreAbortState(prevAbortFailure, prevAbortError, prevFailMsg, prevFailInvId, prevFailSeq);
                parentResult.setAttemptNumber(attempt);
                parentResult.setStatus(StepExecutionStatus.PASSED);
                parentResult.setDiagnostic("Retry succeeded on attempt " + attempt + "/" + maxAttempts
                        + " (backoffMs=" + backoffMs + ", exponential=" + policy.isExponentialBackoff() + ")");
                parentResult.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                return InvocationOutcome.normal(null);
            }

            if (signal == FlowControlSignal.BREAK_LOOP || signal == FlowControlSignal.CONTINUE_LOOP) {
                flowContext.restoreAbortState(prevAbortFailure, prevAbortError, prevFailMsg, prevFailInvId, prevFailSeq);
                parentResult.setAttemptNumber(attempt);
                parentResult.setStatus(StepExecutionStatus.PASSED);
                parentResult.setDiagnostic("Retry exited on attempt " + attempt + " via " + signal);
                parentResult.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                return signal == FlowControlSignal.BREAK_LOOP
                        ? InvocationOutcome.breakLoop(null)
                        : InvocationOutcome.continueLoop(null);
            }

            StepExecutionResult failedChild = findLastFailedChild(flowContext.getRecordedResults(), recordedStartIdx);
            lastFailureMessage = failedChild != null && failedChild.getErrorMessage() != null
                    ? failedChild.getErrorMessage()
                    : flowContext.getFailureMessage();
            lastErrorCode = failedChild != null ? failedChild.getErrorCode() : null;

            if (signal == FlowControlSignal.CANCELLED) {
                parentResult.setAttemptNumber(attempt);
                parentResult.setStatus(StepExecutionStatus.CANCELLED);
                parentResult.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
                parentResult.setErrorMessage(lastFailureMessage);
                parentResult.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                return InvocationOutcome.cancelled(null);
            }

            if (FatalFailureClassifier.isFatal(failedChild, flowContext)) {
                parentResult.setAttemptNumber(attempt);
                parentResult.setStatus(StepExecutionStatus.ERROR);
                parentResult.setErrorCode(lastErrorCode != null ? lastErrorCode : "FATAL_EXECUTION_ERROR");
                parentResult.setErrorMessage("Fatal failure bypassed retry on attempt " + attempt + ": " + lastFailureMessage);
                parentResult.setDiagnostic("Retry aborted immediately due to fatal error (" + parentResult.getErrorCode() + ")");
                parentResult.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                return InvocationOutcome.abortFailed(null);
            }

            if (!matchesRetryReasons(policy.getRetryOnReasons(), lastErrorCode, lastFailureMessage)) {
                parentResult.setAttemptNumber(attempt);
                parentResult.setStatus(StepExecutionStatus.FAILED);
                parentResult.setErrorCode(lastErrorCode);
                parentResult.setErrorMessage(lastFailureMessage);
                parentResult.setDiagnostic("Failure did not match retryOnReasons; stopped after attempt " + attempt);
                parentResult.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                return InvocationOutcome.abortFailed(null);
            }

            if (attempt < maxAttempts && backoffMs > 0L) {
                long delayMs = computeBoundedDelay(backoffMs, policy.isExponentialBackoff(), attempt, flowContext);
                if (delayMs > 0L) {
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        parentResult.setAttemptNumber(attempt);
                        parentResult.setStatus(StepExecutionStatus.CANCELLED);
                        parentResult.setSkipReason("EXECUTION_CANCELLED");
                        parentResult.setErrorMessage("Retry backoff interrupted");
                        parentResult.setDurationMs(elapsedMs(startNano));
                        flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                        return InvocationOutcome.cancelled(null);
                    }
                }
            }
        }

        // Exhausted all attempts
        parentResult.setAttemptNumber(attemptsExecuted);
        parentResult.setStatus(flowContext.isAbortedByError() ? StepExecutionStatus.ERROR : StepExecutionStatus.FAILED);
        parentResult.setErrorCode(lastErrorCode != null ? lastErrorCode : "RETRY_EXHAUSTED");
        parentResult.setErrorMessage("Retry exhausted after " + attemptsExecuted + "/" + maxAttempts
                + " attempts: " + (lastFailureMessage != null ? lastFailureMessage : "Unknown failure"));
        parentResult.setDiagnostic("Exhausted " + maxAttempts + " retry attempt(s)");
        StepFailureDetails details = new StepFailureDetails();
        details.setErrorCategory("RETRY_EXHAUSTED");
        details.setDiagnosticCode(parentResult.getErrorCode());
        details.setMessage(parentResult.getErrorMessage());
        parentResult.setFailureDetails(details);
        parentResult.setDurationMs(elapsedMs(startNano));
        flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
        return InvocationOutcome.abortFailed(null);
    }

    private long computeBoundedDelay(
            long baseBackoffMs,
            boolean exponential,
            int attempt,
            FlowExecutionContext flowContext
    ) {
        long computed = baseBackoffMs;
        if (exponential && attempt > 1) {
            int shift = Math.min(attempt - 1, 10);
            computed = baseBackoffMs * (1L << shift);
        }
        computed = Math.min(computed, MAX_BACKOFF_MS);
        long remainingExecMs = flowContext.getRemainingDeadlineMs();
        if (remainingExecMs <= 0L) {
            return 0L;
        }
        return Math.min(computed, remainingExecMs);
    }

    private boolean matchesRetryReasons(List<String> retryOnReasons, String errorCode, String errorMessage) {
        if (retryOnReasons == null || retryOnReasons.isEmpty()) {
            return true;
        }
        for (String reason : retryOnReasons) {
            if (reason == null || reason.isBlank()) continue;
            if (errorCode != null && errorCode.equalsIgnoreCase(reason.trim())) {
                return true;
            }
            if (errorMessage != null && errorMessage.toLowerCase().contains(reason.trim().toLowerCase())) {
                return true;
            }
        }
        return false;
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

    private StepExecutionResult buildErrorResult(
            NodeExecutionContext ctx,
            RetryNode node,
            int attempt,
            String category,
            String code,
            String msg
    ) {
        StepExecutionResult err = buildBaseResult(ctx, node, 2L);
        err.setAttemptNumber(attempt);
        err.setStatus(StepExecutionStatus.ERROR);
        err.setErrorCode(code);
        err.setErrorMessage(msg);
        StepFailureDetails details = new StepFailureDetails();
        details.setErrorCategory(category);
        details.setDiagnosticCode(code);
        details.setMessage(msg);
        err.setFailureDetails(details);
        return err;
    }

    private StepExecutionResult buildBaseResult(NodeExecutionContext ctx, RetryNode node, long rev) {
        FlowExecutionContext fc = ctx.getFlowContext();
        StepExecutionResult r = new StepExecutionResult(
                node.getId(),
                ctx.getExecutionSeq(),
                node.getName() != null && !node.getName().isBlank() ? node.getName() : "Retry Block",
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
        r.setNodeType(NodeType.RETRY);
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
