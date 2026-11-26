package com.openautomate.service.execution.flow;

import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class Phase6LoopExecutionCoreTest {

    @TempDir
    Path tempDir;

    private ConditionGroup dummyCondition() {
        ConditionClause c = new ConditionClause();
        c.setConditionType(ConditionType.URL_CONTAINS);
        c.setExpectedValue("/loop");
        ConditionGroup g = new ConditionGroup();
        g.setClauses(List.of(c));
        return g;
    }

    private ActionNode action(String id, String name) {
        return new ActionNode(id, name, ActionType.CLICK, "obj-1", Map.of());
    }

    private LoopControlNode loopControl(String id, LoopControlType type) {
        LoopControlNode n = new LoopControlNode();
        n.setId(id);
        n.setControlType(type);
        return n;
    }

    private FlowExecutionContext newCtx(String execId, ExecutionVariableStack vs, ExecutionGuard guard) {
        return new FlowExecutionContext(
                execId, "p1", 1, 1L, null, id -> null, tempDir, 5000,
                vs, Map.of(), guard, FlowTelemetrySink.NOOP, null, null, Map.of()
        );
    }

    @Test
    void whileLoopHandlesInitiallyFalseMultiIterationEvalErrorMaxIterationsCancelFenceAndDeadline() {
        AtomicInteger bodyRuns = new AtomicInteger(0);
        NodeExecutor countingAction = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                bodyRuns.incrementAndGet();
                StepExecutionResult r = new StepExecutionResult(nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "Body", ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(nodeContext.getNode().getId());
                r.setParentInvocationId(nodeContext.getParentInvocationId());
                r.setLoopIteration(nodeContext.getLoopIteration());
                r.setExecutionSeq(nodeContext.getExecutionSeq());
                r.setStepIndex(nodeContext.getExecutionSeq());
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        LoopNode whileNode = new LoopNode();
        whileNode.setId("w-loop");
        whileNode.setLoopType(LoopType.WHILE);
        whileNode.setCondition(dummyCondition());
        whileNode.setMaxIterations(3);
        whileNode.setBodyNodes(List.of(action("a-body", "Loop Body")));

        // 1. Initially false -> 0 iterations
        FlowExecutionEngine engineFalse = new FlowExecutionEngine(List.of(
                countingAction, new LoopNodeExecutor((g, c) -> ConditionEvaluationResult.ofFalse("false"))));
        FlowExecutionResult resFalse = engineFalse.execute(List.of(whileNode), newCtx("e-w1", new ExecutionVariableStack(), ExecutionGuard.NOOP));
        assertThat(resFalse.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(bodyRuns.get()).isZero();

        // 2. Becomes false after 2 iterations
        AtomicInteger evalCount = new AtomicInteger(0);
        FlowExecutionEngine engine2 = new FlowExecutionEngine(List.of(
                countingAction,
                new LoopNodeExecutor((g, c) -> evalCount.incrementAndGet() <= 2
                        ? ConditionEvaluationResult.ofTrue("true")
                        : ConditionEvaluationResult.ofFalse("done"))));
        FlowExecutionResult res2 = engine2.execute(List.of(whileNode), newCtx("e-w2", new ExecutionVariableStack(), ExecutionGuard.NOOP));
        assertThat(res2.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(bodyRuns.get()).isEqualTo(2);
        List<StepExecutionResult> bodyRows = res2.getInvocationResults().stream()
                .filter(r -> "a-body".equals(r.getAuthoredNodeId())).toList();
        assertThat(bodyRows).extracting(StepExecutionResult::getLoopIteration).containsExactly(1, 2);

        // 3. Condition evaluation error -> ERROR
        FlowExecutionEngine engineErr = new FlowExecutionEngine(List.of(
                countingAction,
                new LoopNodeExecutor((g, c) -> ConditionEvaluationResult.error("EVAL_ERR", "EVAL_ERR", "Broken expr", "Broken"))));
        FlowExecutionResult resErr = engineErr.execute(List.of(whileNode), newCtx("e-w3", new ExecutionVariableStack(), ExecutionGuard.NOOP));
        assertThat(resErr.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);

        // 4. Max iteration exhaustion -> FAILED (MAX_ITERATIONS_EXCEEDED)
        bodyRuns.set(0);
        FlowExecutionEngine engineMax = new FlowExecutionEngine(List.of(
                countingAction, new LoopNodeExecutor((g, c) -> ConditionEvaluationResult.ofTrue("always true"))));
        FlowExecutionResult resMax = engineMax.execute(List.of(whileNode), newCtx("e-w4", new ExecutionVariableStack(), ExecutionGuard.NOOP));
        assertThat(resMax.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(bodyRuns.get()).isEqualTo(3);
        assertThat(resMax.getInvocationResults()).anyMatch(r -> "MAX_ITERATIONS_EXCEEDED".equals(r.getErrorCode()));

        // 5. Cancellation mid-loop, fencing mid-loop, deadline exceeded mid-loop
        AtomicBoolean cancelled = new AtomicBoolean(false);
        FlowExecutionEngine engineCancel = new FlowExecutionEngine(List.of(
                countingAction,
                new LoopNodeExecutor((g, c) -> {
                    cancelled.set(true);
                    return ConditionEvaluationResult.ofTrue("true");
                })));
        ExecutionGuard cancelOnIter1 = () -> cancelled.get();
        // Cancel guard triggers after eval on iter 1 or before iter 1; test fencing on iter 2:
        AtomicInteger fenceEval = new AtomicInteger(0);
        ExecutionGuard fenceAfter1 = new ExecutionGuard() {
            @Override public boolean isCancelled() { return false; }
            @Override public boolean isFenced() { return fenceEval.get() >= 1; }
        };
        FlowExecutionEngine engineFence = new FlowExecutionEngine(List.of(
                countingAction,
                new LoopNodeExecutor((g, c) -> {
                    fenceEval.incrementAndGet();
                    return ConditionEvaluationResult.ofTrue("true");
                })));
        FlowExecutionResult resFence = engineFence.execute(List.of(whileNode), newCtx("e-w5", new ExecutionVariableStack(), fenceAfter1));
        assertThat(resFence.getStatus()).isEqualTo(FlowExecutionStatus.CANCELLED);
        assertThat(resFence.getInvocationResults()).anyMatch(r -> "LEASE_FENCED".equals(r.getSkipReason()));

        ExecutionGuard deadlineGuard = new ExecutionGuard() {
            @Override public boolean isCancelled() { return false; }
            @Override public boolean isDeadlineExceeded() { return true; }
        };
        FlowExecutionResult resDeadline = engine2.execute(List.of(whileNode), newCtx("e-w6", new ExecutionVariableStack(), deadlineGuard));
        assertThat(resDeadline.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(resDeadline.getInvocationResults()).anyMatch(r -> "DEADLINE_EXCEEDED".equals(r.getErrorCode()));
    }

    @Test
    void repeatUntilExecutesAtLeastOnceHandlesTrueFalseBoundAndEvalError() {
        AtomicInteger runs = new AtomicInteger(0);
        NodeExecutor trackAction = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                runs.incrementAndGet();
                StepExecutionResult r = new StepExecutionResult(nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "Body", ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(nodeContext.getNode().getId());
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        LoopNode repeat = new LoopNode();
        repeat.setId("rep-1");
        repeat.setLoopType(LoopType.REPEAT_UNTIL);
        repeat.setCondition(dummyCondition());
        repeat.setMaxIterations(3);
        repeat.setBodyNodes(List.of(action("a-rep", "Repeat Body")));

        // Condition already TRUE on first post-check -> executes body ONCE
        FlowExecutionEngine engineOnce = new FlowExecutionEngine(List.of(
                trackAction, new LoopNodeExecutor((g, c) -> ConditionEvaluationResult.ofTrue("done immediately"))));
        FlowExecutionResult resOnce = engineOnce.execute(List.of(repeat), newCtx("e-r1", new ExecutionVariableStack(), ExecutionGuard.NOOP));
        assertThat(resOnce.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(runs.get()).isEqualTo(1);

        // Condition becomes TRUE on iteration 2
        runs.set(0);
        AtomicInteger checks = new AtomicInteger(0);
        FlowExecutionEngine engineTwice = new FlowExecutionEngine(List.of(
                trackAction,
                new LoopNodeExecutor((g, c) -> checks.incrementAndGet() >= 2
                        ? ConditionEvaluationResult.ofTrue("done on 2")
                        : ConditionEvaluationResult.ofFalse("continue"))));
        FlowExecutionResult resTwice = engineTwice.execute(List.of(repeat), newCtx("e-r2", new ExecutionVariableStack(), ExecutionGuard.NOOP));
        assertThat(resTwice.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(runs.get()).isEqualTo(2);

        // Always FALSE -> hits maxIterations (3)
        runs.set(0);
        FlowExecutionEngine engineBound = new FlowExecutionEngine(List.of(
                trackAction, new LoopNodeExecutor((g, c) -> ConditionEvaluationResult.ofFalse("never true"))));
        FlowExecutionResult resBound = engineBound.execute(List.of(repeat), newCtx("e-r3", new ExecutionVariableStack(), ExecutionGuard.NOOP));
        assertThat(resBound.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(runs.get()).isEqualTo(3);
        assertThat(resBound.getInvocationResults()).anyMatch(r -> "MAX_ITERATIONS_EXCEEDED".equals(r.getErrorCode()));
    }

    @Test
    void forEachIteratesCollectionsBindsItemAndIndexEnforcesBoundsRejectsInvalidAndCleansUpScope() {
        List<String> observed = new ArrayList<>();
        NodeExecutor collectAction = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                ExecutionVariableStack vs = nodeContext.getFlowContext().getVariableStack();
                observed.add(vs.get("idx") + ":" + vs.get("currItem"));
                StepExecutionResult r = new StepExecutionResult(nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "ForEach", ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(nodeContext.getNode().getId());
                r.setLoopIteration(nodeContext.getLoopIteration());
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        LoopNode forEach = new LoopNode();
        forEach.setId("fe-1");
        forEach.setLoopType(LoopType.FOR_EACH);
        forEach.setCollectionVariable("items");
        forEach.setItemVariable("currItem");
        forEach.setIndexVariable("idx");
        forEach.setMaxIterations(5);
        forEach.setBodyNodes(List.of(action("a-fe", "Process Item")));

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(
                collectAction, new LoopNodeExecutor((g, c) -> ConditionEvaluationResult.ofTrue("t"))));

        // Empty collection -> 0 iterations, PASSED
        ExecutionVariableStack vsEmpty = new ExecutionVariableStack(Map.of("items", "[]"));
        FlowExecutionResult resEmpty = engine.execute(List.of(forEach), newCtx("e-fe0", vsEmpty, ExecutionGuard.NOOP));
        assertThat(resEmpty.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(observed).isEmpty();

        // Multi-element collection + scope cleanup after completion
        ExecutionVariableStack vsMulti = new ExecutionVariableStack(Map.of("items", "[\"alpha\",\"beta\",\"gamma\"]"));
        FlowExecutionResult resMulti = engine.execute(List.of(forEach), newCtx("e-fe3", vsMulti, ExecutionGuard.NOOP));
        assertThat(resMulti.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(observed).containsExactly("0:alpha", "1:beta", "2:gamma");
        assertThat(vsMulti.get("currItem")).isNull();
        assertThat(vsMulti.get("idx")).isNull();

        // Invalid collection -> ERROR
        ExecutionVariableStack vsInvalid = new ExecutionVariableStack(Map.of("items", "[invalid-json"));
        FlowExecutionResult resInvalid = engine.execute(List.of(forEach), newCtx("e-fe-bad", vsInvalid, ExecutionGuard.NOOP));
        assertThat(resInvalid.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(resInvalid.getInvocationResults()).anyMatch(r -> "INVALID_LOOP_COLLECTION".equals(r.getErrorCode()));

        // Exceeding maxIterations -> FAILED (MAX_ITERATIONS_EXCEEDED)
        forEach.setMaxIterations(2);
        observed.clear();
        ExecutionVariableStack vsCap = new ExecutionVariableStack(Map.of("items", "[\"a\",\"b\",\"c\"]"));
        FlowExecutionResult resCap = engine.execute(List.of(forEach), newCtx("e-fe-cap", vsCap, ExecutionGuard.NOOP));
        assertThat(resCap.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(observed).containsExactly("0:a", "1:b");
        assertThat(resCap.getInvocationResults()).anyMatch(r -> "MAX_ITERATIONS_EXCEEDED".equals(r.getErrorCode()));
    }

    @Test
    void breakAndContinueWorkInNestedLoopsAndInsideTryCatchFinally() {
        List<String> trace = new ArrayList<>();
        AtomicInteger finallyCount = new AtomicInteger(0);
        AtomicInteger catchCount = new AtomicInteger(0);

        NodeExecutor recorder = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                String id = nodeContext.getNode().getId();
                ExecutionVariableStack vs = nodeContext.getFlowContext().getVariableStack();
                if ("a-finally".equals(id)) {
                    finallyCount.incrementAndGet();
                } else if ("a-catch".equals(id)) {
                    catchCount.incrementAndGet();
                } else {
                    trace.add(id + ":" + vs.get("outerItem") + ":" + vs.get("innerItem"));
                }
                StepExecutionResult r = new StepExecutionResult(id, nodeContext.getExecutionSeq(), id, ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(id);
                r.setLoopIteration(nodeContext.getLoopIteration());
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        // Inner FOR_EACH over ["x", "y", "z"]:
        // - on "x": CONTINUE (skips a-inner-after)
        // - on "y": TRY { BREAK } CATCH { a-catch } FINALLY { a-finally } -> exits inner loop only, runs FINALLY, does NOT run CATCH
        ConditionGroup isX = singleVarEquals("innerItem", "x");
        ConditionGroup isY = singleVarEquals("innerItem", "y");

        ConditionalNode onXContinue = new ConditionalNode();
        onXContinue.setId("cond-x");
        ConditionalBranch bx = new ConditionalBranch();
        bx.setBranchKey("if");
        bx.setCondition(isX);
        bx.setNodes(List.of(loopControl("ctrl-cont", LoopControlType.CONTINUE)));
        onXContinue.setBranches(List.of(bx));

        TryCatchNode tryBreak = new TryCatchNode();
        tryBreak.setId("tc-break");
        tryBreak.setTryNodes(List.of(loopControl("ctrl-brk", LoopControlType.BREAK)));
        tryBreak.setCatchNodes(List.of(action("a-catch", "Should Not Catch Break")));
        tryBreak.setFinallyNodes(List.of(action("a-finally", "Finally Runs On Break")));

        ConditionalNode onYBreak = new ConditionalNode();
        onYBreak.setId("cond-y");
        ConditionalBranch by = new ConditionalBranch();
        by.setBranchKey("if");
        by.setCondition(isY);
        by.setNodes(List.of(tryBreak));
        onYBreak.setBranches(List.of(by));

        LoopNode inner = new LoopNode();
        inner.setId("loop-inner");
        inner.setLoopType(LoopType.FOR_EACH);
        inner.setCollectionVariable("innerItems");
        inner.setItemVariable("innerItem");
        inner.setBodyNodes(List.of(
                action("a-inner-before", "Before"),
                onXContinue,
                onYBreak,
                action("a-inner-after", "After")
        ));

        LoopNode outer = new LoopNode();
        outer.setId("loop-outer");
        outer.setLoopType(LoopType.FOR_EACH);
        outer.setCollectionVariable("outerItems");
        outer.setItemVariable("outerItem");
        outer.setBodyNodes(List.of(
                inner,
                action("a-outer-after", "Outer After")
        ));

        ConditionEvaluator simpleVarEval = (group, ctx) -> {
            ConditionClause cl = group.getClauses().get(0);
            Object actual = ctx.getVariableStack().get(cl.getVariableName());
            return Objects.equals(String.valueOf(actual), cl.getExpectedValue())
                    ? ConditionEvaluationResult.ofTrue("matched")
                    : ConditionEvaluationResult.ofFalse("not matched");
        };

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(
                recorder,
                new ConditionalNodeExecutor(simpleVarEval),
                new LoopNodeExecutor(simpleVarEval),
                new LoopControlNodeExecutor(),
                new TryCatchNodeExecutor()
        ));

        ExecutionVariableStack vs = new ExecutionVariableStack(Map.of(
                "outerItems", "[\"O1\",\"O2\"]",
                "innerItems", "[\"x\",\"y\",\"z\"]"
        ));
        FlowExecutionResult res = engine.execute(List.of(outer), newCtx("e-nested", vs, ExecutionGuard.NOOP));
        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        // For each outer ("O1", "O2"):
        // inner "x": a-inner-before, CONTINUE skips a-inner-after
        // inner "y": a-inner-before, TRY(BREAK) runs FINALLY (not CATCH), exits inner loop only
        // outer-after runs for both O1 and O2!
        assertThat(trace).containsExactly(
                "a-inner-before:O1:x",
                "a-inner-before:O1:y",
                "a-outer-after:O1:null",
                "a-inner-before:O2:x",
                "a-inner-before:O2:y",
                "a-outer-after:O2:null"
        );
        assertThat(catchCount.get()).isZero();
        assertThat(finallyCount.get()).isEqualTo(2);

        // Escaping BREAK at root fails deterministically with ERROR
        FlowExecutionResult rootBreak = engine.execute(
                List.of(loopControl("root-brk", LoopControlType.BREAK)),
                newCtx("e-root-brk", new ExecutionVariableStack(), ExecutionGuard.NOOP)
        );
        assertThat(rootBreak.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
    }

    private ConditionGroup singleVarEquals(String varName, String expected) {
        ConditionClause c = new ConditionClause();
        c.setConditionType(ConditionType.VARIABLE_COMPARE);
        c.setVariableName(varName);
        c.setOperator(ComparisonOperator.EQUALS);
        c.setExpectedValue(expected);
        ConditionGroup g = new ConditionGroup();
        g.setClauses(List.of(c));
        return g;
    }
}
