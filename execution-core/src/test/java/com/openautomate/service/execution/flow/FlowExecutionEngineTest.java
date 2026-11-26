package com.openautomate.service.execution.flow;

import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.ConditionalNode;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.TestNode;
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

class FlowExecutionEngineTest {

    private StepExecutor stepExecutor;
    private FlowExecutionEngine engine;

    @BeforeEach
    void setUp() {
        stepExecutor = Mockito.mock(StepExecutor.class);
        engine = new FlowExecutionEngine(stepExecutor, new VariableInterpolator());
    }

    @Test
    void executesSequentialActionNodesAndEmitsLifecycleRevisions() {
        List<StepExecutionResult> startedEvents = new ArrayList<>();
        List<StepExecutionResult> completedEvents = new ArrayList<>();

        when(stepExecutor.executeStep(any(), eq("proj-1"), any(TestStep.class), anyInt(), anyInt(), isNull(), isNull()))
                .thenAnswer(inv -> {
                    TestStep s = inv.getArgument(2);
                    int idx = inv.getArgument(3);
                    StepExecutionResult r = new StepExecutionResult(s.getId(), idx, s.getName(), s.getAction());
                    r.setStatus(StepExecutionStatus.PASSED);
                    r.setDurationMs(15L);
                    return r;
                });

        List<TestNode> nodes = List.of(
                new ActionNode("n-1", "Open", ActionType.OPEN_URL, null, Map.of("url", "https://app.test/${env}")),
                new ActionNode("n-2", "Click", ActionType.CLICK, "obj-btn", Map.of())
        );

        FlowTelemetrySink sink = new FlowTelemetrySink() {
            @Override
            public void onInvocationStarted(StepExecutionResult startedEvent) {
                startedEvents.add(startedEvent);
            }

            @Override
            public void onInvocationCompleted(StepExecutionResult terminalEvent) {
                completedEvents.add(terminalEvent);
            }
        };

        FlowExecutionContext ctx = new FlowExecutionContext(
                "exec-1", "proj-1", 1, 1L,
                Mockito.mock(BrowserSessionContext.class), null, null, 10000,
                new ExecutionVariableStack(Map.of("env", "staging")),
                Map.of(), ExecutionGuard.NOOP, sink, null, null, Map.of()
        );

        FlowExecutionResult result = engine.execute(nodes, ctx);

        assertThat(result.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);
        assertThat(startedEvents).hasSize(2);
        assertThat(completedEvents).hasSize(2);
        assertThat(startedEvents).allSatisfy(ev -> {
            assertThat(ev.getStatus()).isEqualTo(StepExecutionStatus.RUNNING);
            assertThat(ev.getInvocationRevision()).isEqualTo(1L);
            assertThat(ev.getEventId()).isNotBlank();
        });
        assertThat(completedEvents).allSatisfy(ev -> {
            assertThat(ev.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(ev.getInvocationRevision()).isEqualTo(2L);
            assertThat(ev.getNodeType()).isEqualTo(NodeType.ACTION);
        });
        assertThat(completedEvents.get(0).getInvocationId()).isEqualTo(startedEvents.get(0).getInvocationId());
        assertThat(completedEvents.get(0).getExecutionPath()).isEqualTo("nodes[0]");
        assertThat(completedEvents.get(0).getExecutionSeq()).isEqualTo(1);
        assertThat(completedEvents.get(1).getExecutionSeq()).isEqualTo(2);
    }

    @Test
    void abortsAndSkipsRemainingNodesWhenStepFails() {
        when(stepExecutor.executeStep(any(), eq("proj-1"), any(TestStep.class), eq(1), anyInt(), isNull(), isNull()))
                .thenAnswer(inv -> {
                    StepExecutionResult r = new StepExecutionResult("n-1", 1, "Fail Step", ActionType.CLICK);
                    r.setStatus(StepExecutionStatus.FAILED);
                    r.setErrorMessage("Button not found");
                    return r;
                });

        List<TestNode> nodes = List.of(
                new ActionNode("n-1", "Fail Step", ActionType.CLICK, "obj-1", Map.of()),
                new ActionNode("n-2", "Skipped Step", ActionType.CLICK, "obj-2", Map.of())
        );

        FlowExecutionContext ctx = new FlowExecutionContext(
                "exec-2", "proj-1", 1, 1L,
                Mockito.mock(BrowserSessionContext.class), null, null, 10000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP,
                FlowTelemetrySink.NOOP, null, null, Map.of()
        );

        FlowExecutionResult result = engine.execute(nodes, ctx);

        assertThat(result.getStatus()).isEqualTo(FlowExecutionStatus.FAILED);
        assertThat(result.getFailedExecutionSeq()).isEqualTo(1);
        assertThat(result.getFailedInvocationId()).isNotBlank();
        assertThat(result.getInvocationResults()).hasSize(2);
        assertThat(result.getInvocationResults().get(0).getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(result.getInvocationResults().get(1).getStatus()).isEqualTo(StepExecutionStatus.SKIPPED);
        assertThat(result.getInvocationResults().get(1).getSkipReason()).isEqualTo("PRECEDING_STEP_FAILED");
    }

    @Test
    void explicitlyRejectsReservedFutureNodesAsUnsupportedNodeType() {
        TestNode unsupportedStub = Mockito.mock(TestNode.class);
        Mockito.when(unsupportedStub.getId()).thenReturn("stub-1");
        Mockito.when(unsupportedStub.getName()).thenReturn("Unregistered Node");
        Mockito.when(unsupportedStub.getNodeType()).thenReturn(null);

        List<TestNode> nodes = List.of(
                unsupportedStub,
                new ActionNode("n-after", "Never Runs", ActionType.OPEN_URL, null, Map.of("url", "https://example.com"))
        );

        FlowExecutionContext ctx = new FlowExecutionContext(
                "exec-3", "proj-1", 1, 1L,
                Mockito.mock(BrowserSessionContext.class), null, null, 10000,
                new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP,
                FlowTelemetrySink.NOOP, null, null, Map.of()
        );

        FlowExecutionResult result = engine.execute(nodes, ctx);

        assertThat(result.getStatus()).isEqualTo(FlowExecutionStatus.ERROR);
        assertThat(result.getErrorMessage()).contains("Phase 1");
        assertThat(result.getInvocationResults()).hasSize(2);
        assertThat(result.getInvocationResults().get(0).getStatus()).isEqualTo(StepExecutionStatus.ERROR);
        assertThat(result.getInvocationResults().get(0).getErrorCode()).isEqualTo("UNSUPPORTED_NODE_TYPE");
        assertThat(result.getInvocationResults().get(0).getAction()).isNull();
        assertThat(result.getInvocationResults().get(1).getStatus()).isEqualTo(StepExecutionStatus.SKIPPED);
        assertThat(result.getInvocationResults().get(1).getSkipReason()).isEqualTo("UNSUPPORTED_NODE_TYPE");
    }

    @Test
    void respectsCancellationGuardAndSkipsRemainingNodes() {
        AtomicBoolean cancelled = new AtomicBoolean(true);
        ExecutionGuard guard = cancelled::get;

        List<TestNode> nodes = List.of(
                new ActionNode("n-1", "Step 1", ActionType.OPEN_URL, null, Map.of("url", "https://example.com"))
        );

        FlowExecutionContext ctx = new FlowExecutionContext(
                "exec-4", "proj-1", 1, 1L,
                Mockito.mock(BrowserSessionContext.class), null, null, 10000,
                new ExecutionVariableStack(), Map.of(), guard,
                FlowTelemetrySink.NOOP, null, null, Map.of()
        );

        FlowExecutionResult result = engine.execute(nodes, ctx);

        assertThat(result.getStatus()).isEqualTo(FlowExecutionStatus.CANCELLED);
        assertThat(result.getInvocationResults()).hasSize(1);
        assertThat(result.getInvocationResults().get(0).getStatus()).isEqualTo(StepExecutionStatus.SKIPPED);
        assertThat(result.getInvocationResults().get(0).getSkipReason()).isEqualTo("EXECUTION_CANCELLED");
    }
}
