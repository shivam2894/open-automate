package com.openautomate.service.execution.flow;

import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.*;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.StepExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

class ConditionalNodeExecutorTest {

    private StepExecutor stepExecutor;
    private List<String> executedActions;

    @BeforeEach
    void setUp() {
        stepExecutor = Mockito.mock(StepExecutor.class);
        executedActions = new ArrayList<>();
        when(stepExecutor.executeStep(any(), any(), any(TestStep.class), anyInt(), anyInt(), isNull(), isNull()))
                .thenAnswer(inv -> {
                    TestStep step = inv.getArgument(2);
                    int seq = inv.getArgument(3);
                    executedActions.add(step.getId());
                    StepExecutionResult r = new StepExecutionResult(step.getId(), seq, step.getName(), step.getAction());
                    r.setStatus(StepExecutionStatus.PASSED);
                    r.setDurationMs(5L);
                    return r;
                });
    }

    private FlowExecutionContext newContext(ExecutionGuard guard) {
        return new FlowExecutionContext(
                "exec-cond-1", "proj-1", 1, 1L,
                Mockito.mock(BrowserSessionContext.class), null, null, 10000,
                new ExecutionVariableStack(), Map.of(), guard,
                FlowTelemetrySink.NOOP, null, null, Map.of()
        );
    }

    private ConditionalBranch branch(String key, String label, String expectedId, List<TestNode> nodes) {
        ConditionClause clause = new ConditionClause();
        clause.setId("clause-" + key);
        clause.setConditionType(ConditionType.URL_EQUALS);
        clause.setExpectedValue(expectedId);
        ConditionGroup group = new ConditionGroup();
        group.setClauses(List.of(clause));
        ConditionalBranch b = new ConditionalBranch();
        b.setBranchKey(key);
        b.setLabel(label);
        b.setCondition(group);
        b.setNodes(nodes);
        return b;
    }

    private ActionNode action(String id, String name) {
        return new ActionNode(id, name, ActionType.OPEN_URL, null, Map.of("url", "https://example.com/" + id));
    }

    private FlowExecutionEngine engineWithMap(Map<String, ConditionEvaluationResult> outcomes) {
        ConditionEvaluator evaluator = (group, ctx) -> {
            String key = group.getClauses().get(0).getExpectedValue();
            return outcomes.getOrDefault(key, ConditionEvaluationResult.ofFalse("default false"));
        };
        return new FlowExecutionEngine(stepExecutor, new VariableInterpolator(), evaluator);
    }

    @Test
    void executesOnlyIfBranchAndPostSiblingAndEmitsBranchNotTakenMarkers() {
        ConditionalNode cond = new ConditionalNode();
        cond.setId("cond-1");
        cond.setName("Check Role");
        cond.setBranches(List.of(
                branch("if", "IF", "c1", List.of(action("a-if", "If Action"))),
                branch("else_if_1", "ELSE IF", "c2", List.of(action("a-elif", "ElseIf Action")))
        ));
        cond.setElseNodes(List.of(action("a-else", "Else Action")));

        FlowExecutionEngine engine = engineWithMap(Map.of(
                "c1", ConditionEvaluationResult.ofTrue("c1 matched"),
                "c2", ConditionEvaluationResult.ofTrue("should not run")
        ));

        FlowExecutionResult res = engine.execute(List.of(cond, action("a-post", "Post Sibling")), newContext(ExecutionGuard.NOOP));

        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(executedActions).containsExactly("a-if", "a-post");

        StepExecutionResult condRes = res.getInvocationResults().stream()
                .filter(r -> "cond-1".equals(r.getAuthoredNodeId()))
                .findFirst().orElseThrow();
        assertThat(condRes.getConditionOutcome()).isTrue();
        assertThat(condRes.getBranchKey()).isEqualTo("if");

        List<StepExecutionResult> skippedMarkers = res.getInvocationResults().stream()
                .filter(r -> "BRANCH_NOT_TAKEN".equals(r.getSkipReason()))
                .toList();
        assertThat(skippedMarkers).hasSize(2);
        assertThat(skippedMarkers).extracting(StepExecutionResult::getBranchKey).containsExactly("else_if_1", "else");
    }

    @Test
    void executesFirstMatchingElseIfOnlyAndResumesPostSibling() {
        ConditionalNode cond = new ConditionalNode();
        cond.setId("cond-2");
        cond.setBranches(List.of(
                branch("if", "IF", "c1", List.of(action("a-if", "If"))),
                branch("else_if_1", "ELSE IF 1", "c2", List.of(action("a-elif1", "Elif 1"))),
                branch("else_if_2", "ELSE IF 2", "c3", List.of(action("a-elif2", "Elif 2")))
        ));
        cond.setElseNodes(List.of(action("a-else", "Else")));

        FlowExecutionEngine engine = engineWithMap(Map.of(
                "c1", ConditionEvaluationResult.ofFalse("c1 false"),
                "c2", ConditionEvaluationResult.ofTrue("c2 true"),
                "c3", ConditionEvaluationResult.ofTrue("c3 true")
        ));

        FlowExecutionResult res = engine.execute(List.of(cond, action("a-after", "After")), newContext(ExecutionGuard.NOOP));

        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(executedActions).containsExactly("a-elif1", "a-after");
        assertThat(res.getInvocationResults().stream().filter(r -> "cond-2".equals(r.getAuthoredNodeId())).findFirst().orElseThrow().getBranchKey())
                .isEqualTo("else_if_1");
    }

