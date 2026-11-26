package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.LoopNode;
import com.openautomate.model.flow.LoopType;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.VariableScope;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Executes {@link LoopNode} ({@code WHILE}, {@code REPEAT_UNTIL}, {@code FOR_COUNT}, {@code FOR_EACH})
 * with mandatory iteration bounds, per-iteration local scopes, cancellation/fencing/deadline guards,
 * and {@code BREAK_LOOP} / {@code CONTINUE_LOOP} handling.
 */
public class LoopNodeExecutor implements NodeExecutor {

    public static final int DEFAULT_MAX_ITERATIONS = 100;
    public static final int HARD_MAX_ITERATIONS = 1000;

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ConditionEvaluator conditionEvaluator;

    public LoopNodeExecutor(ConditionEvaluator conditionEvaluator) {
        if (conditionEvaluator == null) {
            throw new IllegalArgumentException("ConditionEvaluator cannot be null");
        }
        this.conditionEvaluator = conditionEvaluator;
    }

    @Override
    public NodeType supportedType() {
        return NodeType.LOOP;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        LoopNode loopNode = (LoopNode) nodeContext.getNode();
        String invocationId = nodeContext.getInvocationId();

        if (loopNode.isDisabled()) {
            StepExecutionResult disabled = buildBaseResult(nodeContext, loopNode, 1L);
            disabled.setStatus(StepExecutionStatus.SKIPPED);
            disabled.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(disabled);
            return InvocationOutcome.normal(disabled);
        }

        if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
            StepExecutionResult cancelled = buildBaseResult(nodeContext, loopNode, 1L);
            cancelled.setStatus(StepExecutionStatus.CANCELLED);
            cancelled.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            cancelled.setErrorMessage(flowContext.getGuard().cancellationReason()
                    .orElse(flowContext.getGuard().fencingReason().orElse("Execution cancelled")));
            flowContext.getTelemetrySink().onInvocationCompleted(cancelled);
            return InvocationOutcome.cancelled(cancelled);
        }

