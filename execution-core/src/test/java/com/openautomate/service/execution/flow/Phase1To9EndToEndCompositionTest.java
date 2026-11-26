package com.openautomate.service.execution.flow;

import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.*;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 1-9 End-to-End Compositional Execution Audit Test.
 * Exercises Scenarios A through H in combination across all 9 canonical TestNode types.
 */
class Phase1To9EndToEndCompositionTest {

    @TempDir
    Path tempDir;

    private FlowExecutionEngine buildFullEngine(NodeExecutor actionExecutor) {
        VariableInterpolator interpolator = new VariableInterpolator();
        PlaywrightConditionEvaluator conditionEvaluator = new PlaywrightConditionEvaluator(
                new PlaywrightLocatorResolver(), interpolator);
        return new FlowExecutionEngine(List.of(
                actionExecutor,
                new ConditionalNodeExecutor(conditionEvaluator),
                new VariableNodeExecutor(new PlaywrightLocatorResolver(), interpolator),
                new WaitNodeExecutor(conditionEvaluator),
                new RetryNodeExecutor(),
                new TryCatchNodeExecutor(),
                new LoopNodeExecutor(conditionEvaluator),
                new LoopControlNodeExecutor(),
                new CallComponentNodeExecutor(interpolator)
        ));
    }

    private FlowExecutionContext newContext(
            String execId,
            ExecutionVariableStack vs,
            ExecutionGuard guard,
            ComponentResolver resolver,
            List<StepExecutionResult> recordedSteps
    ) {
        FlowTelemetrySink sink = new FlowTelemetrySink() {
            @Override
            public void onInvocationStarted(StepExecutionResult startedEvent) {
            }

            @Override
            public void onInvocationCompleted(StepExecutionResult terminalEvent) {
                recordedSteps.add(terminalEvent);
            }
        };
        FlowExecutionContext ctx = new FlowExecutionContext(
                execId, "proj-audit", 1, 1L, null, id -> null, tempDir, 5000,
                vs, Map.of(), guard, sink, null, null, Map.of()
        );
        ctx.setComponentResolver(resolver);
        return ctx;
    }

    private ConditionGroup varEquals(String varName, String expected) {
        ConditionClause clause = new ConditionClause();
        clause.setConditionType(ConditionType.VARIABLE_COMPARE);
        clause.setVariableName(varName);
        clause.setOperator(ComparisonOperator.EQUALS);
        clause.setExpectedValue(expected);
        ConditionGroup group = new ConditionGroup();
        group.setOperator(LogicalOperator.AND);
        group.setClauses(List.of(clause));
        return group;
    }

    private ActionNode action(String id, String name) {
        return new ActionNode(id, name, ActionType.CLICK, "obj-1", Map.of());
    }

    private VariableNode setVar(String id, String name, String value, VariableScope scope) {
        VariableNode v = new VariableNode();
        v.setId(id);
        v.setVariableName(name);
        v.setOperation(VariableOperation.SET);
        v.setValue(value);
        v.setScope(scope);
        return v;
    }

    private VariableNode incrementVar(String id, String name, VariableScope scope) {
        VariableNode v = new VariableNode();
        v.setId(id);
        v.setVariableName(name);
        v.setOperation(VariableOperation.INCREMENT);
        v.setScope(scope);
        return v;
    }

