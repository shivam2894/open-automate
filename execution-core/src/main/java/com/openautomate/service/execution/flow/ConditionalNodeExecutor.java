package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.ConditionalBranch;
import com.openautomate.model.flow.ConditionalNode;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.TestNode;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Executes {@link ConditionalNode} (IF / ELSE IF / ELSE) blocks with deterministic single-branch
 * selection, tri-state evaluation error handling, bounded {@code BRANCH_NOT_TAKEN} telemetry,
 * and nested conditional support up to {@link #MAX_NESTING_DEPTH}.
 */
public class ConditionalNodeExecutor implements NodeExecutor {

    public static final int MAX_NESTING_DEPTH = 5;

    private final ConditionEvaluator conditionEvaluator;

    public ConditionalNodeExecutor(ConditionEvaluator conditionEvaluator) {
        if (conditionEvaluator == null) {
            throw new IllegalArgumentException("ConditionEvaluator cannot be null");
        }
        this.conditionEvaluator = conditionEvaluator;
    }

    @Override
    public NodeType supportedType() {
        return NodeType.CONDITIONAL;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        ConditionalNode conditionalNode = (ConditionalNode) nodeContext.getNode();
        String invocationId = nodeContext.getInvocationId();
        int depth = nodeContext.getDepth();

        if (conditionalNode.isDisabled()) {
            StepExecutionResult disabled = buildBaseResult(nodeContext, conditionalNode, 1L);
            disabled.setStatus(StepExecutionStatus.SKIPPED);
            disabled.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(disabled);
            return InvocationOutcome.normal(disabled);
        }

        if (depth > MAX_NESTING_DEPTH) {
            StepExecutionResult depthError = buildErrorResult(
                    nodeContext,
                    conditionalNode,
                    null,
                    "INVALID_CONDITION_PARAMETER",
                    "MAX_NESTING_DEPTH_EXCEEDED",
                    "Conditional nesting depth " + depth + " exceeds maximum allowed depth of " + MAX_NESTING_DEPTH,
                    "Nesting depth " + depth + " exceeds max " + MAX_NESTING_DEPTH
            );
            flowContext.getTelemetrySink().onInvocationCompleted(depthError);
            return InvocationOutcome.abortFailed(depthError);
        }

        if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
            StepExecutionResult cancelled = buildBaseResult(nodeContext, conditionalNode, 1L);
            cancelled.setStatus(StepExecutionStatus.CANCELLED);
            cancelled.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            cancelled.setErrorMessage(
                    flowContext.getGuard().cancellationReason()
                            .orElse(flowContext.getGuard().fencingReason().orElse("Execution was cancelled")));
            flowContext.getTelemetrySink().onInvocationCompleted(cancelled);
            return InvocationOutcome.cancelled(cancelled);
        }

        List<ConditionalBranch> branches = conditionalNode.getBranches();
        if (branches == null || branches.isEmpty()) {
            StepExecutionResult emptyError = buildErrorResult(
                    nodeContext,
                    conditionalNode,
                    null,
                    "INVALID_CONDITION_PARAMETER",
                    "CONDITIONAL_NO_BRANCHES",
                    "ConditionalNode '" + conditionalNode.getId() + "' has no IF/ELSE_IF branches",
                    "Conditional node has no branches"
            );
            flowContext.getTelemetrySink().onInvocationCompleted(emptyError);
            return InvocationOutcome.abortFailed(emptyError);
        }

        // Revision 1: RUNNING
        StepExecutionResult runningEvent = buildBaseResult(nodeContext, conditionalNode, 1L);
        runningEvent.setStatus(StepExecutionStatus.RUNNING);
        flowContext.getTelemetrySink().onInvocationStarted(runningEvent);

        long startNano = System.nanoTime();
        int matchedBranchIndex = -1;
        String selectedBranchKey = null;
        boolean matchedOutcome = false;
        List<String> evaluatedSummaries = new ArrayList<>();

        for (int i = 0; i < branches.size(); i++) {
            if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
                StepExecutionResult cancelled = buildBaseResult(nodeContext, conditionalNode, 2L);
                cancelled.setStatus(StepExecutionStatus.CANCELLED);
                cancelled.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
                cancelled.setErrorMessage(
                        flowContext.getGuard().cancellationReason()
                                .orElse(flowContext.getGuard().fencingReason().orElse("Execution was cancelled")));
                cancelled.setDurationMs((System.nanoTime() - startNano) / 1_000_000L);
                flowContext.getTelemetrySink().onInvocationCompleted(cancelled);
                return InvocationOutcome.cancelled(cancelled);
            }

            ConditionalBranch branch = branches.get(i);
            String bKey = resolveBranchKey(branch, i);
            ConditionEvaluationResult eval = conditionEvaluator.evaluate(
                    branch != null ? branch.getCondition() : null,
                    flowContext
            );

            if (eval.isError()) {
                StepExecutionResult evalErr = buildErrorResult(
                        nodeContext,
                        conditionalNode,
                        bKey,
                        eval.getErrorCategory(),
                        eval.getDiagnosticCode(),
                        eval.getErrorMessage(),
                        eval.getSummary()
                );
                evalErr.setInvocationRevision(2L);
                evalErr.setDurationMs((System.nanoTime() - startNano) / 1_000_000L);
                flowContext.getTelemetrySink().onInvocationCompleted(evalErr);
                return InvocationOutcome.abortFailed(evalErr);
            }

            evaluatedSummaries.add(bKey + ": " + eval.getSummary());
            if (eval.matched()) {
                matchedBranchIndex = i;
                selectedBranchKey = bKey;
                matchedOutcome = true;
                break;
            }
        }

        boolean hasElse = conditionalNode.getElseNodes() != null && !conditionalNode.getElseNodes().isEmpty();
        if (matchedBranchIndex == -1) {
            selectedBranchKey = hasElse ? "else" : "none";
            matchedOutcome = false;
        }

        String combinedSummary = String.join(" | ", evaluatedSummaries);

        // Record the ConditionalNode invocation in chronological executionSeq order BEFORE child invocations
        StepExecutionResult decisionResult = buildBaseResult(nodeContext, conditionalNode, 2L);
        decisionResult.setStatus(StepExecutionStatus.PASSED);
        decisionResult.setBranchKey(selectedBranchKey);
        decisionResult.setConditionOutcome(matchedOutcome);
        decisionResult.setConditionSummary(combinedSummary);
        decisionResult.setDurationMs((System.nanoTime() - startNano) / 1_000_000L);

        flowContext.getRecordedResults().add(decisionResult);
        flowContext.getTelemetrySink().onInvocationCompleted(decisionResult);

        // Emit bounded branch-level BRANCH_NOT_TAKEN skip markers for non-selected branches
        for (int i = 0; i < branches.size(); i++) {
            if (i == matchedBranchIndex) {
                continue;
            }
            ConditionalBranch skippedBranch = branches.get(i);
            String bKey = resolveBranchKey(skippedBranch, i);
            String label = skippedBranch != null && skippedBranch.getLabel() != null && !skippedBranch.getLabel().isBlank()
                    ? skippedBranch.getLabel()
                    : bKey;
            emitBranchNotTakenMarker(
                    nodeContext,
                    nodeContext.getExecutionPath() + ".branches[" + i + "]",
                    bKey,
                    "Branch '" + label + "' not taken",
                    flowContext
            );
        }
        if (hasElse && !"else".equals(selectedBranchKey)) {
            emitBranchNotTakenMarker(
                    nodeContext,
                    nodeContext.getExecutionPath() + ".elseNodes",
                    "else",
                    "Branch 'ELSE' not taken",
                    flowContext
            );
        }

        // Execute ONLY the selected branch
        List<TestNode> selectedNodes = null;
        String selectedContainerPath = null;
        if (matchedBranchIndex >= 0) {
            ConditionalBranch selected = branches.get(matchedBranchIndex);
            selectedNodes = selected != null ? selected.getNodes() : null;
            selectedContainerPath = nodeContext.getExecutionPath() + ".branches[" + matchedBranchIndex + "].nodes";
        } else if (hasElse) {
            selectedNodes = conditionalNode.getElseNodes();
            selectedContainerPath = nodeContext.getExecutionPath() + ".elseNodes";
        }

        if (selectedNodes != null && !selectedNodes.isEmpty()) {
            flowContext.getVariableStack().pushLocalScope();
            FlowControlSignal childSignal;
            try {
                childSignal = engine.executeSequence(
                        selectedNodes,
                        selectedContainerPath,
                        depth + 1,
                        invocationId,
                        nodeContext.getComponentId(),
                        nodeContext.getLoopIteration(),
                        nodeContext.getAttemptNumber(),
                        flowContext
                );
            } finally {
                flowContext.getVariableStack().popLocalScope();
            }
            if (childSignal == FlowControlSignal.CANCELLED) {
                return InvocationOutcome.cancelled(null);
            }
            if (childSignal == FlowControlSignal.BREAK_LOOP) {
                return InvocationOutcome.breakLoop(null);
            }
            if (childSignal == FlowControlSignal.CONTINUE_LOOP) {
                return InvocationOutcome.continueLoop(null);
            }
            if (childSignal == FlowControlSignal.ABORT_FAILED) {
                return InvocationOutcome.abortFailed(null);
            }
        }

        // decisionResult was already added to recordedResults before children for chronological executionSeq order
        return InvocationOutcome.normal(null);
    }

    private String resolveBranchKey(ConditionalBranch branch, int index) {
        if (branch != null && branch.getBranchKey() != null && !branch.getBranchKey().isBlank()) {
            return branch.getBranchKey();
        }
        return index == 0 ? "if" : "else_if_" + index;
    }

    private void emitBranchNotTakenMarker(
            NodeExecutionContext parentContext,
            String branchPath,
            String branchKey,
            String markerName,
            FlowExecutionContext flowContext
    ) {
        int seq = flowContext.nextExecutionSeq();
        String invId = flowContext.newInvocationId();
        StepExecutionResult marker = new StepExecutionResult(null, seq, markerName, null);
        marker.setInvocationId(invId);
        marker.setInvocationRevision(1L);
        marker.setEventId(UUID.randomUUID().toString());
        marker.setAuthoredNodeId(null);
        marker.setParentInvocationId(parentContext.getInvocationId());
        marker.setComponentId(parentContext.getComponentId());
        marker.setExecutionPath(branchPath);
        marker.setDepth(parentContext.getDepth() + 1);
        marker.setNodeType(NodeType.CONDITIONAL);
        marker.setBranchKey(branchKey);
        marker.setLoopIteration(parentContext.getLoopIteration());
        marker.setAttemptNumber(parentContext.getAttemptNumber());
        marker.setExecutionSeq(seq);
        marker.setStepIndex(seq);
        marker.setStatus(StepExecutionStatus.SKIPPED);
        marker.setSkipReason("BRANCH_NOT_TAKEN");
        marker.setDataIterationIndex(flowContext.getDataIterationIndex());
        marker.setClaimGeneration(flowContext.getClaimGeneration());

        flowContext.getRecordedResults().add(marker);
        flowContext.getTelemetrySink().onInvocationCompleted(marker);
    }

    private StepExecutionResult buildBaseResult(
            NodeExecutionContext nodeContext,
            ConditionalNode node,
            long revision
    ) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        String label = node.getName() != null && !node.getName().isBlank() ? node.getName() : "Conditional";
        StepExecutionResult r = new StepExecutionResult(node.getId(), nodeContext.getExecutionSeq(), label, null);
        r.setInvocationId(nodeContext.getInvocationId());
        r.setInvocationRevision(revision);
        r.setEventId(UUID.randomUUID().toString());
        r.setAuthoredNodeId(node.getId());
        r.setParentInvocationId(nodeContext.getParentInvocationId());
        r.setComponentId(nodeContext.getComponentId());
        r.setExecutionPath(nodeContext.getExecutionPath());
        r.setDepth(nodeContext.getDepth());
        r.setNodeType(NodeType.CONDITIONAL);
        r.setLoopIteration(nodeContext.getLoopIteration());
        r.setAttemptNumber(nodeContext.getAttemptNumber());
        r.setExecutionSeq(nodeContext.getExecutionSeq());
        r.setStepIndex(nodeContext.getExecutionSeq());
        r.setDataIterationIndex(flowContext.getDataIterationIndex());
        r.setClaimGeneration(flowContext.getClaimGeneration());
        return r;
    }

    private StepExecutionResult buildErrorResult(
            NodeExecutionContext nodeContext,
            ConditionalNode node,
            String branchKey,
            String errorCategory,
            String diagnosticCode,
            String errorMessage,
            String conditionSummary
    ) {
        StepExecutionResult r = buildBaseResult(nodeContext, node, 1L);
        r.setStatus(StepExecutionStatus.ERROR);
        r.setBranchKey(branchKey);
        r.setConditionOutcome(null);
        r.setConditionSummary(conditionSummary != null ? conditionSummary : errorMessage);
        r.setErrorCode(diagnosticCode != null ? diagnosticCode : "CONDITION_EVALUATION_ERROR");
        r.setErrorMessage(errorMessage);
        StepFailureDetails details = new StepFailureDetails();
        details.setErrorCategory(errorCategory != null ? errorCategory : "CONDITION_EVALUATION_FAILED");
        details.setDiagnosticCode(diagnosticCode != null ? diagnosticCode : "CONDITION_EVALUATION_ERROR");
        details.setMessage(errorMessage);
        details.setTechnicalDetails(errorMessage);
        r.setFailureDetails(details);
        return r;
    }
}
