package com.openautomate.service.execution.flow;

import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class Phase5ExecutionCoreTest {

    @TempDir
    Path tempDir;

    private ConditionGroup dummyCondition() {
        ConditionClause c = new ConditionClause();
        c.setConditionType(ConditionType.URL_CONTAINS);
        c.setExpectedValue("/ready");
        ConditionGroup g = new ConditionGroup();
        g.setClauses(List.of(c));
        return g;
    }

    private ActionNode action(String id, String name) {
        return new ActionNode(id, name, ActionType.CLICK, "obj-1", Map.of());
    }

    @Test
    void waitNodePollsUntilTrueAndHandlesFalseTimeoutAndEvaluationError() {
        AtomicInteger polls = new AtomicInteger(0);
        ConditionEvaluator evalEventuallyTrue = (g, ctx) -> {
            if (polls.incrementAndGet() >= 3) {
                return ConditionEvaluationResult.ofTrue("ready on poll 3");
            }
            return ConditionEvaluationResult.ofFalse("not ready");
        };

        WaitNode waitOk = new WaitNode();
        waitOk.setId("w-ok");
        waitOk.setCondition(dummyCondition());
        waitOk.setTimeoutMs(2000);
        waitOk.setPollIntervalMs(50);

        FlowExecutionEngine engineTrue = new FlowExecutionEngine(List.of(new WaitNodeExecutor(evalEventuallyTrue)));
        FlowExecutionContext ctx1 = new FlowExecutionContext(
                "exec-w1", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult res1 = engineTrue.execute(List.of(waitOk), ctx1);
        assertThat(res1.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(polls.get()).isEqualTo(3);

        // Always FALSE -> WAIT_TIMEOUT (FAILED)
        ConditionEvaluator alwaysFalse = (g, ctx) -> ConditionEvaluationResult.ofFalse("still false");
        WaitNode waitTimeout = new WaitNode();
        waitTimeout.setId("w-to");
        waitTimeout.setCondition(dummyCondition());
        waitTimeout.setTimeoutMs(150);
        waitTimeout.setPollIntervalMs(50);

        FlowExecutionEngine engineFalse = new FlowExecutionEngine(List.of(new WaitNodeExecutor(alwaysFalse)));
        FlowExecutionContext ctx2 = new FlowExecutionContext(
                "exec-w2", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult res2 = engineFalse.execute(List.of(waitTimeout), ctx2);
        assertThat(res2.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(res2.getInvocationResults().get(0).getErrorCode()).isEqualTo("WAIT_TIMEOUT");

        // EVALUATION_ERROR -> ERROR immediately without retrying until timeout
        AtomicInteger errPolls = new AtomicInteger(0);
        ConditionEvaluator evalError = (g, ctx) -> {
            errPolls.incrementAndGet();
            return ConditionEvaluationResult.error("LOCATOR_AMBIGUOUS", "CONDITION_LOCATOR_AMBIGUOUS", "Ambiguous", "Ambiguous");
        };
        FlowExecutionEngine engineErr = new FlowExecutionEngine(List.of(new WaitNodeExecutor(evalError)));
        FlowExecutionContext ctx3 = new FlowExecutionContext(
                "exec-w3", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult res3 = engineErr.execute(List.of(waitTimeout), ctx3);
        assertThat(res3.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(errPolls.get()).isEqualTo(1);
    }

    @Test
    void waitNodeRespectsCancellationAndExecutionDeadline() {
        AtomicBoolean cancelled = new AtomicBoolean(true);
        ExecutionGuard cancelGuard = () -> cancelled.get();
        WaitNode waitNode = new WaitNode();
        waitNode.setId("w-can");
        waitNode.setCondition(dummyCondition());
        waitNode.setTimeoutMs(2000);
        waitNode.setPollIntervalMs(50);

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(new WaitNodeExecutor((g, c) -> ConditionEvaluationResult.ofFalse("f"))));
        FlowExecutionContext ctxCancel = new FlowExecutionContext(
                "exec-wc", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), cancelGuard, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult resCancel = engine.execute(List.of(waitNode), ctxCancel);
        assertThat(resCancel.getStatus()).isEqualTo(FlowExecutionStatus.CANCELLED);

        // Enclosing execution deadline exceeded
        ExecutionGuard deadlineGuard = new ExecutionGuard() {
            @Override public boolean isCancelled() { return false; }
            @Override public boolean isDeadlineExceeded() { return true; }
        };
        FlowExecutionContext ctxDeadline = new FlowExecutionContext(
                "exec-wd", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), deadlineGuard, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult resDeadline = engine.execute(List.of(waitNode), ctxDeadline);
        assertThat(resDeadline.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(resDeadline.getInvocationResults().get(0).getErrorCode()).isEqualTo("DEADLINE_EXCEEDED");
    }

    @Test
    void retryNodeSucceedsOnSecondAttemptPreservesTelemetryAndBypassesFatalErrors() {
        AtomicInteger execCount = new AtomicInteger(0);
        NodeExecutor flakyAction = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                int call = execCount.incrementAndGet();
                StepExecutionResult r = new StepExecutionResult(nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "Flaky", ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(nodeContext.getNode().getId());
                r.setParentInvocationId(nodeContext.getParentInvocationId());
                r.setAttemptNumber(nodeContext.getAttemptNumber());
                r.setExecutionSeq(nodeContext.getExecutionSeq());
                r.setStepIndex(nodeContext.getExecutionSeq());
                if (call == 1) {
                    r.setStatus(StepExecutionStatus.FAILED);
                    r.setErrorCode("ELEMENT_NOT_FOUND");
                    r.setErrorMessage("Transient miss");
                    return InvocationOutcome.abortFailed(r);
                }
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        RetryNode retry = new RetryNode();
        retry.setId("retry-1");
        RetryPolicy policy = new RetryPolicy();
        policy.setMaxAttempts(3);
        policy.setBackoffMs(10L);
        retry.setPolicy(policy);
        retry.setNodes(List.of(action("a-flaky", "Flaky Step")));

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(flakyAction, new RetryNodeExecutor()));
        FlowExecutionContext ctx = new FlowExecutionContext(
                "exec-r1", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult res = engine.execute(List.of(retry), ctx);
        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(execCount.get()).isEqualTo(2);
        // Both attempt 1 (FAILED) and attempt 2 (PASSED) are preserved with distinct invocationIds and executionSeqs
        List<StepExecutionResult> childAttempts = res.getInvocationResults().stream()
                .filter(r -> "a-flaky".equals(r.getAuthoredNodeId()))
                .toList();
        assertThat(childAttempts).hasSize(2);
        assertThat(childAttempts.get(0).getAttemptNumber()).isEqualTo(1);
        assertThat(childAttempts.get(0).getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(childAttempts.get(1).getAttemptNumber()).isEqualTo(2);
        assertThat(childAttempts.get(1).getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // Fatal error (BROWSER_CRASHED) MUST NOT be retried!
        AtomicInteger fatalCalls = new AtomicInteger(0);
        NodeExecutor fatalAction = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                fatalCalls.incrementAndGet();
                StepExecutionResult r = new StepExecutionResult(nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "Fatal", ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setStatus(StepExecutionStatus.ERROR);
                r.setErrorCode("BROWSER_CRASHED");
                r.setErrorMessage("Browser crashed");
                return InvocationOutcome.abortFailed(r);
            }
        };
        FlowExecutionEngine fatalEngine = new FlowExecutionEngine(List.of(fatalAction, new RetryNodeExecutor()));
        FlowExecutionContext ctxFatal = new FlowExecutionContext(
                "exec-r2", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult fatalRes = fatalEngine.execute(List.of(retry), ctxFatal);
        assertThat(fatalRes.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(fatalCalls.get()).isEqualTo(1);
    }

    @Test
    void tryCatchFinallyHandlesRecoveryPreservesOriginalFailureAndScopesErrorVariable() {
        NodeExecutor customAction = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                String id = nodeContext.getNode().getId();
                StepExecutionResult r = new StepExecutionResult(id, nodeContext.getExecutionSeq(), nodeContext.getNode().getName(), ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(id);
                r.setParentInvocationId(nodeContext.getParentInvocationId());
                r.setExecutionSeq(nodeContext.getExecutionSeq());
                r.setStepIndex(nodeContext.getExecutionSeq());
                if (id.contains("fail")) {
                    r.setStatus(StepExecutionStatus.FAILED);
                    r.setErrorCode("BOOM_CODE");
                    r.setErrorMessage("Try exploded");
                    return InvocationOutcome.abortFailed(r);
                }
                if (id.equals("a-catch")) {
                    // Verify _error context is available inside CATCH!
                    assertThat(nodeContext.getFlowContext().getVariableStack().get("_error")).isEqualTo("Try exploded");
                    assertThat(nodeContext.getFlowContext().getVariableStack().get("_error.code")).isEqualTo("BOOM_CODE");
                }
                if (id.equals("a-finally") || id.equals("a-post")) {
                    // Verify _error does NOT leak into FINALLY or post-block siblings
                    assertThat(nodeContext.getFlowContext().getVariableStack().get("_error")).isNull();
                }
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        TryCatchNode tc = new TryCatchNode();
        tc.setId("tc-1");
        tc.setTryNodes(List.of(action("a-fail-try", "Failing Try")));
        tc.setCatchNodes(List.of(action("a-catch", "Recovery Catch")));
        tc.setFinallyNodes(List.of(action("a-finally", "Cleanup Finally")));

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(customAction, new TryCatchNodeExecutor()));
        ExecutionVariableStack stack = new ExecutionVariableStack();
        FlowExecutionContext ctx = new FlowExecutionContext(
                "exec-tc1", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                stack, Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());

        FlowExecutionResult res = engine.execute(List.of(tc, action("a-post", "Post Recovery")), ctx);
        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        // Original TRY failure telemetry row is preserved alongside CATCH, FINALLY, and post-block!
        assertThat(res.getInvocationResults()).anyMatch(r -> "a-fail-try".equals(r.getAuthoredNodeId()) && r.getStatus() == StepExecutionStatus.FAILED);
        assertThat(res.getInvocationResults()).anyMatch(r -> "a-catch".equals(r.getAuthoredNodeId()) && r.getStatus() == StepExecutionStatus.PASSED);
        assertThat(res.getInvocationResults()).anyMatch(r -> "a-finally".equals(r.getAuthoredNodeId()) && r.getStatus() == StepExecutionStatus.PASSED);
        assertThat(res.getInvocationResults()).anyMatch(r -> "a-post".equals(r.getAuthoredNodeId()) && r.getStatus() == StepExecutionStatus.PASSED);

        // When FINALLY also fails on an unhandled TRY failure (empty CATCH), both failures are preserved!
        TryCatchNode bothFail = new TryCatchNode();
        bothFail.setId("tc-both-fail");
        bothFail.setTryNodes(List.of(action("a-fail-try2", "Try Fail")));
        bothFail.setFinallyNodes(List.of(action("a-fail-fin", "Finally Fail")));

        FlowExecutionContext ctx2 = new FlowExecutionContext(
                "exec-tc2", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult res2 = engine.execute(List.of(bothFail), ctx2);
        assertThat(res2.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(res2.getErrorMessage()).contains("Original failure: Try exploded").contains("FINALLY failure: Try exploded");
    }

    @Test
    void waitNodeFencingStopsPollingClampsDeadlineAndCancelsPromptlyMidSleep() throws Exception {
        // 3.1 Worker fencing triggered during wait polling
        AtomicInteger fencedPolls = new AtomicInteger(0);
        AtomicBoolean fenced = new AtomicBoolean(false);
        ExecutionGuard fencedGuard = new ExecutionGuard() {
            @Override public boolean isCancelled() { return false; }
            @Override public boolean isFenced() { return fenced.get(); }
            @Override public Optional<String> fencingReason() { return Optional.of("Lease fenced by newer worker"); }
        };
        WaitNode waitFenced = new WaitNode();
        waitFenced.setId("w-fenced");
        waitFenced.setCondition(dummyCondition());
        waitFenced.setTimeoutMs(2000);
        waitFenced.setPollIntervalMs(50);

        AtomicBoolean postFencedRan = new AtomicBoolean(false);
        NodeExecutor trackPost = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                postFencedRan.set(true);
                StepExecutionResult r = new StepExecutionResult(nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "Post", ActionType.CLICK);
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        FlowExecutionEngine fencedEngine = new FlowExecutionEngine(List.of(
                new WaitNodeExecutor((g, c) -> {
                    fencedPolls.incrementAndGet();
                    fenced.set(true);
                    return ConditionEvaluationResult.ofFalse("not ready yet");
                }),
                trackPost
        ));
        FlowExecutionContext fencedCtx = new FlowExecutionContext(
                "exec-wf", "p1", 1, 7L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), fencedGuard, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult fencedRes = fencedEngine.execute(List.of(waitFenced, action("a-after-fence", "After Fence")), fencedCtx);
        assertThat(fencedRes.getStatus()).isEqualTo(FlowExecutionStatus.CANCELLED);
        assertThat(fencedPolls.get()).isEqualTo(1);
        assertThat(postFencedRan.get()).isFalse();
        assertThat(fencedRes.getInvocationResults()).hasSize(2);
        assertThat(fencedRes.getInvocationResults().get(0).getSkipReason()).isEqualTo("LEASE_FENCED");
        assertThat(fencedRes.getInvocationResults().get(0).getErrorMessage()).contains("Lease fenced");
        assertThat(fencedRes.getInvocationResults().get(0).getClaimGeneration()).isEqualTo(7L);
        assertThat(fencedRes.getInvocationResults().get(1).getStatus()).isEqualTo(StepExecutionStatus.SKIPPED);

        // 3.2 Deadline clamping when pollIntervalMs >> timeoutMs
        WaitNode waitClamped = new WaitNode();
        waitClamped.setId("w-clamp");
        waitClamped.setCondition(dummyCondition());
        waitClamped.setTimeoutMs(60);
        waitClamped.setPollIntervalMs(2000);

        FlowExecutionEngine clampEngine = new FlowExecutionEngine(List.of(
                new WaitNodeExecutor((g, c) -> ConditionEvaluationResult.ofFalse("not yet"))
        ));
        FlowExecutionContext clampCtx = new FlowExecutionContext(
                "exec-wclamp", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        long startClampNano = System.nanoTime();
        FlowExecutionResult clampRes = clampEngine.execute(List.of(waitClamped), clampCtx);
        long elapsedClampMs = (System.nanoTime() - startClampNano) / 1_000_000L;
        assertThat(clampRes.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(clampRes.getInvocationResults().get(0).getErrorCode()).isEqualTo("WAIT_TIMEOUT");
        assertThat(elapsedClampMs).isLessThan(1000L);

        // 3.3 Mid-sleep interruption/cancellation exits promptly without a second poll
        CountDownLatch firstPollStarted = new CountDownLatch(1);
        AtomicInteger sleepPolls = new AtomicInteger(0);
        WaitNode waitSleep = new WaitNode();
        waitSleep.setId("w-midsleep");
        waitSleep.setCondition(dummyCondition());
        waitSleep.setTimeoutMs(5000);
        waitSleep.setPollIntervalMs(2000);

        FlowExecutionEngine sleepEngine = new FlowExecutionEngine(List.of(
                new WaitNodeExecutor((g, c) -> {
                    sleepPolls.incrementAndGet();
                    firstPollStarted.countDown();
                    return ConditionEvaluationResult.ofFalse("still waiting");
                })
        ));
        FlowExecutionContext sleepCtx = new FlowExecutionContext(
                "exec-wsleep", "p1", 1, 1L, null, id -> null, tempDir, 10000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        Thread execThread = Thread.currentThread();
        Thread interrupter = new Thread(() -> {
            try {
                if (firstPollStarted.await(2, TimeUnit.SECONDS)) {
                    Thread.sleep(25);
                    execThread.interrupt();
                }
            } catch (InterruptedException ignored) {
            }
        });
        interrupter.start();
        long startSleepNano = System.nanoTime();
        FlowExecutionResult sleepRes;
        try {
            sleepRes = sleepEngine.execute(List.of(waitSleep), sleepCtx);
        } finally {
            Thread.interrupted(); // clear interrupt flag for JUnit thread
            interrupter.join(1000);
        }
        long elapsedSleepMs = (System.nanoTime() - startSleepNano) / 1_000_000L;
        assertThat(sleepRes.getStatus()).isEqualTo(FlowExecutionStatus.CANCELLED);
        assertThat(sleepPolls.get()).isEqualTo(1);
        assertThat(elapsedSleepMs).isLessThan(1000L);
        assertThat(sleepRes.getInvocationResults().get(0).getSkipReason()).isEqualTo("EXECUTION_CANCELLED");
    }

    @Test
    void retryNodeExhaustionIsolatesAttemptLocalScopeAndEmitsDistinctIdentities() {
        AtomicInteger calls = new AtomicInteger(0);
        AtomicBoolean leakedBetweenFailedAttempts = new AtomicBoolean(false);

        NodeExecutor alwaysFailingScopedAction = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                int c = calls.incrementAndGet();
                ExecutionVariableStack vs = nodeContext.getFlowContext().getVariableStack();
                if (c > 1 && vs.get("attemptLocal") != null) {
                    leakedBetweenFailedAttempts.set(true);
                }
                vs.set("attemptLocal", "attempt-" + c, VariableScope.LOCAL);

                StepExecutionResult r = new StepExecutionResult(nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "AlwaysFail", ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(nodeContext.getNode().getId());
                r.setParentInvocationId(nodeContext.getParentInvocationId());
                r.setAttemptNumber(nodeContext.getAttemptNumber());
                r.setExecutionSeq(nodeContext.getExecutionSeq());
                r.setStepIndex(nodeContext.getExecutionSeq());
                r.setStatus(StepExecutionStatus.FAILED);
                r.setErrorCode("TRANSIENT_ERR");
                r.setErrorMessage("Attempt " + c + " failed");
                return InvocationOutcome.abortFailed(r);
            }
        };

        RetryNode retry = new RetryNode();
        retry.setId("retry-exhaust");
        RetryPolicy policy = new RetryPolicy();
        policy.setMaxAttempts(3);
        policy.setBackoffMs(0L);
        retry.setPolicy(policy);
        retry.setNodes(List.of(action("a-always-fail", "Always Fail")));

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(alwaysFailingScopedAction, new RetryNodeExecutor()));
        FlowExecutionContext ctx = new FlowExecutionContext(
                "exec-rex", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of());
        FlowExecutionResult res = engine.execute(List.of(retry), ctx);

        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(calls.get()).isEqualTo(3);
        assertThat(leakedBetweenFailedAttempts.get()).isFalse();

        StepExecutionResult retryParent = res.getInvocationResults().stream()
                .filter(r -> "retry-exhaust".equals(r.getAuthoredNodeId()))
                .findFirst().orElseThrow();
        assertThat(retryParent.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(retryParent.getErrorMessage()).contains("3/3");

        List<StepExecutionResult> childAttempts = res.getInvocationResults().stream()
                .filter(r -> "a-always-fail".equals(r.getAuthoredNodeId()))
                .toList();
        assertThat(childAttempts).hasSize(3);
        Set<String> invIds = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            StepExecutionResult ch = childAttempts.get(i);
            assertThat(ch.getAttemptNumber()).isEqualTo(i + 1);
            assertThat(ch.getParentInvocationId()).isEqualTo(retryParent.getInvocationId());
            invIds.add(ch.getInvocationId());
            if (i > 0) {
                assertThat(ch.getExecutionSeq()).isGreaterThan(childAttempts.get(i - 1).getExecutionSeq());
            }
        }
        assertThat(invIds).hasSize(3);
    }

    @Test
    void tryCatchFinallyCoversTrySuccessFatalBypassUnhandledFailureCustomErrorVarNestingAndRowIsolation() {
        AtomicInteger catchCalls = new AtomicInteger(0);
        AtomicInteger finallyCalls = new AtomicInteger(0);

        NodeExecutor dispatcher = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                String id = nodeContext.getNode().getId();
                ExecutionVariableStack vs = nodeContext.getFlowContext().getVariableStack();
                StepExecutionResult r = new StepExecutionResult(id, nodeContext.getExecutionSeq(), id, ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(id);
                r.setParentInvocationId(nodeContext.getParentInvocationId());
                r.setAttemptNumber(nodeContext.getAttemptNumber());
                r.setExecutionSeq(nodeContext.getExecutionSeq());
                r.setStepIndex(nodeContext.getExecutionSeq());

                if (id.equals("a-fatal")) {
                    r.setStatus(StepExecutionStatus.ERROR);
                    r.setErrorCode("BROWSER_CRASHED");
                    r.setErrorMessage("Renderer died");
                    return InvocationOutcome.abortFailed(r);
                }
                if (id.equals("a-try-fail-unhandled") || id.equals("a-try-fail-custom")) {
                    r.setStatus(StepExecutionStatus.FAILED);
                    r.setErrorCode("TRY_BOOM");
                    r.setErrorMessage("Original try error");
                    return InvocationOutcome.abortFailed(r);
                }
                if (id.equals("a-catch-track")) {
                    catchCalls.incrementAndGet();
                }
                if (id.equals("a-catch-custom")) {
                    catchCalls.incrementAndGet();
                    assertThat(vs.get("customErr")).isEqualTo("Original try error");
                    assertThat(vs.get("customErr.code")).isEqualTo("TRY_BOOM");
                    assertThat(vs.get("_error")).isNull();
                }
                if (id.equals("a-finally-track")) {
                    finallyCalls.incrementAndGet();
                    assertThat(vs.get("customErr")).isNull();
                    assertThat(vs.get("_error")).isNull();
                }
                if (id.equals("a-check-clean-row")) {
                    assertThat(vs.get("_error")).isNull();
                    assertThat(vs.get("customErr")).isNull();
                }
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(dispatcher, new TryCatchNodeExecutor(), new RetryNodeExecutor()));

        // 5.1 TRY success skips CATCH and runs FINALLY once
        TryCatchNode tcSuccess = new TryCatchNode();
        tcSuccess.setId("tc-ok");
        tcSuccess.setTryNodes(List.of(action("a-try-ok", "Try OK")));
        tcSuccess.setCatchNodes(List.of(action("a-catch-track", "Catch Track")));
        tcSuccess.setFinallyNodes(List.of(action("a-finally-track", "Finally Track")));
        FlowExecutionResult resOk = engine.execute(List.of(tcSuccess), new FlowExecutionContext(
                "exec-tc-ok", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()));
        assertThat(resOk.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(catchCalls.get()).isZero();
        assertThat(finallyCalls.get()).isEqualTo(1);

        // 5.2 Fatal failure inside TRY bypasses CATCH, runs FINALLY once, preserves ERROR/BROWSER_CRASHED
        catchCalls.set(0);
        finallyCalls.set(0);
        TryCatchNode tcFatal = new TryCatchNode();
        tcFatal.setId("tc-fatal");
        tcFatal.setTryNodes(List.of(action("a-fatal", "Fatal Try")));
        tcFatal.setCatchNodes(List.of(action("a-catch-track", "Catch Track")));
        tcFatal.setFinallyNodes(List.of(action("a-finally-track", "Finally Track")));
        FlowExecutionResult resFatal = engine.execute(List.of(tcFatal), new FlowExecutionContext(
                "exec-tc-fatal", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()));
        assertThat(resFatal.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(catchCalls.get()).isZero();
        assertThat(finallyCalls.get()).isEqualTo(1);
        StepExecutionResult fatalParent = resFatal.getInvocationResults().stream()
                .filter(r -> "tc-fatal".equals(r.getAuthoredNodeId())).findFirst().orElseThrow();
        assertThat(fatalParent.getErrorCode()).isEqualTo("BROWSER_CRASHED");

        // 5.3 Unhandled TRY failure with passing FINALLY preserves original TRY failure
        finallyCalls.set(0);
        TryCatchNode tcUnhandled = new TryCatchNode();
        tcUnhandled.setId("tc-unhandled");
        tcUnhandled.setTryNodes(List.of(action("a-try-fail-unhandled", "Unhandled Try")));
        tcUnhandled.setFinallyNodes(List.of(action("a-finally-track", "Finally Track")));
        FlowExecutionResult resUnhandled = engine.execute(List.of(tcUnhandled), new FlowExecutionContext(
                "exec-tc-unh", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()));
        assertThat(resUnhandled.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(finallyCalls.get()).isEqualTo(1);
        StepExecutionResult unhandledParent = resUnhandled.getInvocationResults().stream()
                .filter(r -> "tc-unhandled".equals(r.getAuthoredNodeId())).findFirst().orElseThrow();
        assertThat(unhandledParent.getErrorCode()).isEqualTo("TRY_BOOM");
        assertThat(unhandledParent.getErrorMessage()).isEqualTo("Original try error");

        // 5.5 Custom errorVariableName + 5.6 Nested TRY_CATCH -> RETRY + 5.7 Row isolation
        catchCalls.set(0);
        finallyCalls.set(0);
        RetryNode nestedTryRetry = new RetryNode();
        nestedTryRetry.setId("nested-retry-in-try");
        RetryPolicy rp = new RetryPolicy();
        rp.setMaxAttempts(2);
        rp.setBackoffMs(0L);
        nestedTryRetry.setPolicy(rp);
        nestedTryRetry.setNodes(List.of(action("a-try-fail-custom", "Try Retry Fail")));

        TryCatchNode tcCustomNested = new TryCatchNode();
        tcCustomNested.setId("tc-custom-nested");
        tcCustomNested.setErrorVariableName("customErr");
        tcCustomNested.setTryNodes(List.of(nestedTryRetry));
        tcCustomNested.setCatchNodes(List.of(action("a-catch-custom", "Catch Custom")));
        tcCustomNested.setFinallyNodes(List.of(action("a-finally-track", "Finally Track")));

        FlowExecutionResult row0 = engine.execute(List.of(tcCustomNested), new FlowExecutionContext(
                "exec-row0", "p1", 0, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(Map.of("rowVal", "r0")), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()));
        assertThat(row0.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(catchCalls.get()).isEqualTo(1);
        assertThat(finallyCalls.get()).isEqualTo(1);

        FlowExecutionResult row1 = engine.execute(List.of(action("a-check-clean-row", "Check Row 1")), new FlowExecutionContext(
                "exec-row1", "p1", 1, 1L, null, id -> null, tempDir, 5000,
                new ExecutionVariableStack(Map.of("rowVal", "r1")), Map.of(), ExecutionGuard.NOOP, FlowTelemetrySink.NOOP, null, null, Map.of()));
        assertThat(row1.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
    }
}