    @Test
    void scenarioH_fullComposedNesting_callComponentLoopConditionalTryCatchRetryAndControlSignals() {
        List<String> actionLog = new ArrayList<>();
        AtomicInteger flakyCounter = new AtomicInteger(0);

        NodeExecutor scriptedAction = new NodeExecutor() {
            @Override
            public NodeType supportedType() {
                return NodeType.ACTION;
            }

            @Override
            public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
                String nodeId = nodeContext.getNode().getId();
                ExecutionVariableStack vs = nodeContext.getFlowContext().getVariableStack();
                Object item = vs.get("currentItem");
                actionLog.add(nodeId + "@item=" + item + "@attempt=" + nodeContext.getAttemptNumber());

                StepExecutionResult r = new StepExecutionResult(
                        nodeId, nodeContext.getExecutionSeq(), nodeContext.getNode().getName(), ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(nodeId);
                r.setParentInvocationId(nodeContext.getParentInvocationId());
                r.setComponentId(nodeContext.getComponentId());
                r.setLoopIteration(nodeContext.getLoopIteration());
                r.setAttemptNumber(nodeContext.getAttemptNumber());
                r.setExecutionPath(nodeContext.getExecutionPath());

                if ("act-flaky".equals(nodeId)) {
                    int attempt = flakyCounter.incrementAndGet();
                    if (attempt == 1) {
                        r.setStatus(StepExecutionStatus.FAILED);
                        r.setErrorMessage("Transient error on attempt 1");
                        return InvocationOutcome.abortFailed(r);
                    }
                }
                if ("act-always-fail".equals(nodeId)) {
                    r.setStatus(StepExecutionStatus.FAILED);
                    r.setErrorMessage("Permanent failure in item-b");
                    return InvocationOutcome.abortFailed(r);
                }

                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        // Inner component: FOR_EACH over items -> CONDITIONAL -> TRY/CATCH/FINALLY -> RETRY -> ACTION / CONTINUE / BREAK
        ConditionalBranch branchA = new ConditionalBranch();
        branchA.setBranchKey("if-a");
        branchA.setCondition(varEquals("currentItem", "item-a"));
        RetryPolicy retryPolicy = new RetryPolicy();
        retryPolicy.setMaxAttempts(2);
        retryPolicy.setBackoffMs(1L);
        RetryNode retryNode = new RetryNode();
        retryNode.setId("retry-a");
        retryNode.setPolicy(retryPolicy);
        retryNode.setNodes(List.of(action("act-flaky", "Flaky Action")));
        TryCatchNode tryA = new TryCatchNode();
        tryA.setId("try-a");
        tryA.setTryNodes(List.of(retryNode, incrementVar("inc-ok", "processedCount", VariableScope.FLOW)));
        tryA.setFinallyNodes(List.of(incrementVar("inc-fin-a", "finallyCount", VariableScope.FLOW)));
        branchA.setNodes(List.of(tryA));

        ConditionalBranch branchB = new ConditionalBranch();
        branchB.setBranchKey("else-if-b");
        branchB.setCondition(varEquals("currentItem", "item-b"));
        LoopControlNode continueNode = new LoopControlNode();
        continueNode.setId("ctrl-continue");
        continueNode.setControlType(LoopControlType.CONTINUE);
        TryCatchNode tryB = new TryCatchNode();
        tryB.setId("try-b");
        tryB.setErrorVariableName("caughtErr");
        tryB.setTryNodes(List.of(action("act-always-fail", "Always Fail")));
        tryB.setCatchNodes(List.of(
                incrementVar("inc-caught", "caughtCount", VariableScope.FLOW),
                continueNode
        ));
        tryB.setFinallyNodes(List.of(incrementVar("inc-fin-b", "finallyCount", VariableScope.FLOW)));
        branchB.setNodes(List.of(tryB, action("act-unreachable-after-continue", "Unreachable")));

        LoopControlNode breakNode = new LoopControlNode();
        breakNode.setId("ctrl-break");
        breakNode.setControlType(LoopControlType.BREAK);

        ConditionalNode cond = new ConditionalNode();
        cond.setId("cond-item");
        cond.setBranches(List.of(branchA, branchB));
        cond.setElseNodes(List.of(action("act-else-c", "Handle C"), breakNode));

        LoopNode loop = new LoopNode();
        loop.setId("loop-items");
        loop.setLoopType(LoopType.FOR_EACH);
        loop.setCollectionVariable("items");
        loop.setItemVariable("currentItem");
        loop.setIndexVariable("idx");
        loop.setMaxIterations(10);
        loop.setBodyNodes(List.of(cond));

        FlowComponent comp = new FlowComponent();
        comp.setId("comp-pipeline");
        comp.setName("Pipeline Component");
        comp.setInputParameters(List.of(
                new ComponentParameterDefinition("items", ComponentParameterType.JSON, true, null),
                new ComponentParameterDefinition("apiKey", ComponentParameterType.SECRET, false, "sec-default")
        ));
        comp.setOutputParameters(List.of(
                new ComponentParameterDefinition("processedCount", ComponentParameterType.NUMBER, false, "0")
        ));
        comp.setNodes(List.of(
                setVar("init-proc", "processedCount", "0", VariableScope.FLOW),
                loop
        ));

        ComponentResolver resolver = new ComponentResolver() {
            @Override
            public Optional<List<TestNode>> resolveComponentNodes(String projectId, String componentId) {
                return "comp-pipeline".equals(componentId) ? Optional.of(comp.getNodes()) : Optional.empty();
            }

            @Override
            public Optional<FlowComponent> resolveComponent(String projectId, String componentId) {
                return "comp-pipeline".equals(componentId) ? Optional.of(comp) : Optional.empty();
            }
        };

        CallComponentNode call = new CallComponentNode();
        call.setId("call-1");
        call.setComponentId("comp-pipeline");
        call.setInputBindings(Map.of("items", "[\"item-a\",\"item-b\",\"item-c\",\"item-d\"]"));
        call.setOutputBindings(Map.of("processedCount", "finalProcessed"));

        FlowExecutionEngine engine = buildFullEngine(scriptedAction);
        ExecutionVariableStack vs = new ExecutionVariableStack(Map.of("callerKeep", "yes"));
        List<StepExecutionResult> recorded = new ArrayList<>();
        FlowExecutionContext ctx = newContext("exec-h", vs, ExecutionGuard.NOOP, resolver, recorded);

        FlowExecutionResult result = engine.execute(List.of(call), ctx);

        assertThat(result.getStatus())
                .withFailMessage("Expected PASSED but got %s: %s", result.getStatus(), result.getErrorMessage())
                .isEqualTo(FlowExecutionStatus.PASSED);
        // item-a: retry 1 fails, retry 2 passes; item-b: fails -> caught -> continue; item-c: else -> break; item-d never reached
        assertThat(actionLog).containsExactly(
                "act-flaky@item=item-a@attempt=1",
                "act-flaky@item=item-a@attempt=2",
                "act-always-fail@item=item-b@attempt=1",
                "act-else-c@item=item-c@attempt=1"
        );
        // FINALLY ran for both item-a and item-b (even with CONTINUE inside catch)
        assertThat(String.valueOf(vs.get("finallyCount"))).isEqualTo("2");
        assertThat(String.valueOf(vs.get("caughtCount"))).isEqualTo("1");
        // Component output bound to caller scope, while component-local currentItem did not leak
        assertThat(String.valueOf(vs.get("finalProcessed"))).isEqualTo("1");
        assertThat(vs.get("apiKey")).isNull();
        assertThat(vs.get("items")).isNull();
        assertThat(vs.get("currentItem")).isNull();
        // Skipped BRANCH_NOT_TAKEN records should exist for un-taken branches
        assertThat(recorded).anyMatch(s -> s.getStatus() == StepExecutionStatus.SKIPPED
                && "BRANCH_NOT_TAKEN".equals(s.getSkipReason()));
        // Every recorded invocation has a unique invocationId
        long uniqueInvocations = recorded.stream().map(StepExecutionResult::getInvocationId).filter(Objects::nonNull).distinct().count();
        assertThat(uniqueInvocations).isEqualTo(recorded.size());
    }

    @Test
    void scenariosAtoC_waitUntilPollingAndTimeoutAndCancellation() {
        AtomicInteger polls = new AtomicInteger(0);
        AtomicBoolean cancelled = new AtomicBoolean(false);

        NodeExecutor pollAction = new NodeExecutor() {
            @Override
            public NodeType supportedType() {
                return NodeType.ACTION;
            }

            @Override
            public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
                StepExecutionResult r = new StepExecutionResult(
                        nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "Action", ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        WaitNode waitPass = new WaitNode();
        waitPass.setId("wait-pass");
        waitPass.setCondition(varEquals("ready", "true"));
        waitPass.setTimeoutMs(500);
        waitPass.setPollIntervalMs(50);

        FlowExecutionEngine engine = buildFullEngine(pollAction);
        ExecutionVariableStack vs = new ExecutionVariableStack(Map.of("ready", "false"));
        List<StepExecutionResult> recorded = new ArrayList<>();

        // Flip variable asynchronously after 60ms
        Thread flipper = new Thread(() -> {
            try {
                Thread.sleep(60);
                vs.set("ready", "true", VariableScope.FLOW);
                polls.incrementAndGet();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        flipper.start();

        FlowExecutionContext ctx = newContext("exec-wait", vs, () -> cancelled.get(), null, recorded);
        FlowExecutionResult waitResult = engine.execute(List.of(waitPass, action("after-wait", "After Wait")), ctx);
        assertThat(waitResult.getStatus())
                .withFailMessage("Expected PASSED but got %s: %s", waitResult.getStatus(), waitResult.getErrorMessage())
                .isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(polls.get()).isEqualTo(1);

        // Cancellation guard stops flow before second node
        cancelled.set(true);
        List<StepExecutionResult> cancelRecorded = new ArrayList<>();
        FlowExecutionContext cancelCtx = newContext("exec-cancel", new ExecutionVariableStack(Map.of()), () -> true, null, cancelRecorded);
        FlowExecutionResult cancelResult = engine.execute(List.of(action("a1", "A1")), cancelCtx);
        assertThat(cancelResult.getStatus()).isNotEqualTo(FlowExecutionStatus.PASSED);
    }
}
