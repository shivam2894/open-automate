package com.openautomate.service.execution.flow;

import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.*;
import com.openautomate.service.data.VariableInterpolator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class Phase7ComponentExecutionCoreTest {

    @TempDir
    Path tempDir;

    private CallComponentNode call(String id, String compId, Map<String, Object> in, Map<String, String> out) {
        CallComponentNode n = new CallComponentNode();
        n.setId(id);
        n.setComponentId(compId);
        n.setInputBindings(in);
        n.setOutputBindings(out);
        return n;
    }

    private ActionNode action(String id, String name) {
        return new ActionNode(id, name, ActionType.CLICK, "obj-1", Map.of());
    }

    private FlowExecutionContext newCtx(String execId, ExecutionVariableStack vs, ExecutionGuard guard, ComponentResolver resolver) {
        FlowExecutionContext ctx = new FlowExecutionContext(
                execId, "p1", 1, 1L, null, id -> null, tempDir, 5000,
                vs, Map.of(), guard, FlowTelemetrySink.NOOP, null, null, Map.of()
        );
        ctx.setComponentResolver(resolver);
        return ctx;
    }

    @Test
    void bindsInputsDefaultsOutputsAndIsolatesComponentLocalScope() {
        List<String> observed = new ArrayList<>();
        NodeExecutor customAction = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                ExecutionVariableStack vs = nodeContext.getFlowContext().getVariableStack();
                observed.add(nodeContext.getNode().getId() + ":" + vs.get("username") + ":" + vs.get("retries"));
                vs.set("internalSecret", "do-not-leak", VariableScope.LOCAL);
                vs.set("outToken", "tok-" + vs.get("username"), VariableScope.LOCAL);
                StepExecutionResult r = new StepExecutionResult(nodeContext.getNode().getId(), nodeContext.getExecutionSeq(), "Act", ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(nodeContext.getNode().getId());
                r.setParentInvocationId(nodeContext.getParentInvocationId());
                r.setComponentId(nodeContext.getComponentId());
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        FlowComponent loginComp = new FlowComponent();
        loginComp.setId("comp-login");
        loginComp.setName("Login Component");
        loginComp.setInputParameters(List.of(
                new ComponentParameterDefinition("username", ComponentParameterType.STRING, true, null),
                new ComponentParameterDefinition("retries", ComponentParameterType.NUMBER, false, "2")
        ));
        loginComp.setOutputParameters(List.of(
                new ComponentParameterDefinition("outToken", ComponentParameterType.STRING, false, null)
        ));
        loginComp.setNodes(List.of(action("a-login", "Do Login")));

        ComponentResolver resolver = new ComponentResolver() {
            @Override public Optional<List<TestNode>> resolveComponentNodes(String p, String id) {
                return "comp-login".equals(id) ? Optional.of(loginComp.getNodes()) : Optional.empty();
            }
            @Override public Optional<FlowComponent> resolveComponent(String p, String id) {
                return "comp-login".equals(id) ? Optional.of(loginComp) : Optional.empty();
            }
        };

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(
                customAction,
                new CallComponentNodeExecutor(new VariableInterpolator())
        ));

        ExecutionVariableStack vs = new ExecutionVariableStack(Map.of("callerUser", "alice"));
        FlowExecutionContext ctx = newCtx("e-c1", vs, ExecutionGuard.NOOP, resolver);
        FlowExecutionResult res = engine.execute(List.of(
                call("call-1", "comp-login", Map.of("username", "${callerUser}"), Map.of("outToken", "sessionToken")),
                call("call-2", "comp-login", Map.of("username", "bob", "retries", "5"), Map.of("outToken", "bobToken"))
        ), ctx);

        assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(observed).containsExactly("a-login:alice:2", "a-login:bob:5");
        assertThat(vs.get("sessionToken")).isEqualTo("tok-alice");
        assertThat(vs.get("bobToken")).isEqualTo("tok-bob");
        // Component-local variables must not leak into caller
        assertThat(vs.get("internalSecret")).isNull();
        assertThat(vs.get("username")).isNull();
        assertThat(vs.get("outToken")).isNull();

        // Missing required parameter -> ERROR
        FlowExecutionResult missingReq = engine.execute(
                List.of(call("call-bad", "comp-login", Map.of(), Map.of())),
                newCtx("e-c2", new ExecutionVariableStack(), ExecutionGuard.NOOP, resolver)
        );
        assertThat(missingReq.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(missingReq.getErrorMessage()).contains("Missing required input parameter 'username'");

        // Unknown argument -> ERROR
        FlowExecutionResult unknownArg = engine.execute(
                List.of(call("call-unk", "comp-login", Map.of("username", "a", "extra", "1"), Map.of())),
                newCtx("e-c3", new ExecutionVariableStack(), ExecutionGuard.NOOP, resolver)
        );
        assertThat(unknownArg.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(unknownArg.getErrorMessage()).contains("Unknown input argument 'extra'");

        // Type mismatch -> ERROR
        FlowExecutionResult badType = engine.execute(
                List.of(call("call-type", "comp-login", Map.of("username", "a", "retries", "notANumber"), Map.of())),
                newCtx("e-c4", new ExecutionVariableStack(), ExecutionGuard.NOOP, resolver)
        );
        assertThat(badType.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(badType.getErrorMessage()).contains("expects NUMBER");
    }

    @Test
    void handlesNestedComponentsCyclesDepthLimitFailureOutputsAndLoopControl() {
        AtomicInteger bodyRuns = new AtomicInteger(0);
        NodeExecutor dispatcher = new NodeExecutor() {
            @Override public NodeType supportedType() { return NodeType.ACTION; }
            @Override public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine eng) {
                String id = nodeContext.getNode().getId();
                bodyRuns.incrementAndGet();
                StepExecutionResult r = new StepExecutionResult(id, nodeContext.getExecutionSeq(), id, ActionType.CLICK);
                r.setInvocationId(nodeContext.getInvocationId());
                r.setAuthoredNodeId(id);
                r.setParentInvocationId(nodeContext.getParentInvocationId());
                r.setComponentId(nodeContext.getComponentId());
                if ("a-fail".equals(id)) {
                    r.setStatus(StepExecutionStatus.FAILED);
                    r.setErrorCode("STEP_BOOM");
                    r.setErrorMessage("Inner component failed");
                    return InvocationOutcome.abortFailed(r);
                }
                nodeContext.getFlowContext().getVariableStack().set("compOut", "should-not-commit", VariableScope.LOCAL);
                r.setStatus(StepExecutionStatus.PASSED);
                return InvocationOutcome.normal(r);
            }
        };

        // Nested A -> B -> action
        FlowComponent compB = new FlowComponent();
        compB.setId("comp-B");
        compB.setNodes(List.of(action("a-in-b", "Action B")));

        FlowComponent compA = new FlowComponent();
        compA.setId("comp-A");
        compA.setNodes(List.of(call("call-b", "comp-B", Map.of(), Map.of())));

        // Cycle C -> C
        FlowComponent compCycle = new FlowComponent();
        compCycle.setId("comp-cycle");
        compCycle.setNodes(List.of(call("call-self", "comp-cycle", Map.of(), Map.of())));

        // Failing component
        FlowComponent compFail = new FlowComponent();
        compFail.setId("comp-fail");
        compFail.setOutputParameters(List.of(new ComponentParameterDefinition("compOut", ComponentParameterType.STRING, false, null)));
        compFail.setNodes(List.of(action("a-ok-pre", "Pre"), action("a-fail", "Fail")));

        // Component emitting BREAK inside a loop
        FlowComponent compBreak = new FlowComponent();
        compBreak.setId("comp-break");
        LoopControlNode brk = new LoopControlNode();
        brk.setId("brk-in-comp");
        brk.setControlType(LoopControlType.BREAK);
        compBreak.setNodes(List.of(brk));

        Map<String, FlowComponent> reg = Map.of(
                "comp-A", compA,
                "comp-B", compB,
                "comp-cycle", compCycle,
                "comp-fail", compFail,
                "comp-break", compBreak
        );
        ComponentResolver resolver = new ComponentResolver() {
            @Override public Optional<List<TestNode>> resolveComponentNodes(String p, String id) {
                return Optional.ofNullable(reg.get(id)).map(FlowComponent::getNodes);
            }
            @Override public Optional<FlowComponent> resolveComponent(String p, String id) {
                return Optional.ofNullable(reg.get(id));
            }
        };

        FlowExecutionEngine engine = new FlowExecutionEngine(List.of(
                dispatcher,
                new CallComponentNodeExecutor(new VariableInterpolator()),
                new LoopNodeExecutor((g, c) -> ConditionEvaluationResult.ofTrue("t")),
                new LoopControlNodeExecutor()
        ));

        // 1. Nested A -> B
        FlowExecutionResult nestedRes = engine.execute(
                List.of(call("call-a", "comp-A", Map.of(), Map.of())),
                newCtx("e-nest", new ExecutionVariableStack(), ExecutionGuard.NOOP, resolver)
        );
        assertThat(nestedRes.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(nestedRes.getInvocationResults()).anyMatch(r -> "a-in-b".equals(r.getAuthoredNodeId()) && "comp-B".equals(r.getComponentId()));

        // 2. Cycle detection
        FlowExecutionResult cycleRes = engine.execute(
                List.of(call("call-cyc", "comp-cycle", Map.of(), Map.of())),
                newCtx("e-cyc", new ExecutionVariableStack(), ExecutionGuard.NOOP, resolver)
        );
        assertThat(cycleRes.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(cycleRes.getInvocationResults()).anyMatch(r -> "COMPONENT_CYCLE_DETECTED".equals(r.getErrorCode()));

        // 3. Failing component does NOT commit outputs
        ExecutionVariableStack failVs = new ExecutionVariableStack();
        FlowExecutionResult failRes = engine.execute(
                List.of(call("call-fail", "comp-fail", Map.of(), Map.of("compOut", "callerOut"))),
                newCtx("e-fail", failVs, ExecutionGuard.NOOP, resolver)
        );
        assertThat(failRes.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(failVs.get("callerOut")).isNull();

        // 4. Missing component -> COMPONENT_NOT_FOUND
        FlowExecutionResult missingRes = engine.execute(
                List.of(call("call-miss", "comp-does-not-exist", Map.of(), Map.of())),
                newCtx("e-miss", new ExecutionVariableStack(), ExecutionGuard.NOOP, resolver)
        );
        assertThat(missingRes.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(missingRes.getInvocationResults()).anyMatch(r -> "COMPONENT_NOT_FOUND".equals(r.getErrorCode()));

        // 5. BREAK inside component exits enclosing loop
        LoopNode loop = new LoopNode();
        loop.setId("loop-wrap");
        loop.setLoopType(LoopType.FOR_COUNT);
        loop.setCount(5);
        loop.setMaxIterations(5);
        loop.setBodyNodes(List.of(
                call("call-brk", "comp-break", Map.of(), Map.of()),
                action("a-after-brk", "Should Skip")
        ));
        bodyRuns.set(0);
        FlowExecutionResult loopBrkRes = engine.execute(
                List.of(loop),
                newCtx("e-lbrk", new ExecutionVariableStack(), ExecutionGuard.NOOP, resolver)
        );
        assertThat(loopBrkRes.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(bodyRuns.get()).isZero();
    }
}