    @Test
    void executesElseWhenAllFalseAndCompletesSafelyWithoutElse() {
        ConditionalNode withElse = new ConditionalNode();
        withElse.setId("cond-else");
        withElse.setBranches(List.of(branch("if", "IF", "c1", List.of(action("a-if", "If")))));
        withElse.setElseNodes(List.of(action("a-else", "Else")));

        FlowExecutionEngine engine = engineWithMap(Map.of("c1", ConditionEvaluationResult.ofFalse("c1 false")));
        FlowExecutionResult res1 = engine.execute(List.of(withElse), newContext(ExecutionGuard.NOOP));
        assertThat(res1.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(executedActions).containsExactly("a-else");

        executedActions.clear();
        ConditionalNode noElse = new ConditionalNode();
        noElse.setId("cond-no-else");
        noElse.setBranches(List.of(branch("if", "IF", "c1", List.of(action("a-if2", "If2")))));

        FlowExecutionResult res2 = engine.execute(List.of(noElse, action("a-next", "Next")), newContext(ExecutionGuard.NOOP));
        assertThat(res2.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(executedActions).containsExactly("a-next");
        assertThat(res2.getInvocationResults().stream().filter(r -> "cond-no-else".equals(r.getAuthoredNodeId())).findFirst().orElseThrow().getBranchKey())
                .isEqualTo("none");
    }

    @Test
    void evaluationErrorInIfOrElseIfNeverEntersElseAndTerminatesWithError() {
        ConditionalNode cond = new ConditionalNode();
        cond.setId("cond-err");
        cond.setBranches(List.of(
                branch("if", "IF", "c1", List.of(action("a-if", "If"))),
                branch("else_if_1", "ELSE IF", "c2", List.of(action("a-elif", "Elif")))
        ));
        cond.setElseNodes(List.of(action("a-else", "Else Never Runs")));

        FlowExecutionEngine engine = engineWithMap(Map.of(
                "c1", ConditionEvaluationResult.ofFalse("c1 false"),
                "c2", ConditionEvaluationResult.error("MISSING_OBJECT_DEFINITION", "CONDITION_OBJECT_NOT_FOUND", "Object missing", "Object missing")
        ));

        FlowExecutionResult res = engine.execute(List.of(cond, action("a-post", "Post Never Runs")), newContext(ExecutionGuard.NOOP));

        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(executedActions).isEmpty();
        StepExecutionResult condErr = res.getInvocationResults().stream()
                .filter(r -> "cond-err".equals(r.getAuthoredNodeId()))
                .findFirst().orElseThrow();
        assertThat(condErr.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
        assertThat(condErr.getConditionOutcome()).isNull();
        assertThat(condErr.getErrorCode()).isEqualTo("CONDITION_OBJECT_NOT_FOUND");
        assertThat(res.getInvocationResults().stream().filter(r -> "a-post".equals(r.getAuthoredNodeId())).findFirst().orElseThrow().getSkipReason())
                .isEqualTo("PRECEDING_STEP_FAILED");
    }

    @Test
    void supportsNestedConditionalsUpToDepth5AndRejectsDepth6() {
        // Build chain of 6 nested conditionals (depths 0..5), depth 5 is valid, depth 6 exceeds MAX_NESTING_DEPTH
        ConditionalNode leafDepth5 = new ConditionalNode();
        leafDepth5.setId("cond-d5");
        leafDepth5.setBranches(List.of(branch("if", "IF", "ok", List.of(action("a-d5", "Depth 5 Action")))));

        ConditionalNode current = leafDepth5;
        for (int d = 4; d >= 0; d--) {
            ConditionalNode parent = new ConditionalNode();
            parent.setId("cond-d" + d);
            parent.setBranches(List.of(branch("if", "IF", "ok", List.of(current))));
            current = parent;
        }

        FlowExecutionEngine engine = engineWithMap(Map.of("ok", ConditionEvaluationResult.ofTrue("ok")));
        FlowExecutionResult okRes = engine.execute(List.of(current), newContext(ExecutionGuard.NOOP));
        assertThat(okRes.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(executedActions).containsExactly("a-d5");

        // Now nest one more level (depth 6) -> must abort with ERROR MAX_NESTING_DEPTH_EXCEEDED
        executedActions.clear();
        ConditionalNode depth6 = new ConditionalNode();
        depth6.setId("cond-d6");
        depth6.setBranches(List.of(branch("if", "IF", "ok", List.of(action("a-d6", "Too Deep")))));
        leafDepth5.setBranches(List.of(branch("if", "IF", "ok", List.of(depth6))));

        FlowExecutionResult tooDeepRes = engine.execute(List.of(current), newContext(ExecutionGuard.NOOP));
        assertThat(tooDeepRes.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(executedActions).isEmpty();
        assertThat(tooDeepRes.getInvocationResults()).anyMatch(r -> "cond-d6".equals(r.getAuthoredNodeId())
                && "MAX_NESTING_DEPTH_EXCEEDED".equals(r.getErrorCode()));
    }

    @Test
    void respectsCancellationGuardDuringConditionalExecution() {
        AtomicBoolean cancelled = new AtomicBoolean(true);
        ExecutionGuard guard = new ExecutionGuard() {
            @Override public boolean isCancelled() { return cancelled.get(); }
            @Override public java.util.Optional<String> cancellationReason() { return java.util.Optional.of("User cancelled"); }
        };
        ConditionalNode cond = new ConditionalNode();
        cond.setId("cond-cancel");
        cond.setBranches(List.of(branch("if", "IF", "ok", List.of(action("a-1", "Never")))));

        FlowExecutionEngine engine = engineWithMap(Map.of("ok", ConditionEvaluationResult.ofTrue("ok")));
        FlowExecutionResult res = engine.execute(List.of(cond), newContext(guard));
        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.CANCELLED);
        assertThat(executedActions).isEmpty();
    }
}