        if (loopNode.getLoopType() == null) {
            StepExecutionResult err = buildErrorResult(nodeContext, loopNode, "INVALID_LOOP_PARAMETER",
                    "LOOP_TYPE_MISSING", "LoopNode requires a loopType");
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        int effectiveMax = loopNode.getMaxIterations() != null ? loopNode.getMaxIterations() : DEFAULT_MAX_ITERATIONS;
        if (effectiveMax < 1 || effectiveMax > HARD_MAX_ITERATIONS) {
            StepExecutionResult err = buildErrorResult(nodeContext, loopNode, "INVALID_LOOP_PARAMETER",
                    "INVALID_MAX_ITERATIONS",
                    "Loop maxIterations must be between 1 and " + HARD_MAX_ITERATIONS + ", got: " + effectiveMax);
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        if ((loopNode.getLoopType() == LoopType.WHILE || loopNode.getLoopType() == LoopType.REPEAT_UNTIL)
                && loopNode.getCondition() == null) {
            StepExecutionResult err = buildErrorResult(nodeContext, loopNode, "INVALID_LOOP_PARAMETER",
                    "LOOP_CONDITION_MISSING", loopNode.getLoopType() + " loop requires a condition");
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        List<Object> forEachItems = null;
        if (loopNode.getLoopType() == LoopType.FOR_EACH) {
            if (loopNode.getItemVariable() == null || loopNode.getItemVariable().isBlank()) {
                StepExecutionResult err = buildErrorResult(nodeContext, loopNode, "INVALID_LOOP_PARAMETER",
                        "LOOP_ITEM_VARIABLE_MISSING", "FOR_EACH loop requires itemVariable");
                flowContext.getTelemetrySink().onInvocationCompleted(err);
                return InvocationOutcome.abortFailed(err);
            }
            if (loopNode.getCollectionVariable() == null || loopNode.getCollectionVariable().isBlank()) {
                StepExecutionResult err = buildErrorResult(nodeContext, loopNode, "INVALID_LOOP_PARAMETER",
                        "LOOP_COLLECTION_MISSING", "FOR_EACH loop requires collectionVariable");
                flowContext.getTelemetrySink().onInvocationCompleted(err);
                return InvocationOutcome.abortFailed(err);
            }
            try {
                forEachItems = resolveCollection(loopNode.getCollectionVariable(), flowContext);
            } catch (IllegalArgumentException ex) {
                StepExecutionResult err = buildErrorResult(nodeContext, loopNode, "INVALID_LOOP_COLLECTION",
                        "INVALID_LOOP_COLLECTION", ex.getMessage());
                flowContext.getTelemetrySink().onInvocationCompleted(err);
                return InvocationOutcome.abortFailed(err);
            }
        }

        Integer targetCount = null;
        if (loopNode.getLoopType() == LoopType.FOR_COUNT) {
            targetCount = loopNode.getCount();
            if (targetCount == null || targetCount < 0) {
                StepExecutionResult err = buildErrorResult(nodeContext, loopNode, "INVALID_LOOP_PARAMETER",
                        "INVALID_LOOP_COUNT", "FOR_COUNT loop requires non-negative count");
                flowContext.getTelemetrySink().onInvocationCompleted(err);
                return InvocationOutcome.abortFailed(err);
            }
        }

        // Revision 1: RUNNING (before child invocations for parent_invocation_id FK integrity)
        StepExecutionResult running = buildBaseResult(nodeContext, loopNode, 1L);
        running.setStatus(StepExecutionStatus.RUNNING);
        flowContext.getTelemetrySink().onInvocationStarted(running);

        StepExecutionResult parentResult = buildBaseResult(nodeContext, loopNode, 2L);
        flowContext.getRecordedResults().add(parentResult);

        long startNano = System.nanoTime();
        int iterationsExecuted = 0;
        String exitDiagnostic = null;

        while (true) {
            if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
                return cancelParent(parentResult, flowContext, startNano, iterationsExecuted);
            }
            if (flowContext.isDeadlineExceeded()) {
                return failParent(parentResult, flowContext, startNano, iterationsExecuted,
                        StepExecutionStatus.ERROR, "DEADLINE_EXCEEDED", "DEADLINE_EXCEEDED",
                        "Execution deadline exceeded during " + loopNode.getLoopType() + " loop after " + iterationsExecuted + " iteration(s)");
            }

            if (loopNode.getLoopType() == LoopType.WHILE) {
                ConditionEvaluationResult eval = conditionEvaluator.evaluate(loopNode.getCondition(), flowContext);
                if (eval.isError()) {
                    return failParent(parentResult, flowContext, startNano, iterationsExecuted,
                            StepExecutionStatus.ERROR,
                            eval.getErrorCategory() != null ? eval.getErrorCategory() : "CONDITION_EVALUATION_ERROR",
                            eval.getDiagnosticCode() != null ? eval.getDiagnosticCode() : "CONDITION_EVALUATION_ERROR",
                            eval.getErrorMessage() != null ? eval.getErrorMessage() : "WHILE condition evaluation failed");
                }
                if (!eval.matched()) {
                    exitDiagnostic = "WHILE condition evaluated FALSE after " + iterationsExecuted + " iteration(s)";
                    break;
                }
                if (iterationsExecuted >= effectiveMax) {
                    return failParent(parentResult, flowContext, startNano, iterationsExecuted,
                            StepExecutionStatus.FAILED, "LOOP_LIMIT_EXCEEDED", "MAX_ITERATIONS_EXCEEDED",
                            "WHILE loop exceeded maxIterations (" + effectiveMax + ")");
                }
            } else if (loopNode.getLoopType() == LoopType.FOR_EACH) {
                if (iterationsExecuted >= forEachItems.size()) {
                    exitDiagnostic = "FOR_EACH completed " + iterationsExecuted + " item(s)";
                    break;
                }
                if (iterationsExecuted >= effectiveMax) {
                    return failParent(parentResult, flowContext, startNano, iterationsExecuted,
                            StepExecutionStatus.FAILED, "LOOP_LIMIT_EXCEEDED", "MAX_ITERATIONS_EXCEEDED",
                            "FOR_EACH loop exceeded maxIterations (" + effectiveMax + ")");
                }
            } else if (loopNode.getLoopType() == LoopType.FOR_COUNT) {
                if (iterationsExecuted >= targetCount) {
                    exitDiagnostic = "FOR_COUNT completed " + iterationsExecuted + " iteration(s)";
                    break;
                }
                if (iterationsExecuted >= effectiveMax) {
                    return failParent(parentResult, flowContext, startNano, iterationsExecuted,
                            StepExecutionStatus.FAILED, "LOOP_LIMIT_EXCEEDED", "MAX_ITERATIONS_EXCEEDED",
                            "FOR_COUNT loop exceeded maxIterations (" + effectiveMax + ")");
                }
            }

            int currentIteration = iterationsExecuted + 1;
            iterationsExecuted = currentIteration;

            flowContext.getVariableStack().pushLocalScope();
            if (loopNode.getLoopType() == LoopType.FOR_EACH) {
                Object itemVal = forEachItems.get(currentIteration - 1);
                flowContext.getVariableStack().set(
                        loopNode.getItemVariable().trim(),
                        itemVal != null ? String.valueOf(itemVal) : "",
                        VariableScope.LOCAL
                );
            }
            if (loopNode.getIndexVariable() != null && !loopNode.getIndexVariable().isBlank()) {
                flowContext.getVariableStack().set(
                        loopNode.getIndexVariable().trim(),
                        String.valueOf(currentIteration - 1),
                        VariableScope.LOCAL
                );
            }

            FlowControlSignal bodySignal;
            try {
                bodySignal = engine.executeSequence(
                        loopNode.getBodyNodes(),
                        nodeContext.getExecutionPath() + ".bodyNodes",
                        nodeContext.getDepth() + 1,
                        invocationId,
                        nodeContext.getComponentId(),
                        currentIteration,
                        nodeContext.getAttemptNumber(),
                        flowContext
                );
            } finally {
                flowContext.getVariableStack().popLocalScope();
            }

            if (bodySignal == FlowControlSignal.CANCELLED) {
                return cancelParent(parentResult, flowContext, startNano, iterationsExecuted);
            }
            if (bodySignal == FlowControlSignal.ABORT_FAILED) {
                StepExecutionStatus status = flowContext.isAbortedByError() ? StepExecutionStatus.ERROR : StepExecutionStatus.FAILED;
                parentResult.setLoopIteration(iterationsExecuted);
                parentResult.setStatus(status);
                parentResult.setErrorMessage(flowContext.getFailureMessage());
                parentResult.setDurationMs(elapsedMs(startNano));
                flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
                return InvocationOutcome.abortFailed(null);
            }
            if (bodySignal == FlowControlSignal.BREAK_LOOP) {
                exitDiagnostic = loopNode.getLoopType() + " exited via BREAK on iteration " + iterationsExecuted;
                break;
            }
            // bodySignal == NORMAL or CONTINUE_LOOP -> proceed to post-check (for REPEAT_UNTIL) or next iteration
            if (loopNode.getLoopType() == LoopType.REPEAT_UNTIL) {
                if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
                    return cancelParent(parentResult, flowContext, startNano, iterationsExecuted);
                }
                if (flowContext.isDeadlineExceeded()) {
                    return failParent(parentResult, flowContext, startNano, iterationsExecuted,
                            StepExecutionStatus.ERROR, "DEADLINE_EXCEEDED", "DEADLINE_EXCEEDED",
                            "Execution deadline exceeded during REPEAT_UNTIL post-condition after " + iterationsExecuted + " iteration(s)");
                }
                ConditionEvaluationResult postEval = conditionEvaluator.evaluate(loopNode.getCondition(), flowContext);
                if (postEval.isError()) {
                    return failParent(parentResult, flowContext, startNano, iterationsExecuted,
                            StepExecutionStatus.ERROR,
                            postEval.getErrorCategory() != null ? postEval.getErrorCategory() : "CONDITION_EVALUATION_ERROR",
                            postEval.getDiagnosticCode() != null ? postEval.getDiagnosticCode() : "CONDITION_EVALUATION_ERROR",
                            postEval.getErrorMessage() != null ? postEval.getErrorMessage() : "REPEAT_UNTIL condition evaluation failed");
                }
                if (postEval.matched()) {
                    exitDiagnostic = "REPEAT_UNTIL condition satisfied after " + iterationsExecuted + " iteration(s)";
                    break;
                }
                if (iterationsExecuted >= effectiveMax) {
                    return failParent(parentResult, flowContext, startNano, iterationsExecuted,
                            StepExecutionStatus.FAILED, "LOOP_LIMIT_EXCEEDED", "MAX_ITERATIONS_EXCEEDED",
                            "REPEAT_UNTIL loop exceeded maxIterations (" + effectiveMax + ")");
                }
            }
        }

        parentResult.setLoopIteration(iterationsExecuted);
        parentResult.setStatus(StepExecutionStatus.PASSED);
        parentResult.setDiagnostic(exitDiagnostic);
        parentResult.setDurationMs(elapsedMs(startNano));
        flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
        return InvocationOutcome.normal(null);
    }

