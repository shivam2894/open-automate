package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.WaitNode;

import java.util.UUID;

/**
 * Executes {@link WaitNode} (WAIT_UNTIL) by polling a {@link ConditionEvaluator}
 * with bounded timeout, bounded poll interval, tri-state error handling, and
 * strict respect for cancellation, worker fencing, and enclosing execution deadlines.
 */
public class WaitNodeExecutor implements NodeExecutor {

    public static final int DEFAULT_TIMEOUT_MS = 10_000;
    public static final int MAX_TIMEOUT_MS = 3_600_000;
    public static final int DEFAULT_POLL_INTERVAL_MS = 250;
    public static final int MIN_POLL_INTERVAL_MS = 50;
    public static final int MAX_POLL_INTERVAL_MS = 5_000;

    private final ConditionEvaluator conditionEvaluator;

    public WaitNodeExecutor(ConditionEvaluator conditionEvaluator) {
        if (conditionEvaluator == null) {
            throw new IllegalArgumentException("ConditionEvaluator cannot be null");
        }
        this.conditionEvaluator = conditionEvaluator;
    }

    @Override
    public NodeType supportedType() {
        return NodeType.WAIT;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        WaitNode waitNode = (WaitNode) nodeContext.getNode();

        if (waitNode.isDisabled()) {
            StepExecutionResult disabled = buildBaseResult(nodeContext, waitNode, 1L);
            disabled.setStatus(StepExecutionStatus.SKIPPED);
            disabled.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(disabled);
            return InvocationOutcome.normal(disabled);
        }

        if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
            return cancelledOutcome(nodeContext, waitNode, flowContext,
                    flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED",
                    flowContext.getGuard().cancellationReason()
                            .orElse(flowContext.getGuard().fencingReason().orElse("Execution cancelled")));
        }

        int rawTimeout = waitNode.getTimeoutMs() != null ? waitNode.getTimeoutMs() : DEFAULT_TIMEOUT_MS;
        int rawPoll = waitNode.getPollIntervalMs() != null ? waitNode.getPollIntervalMs() : DEFAULT_POLL_INTERVAL_MS;