    private List<Object> resolveCollection(String rawCollectionRef, FlowExecutionContext flowContext) {
        String trimmed = rawCollectionRef.trim();
        Object resolved;
        if (trimmed.startsWith("${") && trimmed.endsWith("}") && trimmed.length() > 3) {
            String varName = trimmed.substring(2, trimmed.length() - 1).trim();
            resolved = flowContext.getVariableStack().get(varName);
        } else if (trimmed.startsWith("[")) {
            resolved = trimmed;
        } else {
            resolved = flowContext.getVariableStack().get(trimmed);
        }

        if (resolved == null) {
            throw new IllegalArgumentException("FOR_EACH collection variable '" + rawCollectionRef + "' is null or undefined");
        }
        if (resolved instanceof Collection<?> col) {
            return new ArrayList<>(col);
        }
        if (resolved.getClass().isArray()) {
            int len = Array.getLength(resolved);
            List<Object> items = new ArrayList<>(len);
            for (int i = 0; i < len; i++) {
                items.add(Array.get(resolved, i));
            }
            return items;
        }
        if (resolved instanceof String str) {
            String s = str.trim();
            if (s.isEmpty()) {
                return List.of();
            }
            if (s.startsWith("[")) {
                try {
                    return OBJECT_MAPPER.readValue(s, new TypeReference<List<Object>>() {});
                } catch (Exception ex) {
                    throw new IllegalArgumentException("FOR_EACH collection JSON array is invalid: " + ex.getMessage(), ex);
                }
            }
            String[] parts = s.split(",");
            List<Object> items = new ArrayList<>(parts.length);
            for (String p : parts) {
                items.add(p.trim());
            }
            return items;
        }
        throw new IllegalArgumentException("FOR_EACH collection '" + rawCollectionRef + "' is not iterable (type: "
                + resolved.getClass().getSimpleName() + ")");
    }