        if (rawTimeout <= 0 || rawTimeout > MAX_TIMEOUT_MS) {
            StepExecutionResult err = buildErrorResult(nodeContext, waitNode,
                    "INVALID_WAIT_PARAMETER", "INVALID_WAIT_TIMEOUT",
                    "WaitNode timeoutMs must be between 1 and " + MAX_TIMEOUT_MS + ", got: " + rawTimeout);
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }
        if (rawPoll < MIN_POLL_INTERVAL_MS || rawPoll > MAX_POLL_INTERVAL_MS) {
            StepExecutionResult err = buildErrorResult(nodeContext, waitNode,
                    "INVALID_WAIT_PARAMETER", "INVALID_WAIT_POLL_INTERVAL",
                    "WaitNode pollIntervalMs must be between " + MIN_POLL_INTERVAL_MS + " and " + MAX_POLL_INTERVAL_MS + ", got: " + rawPoll);
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }
        if (waitNode.getCondition() == null) {
            StepExecutionResult err = buildErrorResult(nodeContext, waitNode,
                    "INVALID_WAIT_PARAMETER", "WAIT_CONDITION_MISSING",
                    "WaitNode requires a condition");
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        StepExecutionResult running = buildBaseResult(nodeContext, waitNode, 1L);
        running.setStatus(StepExecutionStatus.RUNNING);
        flowContext.getTelemetrySink().onInvocationStarted(running);

        long startNano = System.nanoTime();
        long waitDeadlineNano = startNano + (rawTimeout * 1_000_000L);
        int pollCount = 0;
        ConditionEvaluationResult lastEval = null;

        while (true) {
            if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
                return cancelledOutcome(nodeContext, waitNode, flowContext,
                        flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED",
                        flowContext.getGuard().cancellationReason()
                                .orElse(flowContext.getGuard().fencingReason().orElse("Wait cancelled")));
            }
            if (flowContext.isDeadlineExceeded()) {
                StepExecutionResult deadlineErr = buildErrorResult(nodeContext, waitNode,
                        "DEADLINE_EXCEEDED", "DEADLINE_EXCEEDED",
                        "Execution deadline exceeded during WAIT_UNTIL after " + pollCount + " poll(s)");
                deadlineErr.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(deadlineErr);
                return InvocationOutcome.abortFailed(deadlineErr);
            }

            pollCount += 1;
            lastEval = conditionEvaluator.evaluate(waitNode.getCondition(), flowContext);

            if (lastEval.isError()) {
                StepExecutionResult err = buildErrorResult(nodeContext, waitNode,
                        lastEval.getErrorCategory() != null ? lastEval.getErrorCategory() : "CONDITION_EVALUATION_ERROR",
                        lastEval.getDiagnosticCode() != null ? lastEval.getDiagnosticCode() : "CONDITION_EVALUATION_ERROR",
                        lastEval.getErrorMessage() != null ? lastEval.getErrorMessage() : "Condition evaluation error during WAIT_UNTIL");
                err.setConditionOutcome(false);
                err.setConditionSummary(lastEval.getSummary());
                err.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(err);
                return InvocationOutcome.abortFailed(err);
            }

            if (lastEval.matched()) {
                StepExecutionResult passed = buildBaseResult(nodeContext, waitNode, 2L);
                passed.setStatus(StepExecutionStatus.PASSED);
                passed.setConditionOutcome(true);
                passed.setConditionSummary(lastEval.getSummary());
                passed.setDiagnostic("WAIT_UNTIL satisfied after " + pollCount + " poll(s): " + lastEval.getSummary());
                passed.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(passed);
                return InvocationOutcome.normal(passed);
            }

            long remainingWaitMs = (waitDeadlineNano - System.nanoTime()) / 1_000_000L;
            long remainingExecMs = flowContext.getRemainingDeadlineMs();
            long remainingMs = Math.min(remainingWaitMs, remainingExecMs);

            if (remainingMs <= 0L) {
                boolean causedByExecDeadline = remainingExecMs <= remainingWaitMs && remainingExecMs <= 0L;
                StepExecutionResult timeoutRes = buildBaseResult(nodeContext, waitNode, 2L);
                timeoutRes.setStatus(causedByExecDeadline ? StepExecutionStatus.ERROR : StepExecutionStatus.FAILED);
                timeoutRes.setConditionOutcome(false);
                timeoutRes.setConditionSummary(lastEval.getSummary());
                String code = causedByExecDeadline ? "DEADLINE_EXCEEDED" : "WAIT_TIMEOUT";
                String msg = causedByExecDeadline
                        ? "Execution deadline exceeded while waiting (" + pollCount + " polls)"
                        : "WAIT_UNTIL timed out after " + rawTimeout + "ms (" + pollCount + " polls): " + lastEval.getSummary();
                timeoutRes.setErrorCode(code);
                timeoutRes.setErrorMessage(msg);
                StepFailureDetails details = new StepFailureDetails();
                details.setErrorCategory(causedByExecDeadline ? "DEADLINE_EXCEEDED" : "WAIT_TIMEOUT");
                details.setDiagnosticCode(code);
                details.setMessage(msg);
                timeoutRes.setFailureDetails(details);
                timeoutRes.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(timeoutRes);
                return InvocationOutcome.abortFailed(timeoutRes);
            }

            long sleepMs = Math.min(rawPoll, remainingMs);
            try {
                Thread.sleep(Math.max(1L, sleepMs));
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return cancelledOutcome(nodeContext, waitNode, flowContext,
                        "EXECUTION_CANCELLED", "WAIT_UNTIL interrupted");
            }
        }
    }

    private InvocationOutcome cancelledOutcome(
            NodeExecutionContext nodeContext,
            WaitNode waitNode,
            FlowExecutionContext flowContext,
            String skipReason,
            String message
    ) {
        StepExecutionResult cancelled = buildBaseResult(nodeContext, waitNode, 2L);
        cancelled.setStatus(StepExecutionStatus.CANCELLED);
        cancelled.setSkipReason(skipReason);
        cancelled.setErrorMessage(message);
        flowContext.getTelemetrySink().onInvocationCompleted(cancelled);
        return InvocationOutcome.cancelled(cancelled);
    }

    private StepExecutionResult buildErrorResult(
            NodeExecutionContext nodeContext,
            WaitNode waitNode,
            String category,
            String code,
            String message
    ) {
        StepExecutionResult err = buildBaseResult(nodeContext, waitNode, 2L);
        err.setStatus(StepExecutionStatus.ERROR);
        err.setErrorCode(code);
        err.setErrorMessage(message);
        StepFailureDetails details = new StepFailureDetails();
        details.setErrorCategory(category);
        details.setDiagnosticCode(code);
        details.setMessage(message);
        err.setFailureDetails(details);
        return err;
    }

    private StepExecutionResult buildBaseResult(NodeExecutionContext ctx, WaitNode node, long rev) {
        FlowExecutionContext fc = ctx.getFlowContext();
        StepExecutionResult r = new StepExecutionResult(
                node.getId(),
                ctx.getExecutionSeq(),
                node.getName() != null && !node.getName().isBlank() ? node.getName() : "Wait Until",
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
        r.setNodeType(NodeType.WAIT);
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