    private InvocationOutcome cancelParent(
            StepExecutionResult parentResult,
            FlowExecutionContext flowContext,
            long startNano,
            int iterationsExecuted
    ) {
        parentResult.setLoopIteration(iterationsExecuted);
        parentResult.setStatus(StepExecutionStatus.CANCELLED);
        parentResult.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
        parentResult.setErrorMessage(flowContext.getGuard().cancellationReason()
                .orElse(flowContext.getGuard().fencingReason().orElse(
                        flowContext.getFailureMessage() != null ? flowContext.getFailureMessage() : "Loop cancelled")));
        parentResult.setDurationMs(elapsedMs(startNano));
        flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
        return InvocationOutcome.cancelled(null);
    }

    private InvocationOutcome failParent(
            StepExecutionResult parentResult,
            FlowExecutionContext flowContext,
            long startNano,
            int iterationsExecuted,
            StepExecutionStatus status,
            String category,
            String code,
            String message
    ) {
        if (status == StepExecutionStatus.ERROR) {
            flowContext.setAbortedByError(true);
        } else {
            flowContext.setAbortedByFailure(true);
        }
        flowContext.setFailureMessage(message);
        flowContext.setFailedInvocationId(parentResult.getInvocationId());
        flowContext.setFailedExecutionSeq(parentResult.getExecutionSeq());

        parentResult.setLoopIteration(iterationsExecuted);
        parentResult.setStatus(status);
        parentResult.setErrorCode(code);
        parentResult.setErrorMessage(message);
        StepFailureDetails details = new StepFailureDetails();
        details.setErrorCategory(category);
        details.setDiagnosticCode(code);
        details.setMessage(message);
        parentResult.setFailureDetails(details);
        parentResult.setDurationMs(elapsedMs(startNano));
        flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
        return InvocationOutcome.abortFailed(null);
    }

    private StepExecutionResult buildErrorResult(
            NodeExecutionContext ctx,
            LoopNode node,
            String category,
            String code,
            String msg
    ) {
        StepExecutionResult err = buildBaseResult(ctx, node, 2L);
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

    private StepExecutionResult buildBaseResult(NodeExecutionContext ctx, LoopNode node, long rev) {
        FlowExecutionContext fc = ctx.getFlowContext();
        StepExecutionResult r = new StepExecutionResult(
                node.getId(),
                ctx.getExecutionSeq(),
                node.getName() != null && !node.getName().isBlank()
                        ? node.getName()
                        : (node.getLoopType() != null ? node.getLoopType().name() + " Loop" : "Loop"),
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
        r.setNodeType(NodeType.LOOP);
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
