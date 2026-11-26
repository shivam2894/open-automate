package com.openautomate.service.execution;

import com.openautomate.model.ActionType;
import com.openautomate.model.execution.*;
import com.openautomate.model.flow.NodeType;
import com.openautomate.service.telemetry.PlatformExecutionMetricsService;
import com.openautomate.service.telemetry.PlaywrightStepMetricsService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 1-9 End-to-End Lifecycle, Report Export & Telemetry Correlation Audit Test.
 */
class Phase1To9EndToEndLifecycleAuditTest {

    @Test
    void composedHierarchy_exportsHtmlAndJson_andRecordsAllPhase9TelemetryMetrics() {
        ExecutionResult result = new ExecutionResult();
        result.setExecutionId("exec-e2e-audit");
        result.setProjectId("proj-audit");
        result.setTestCaseId("tc-audit");
        result.setTestCaseName("Phase 1-9 Composed Audit Flow");
        result.setStatus(ExecutionStatus.PASSED);
        result.setStartTime(Instant.parse("2026-11-26T08:00:00Z"));
        result.setEndTime(Instant.parse("2026-11-26T08:00:03Z"));
        result.setDurationMs(3000);
        result.setTraceMode(TraceRecordingMode.ON_FAILURE);

        StepExecutionResult callComp = new StepExecutionResult();
        callComp.setInvocationId("inv-call-1");
        callComp.setNodeType(NodeType.CALL_COMPONENT);
        callComp.setComponentId("comp-pipeline");
        callComp.setExecutionSeq(1);
        callComp.setStepName("Call Pipeline Component");
        callComp.setStatus(StepExecutionStatus.PASSED);
        callComp.setDurationMs(2500);

        StepExecutionResult loop = new StepExecutionResult();
        loop.setInvocationId("inv-loop-1");
        loop.setParentInvocationId("inv-call-1");
        loop.setNodeType(NodeType.LOOP);
        loop.setExecutionSeq(2);
        loop.setStepName("For Each Item");
        loop.setStatus(StepExecutionStatus.PASSED);
        loop.setDurationMs(2200);

        StepExecutionResult retryAttempt1 = new StepExecutionResult();
        retryAttempt1.setInvocationId("inv-act-retry-1");
        retryAttempt1.setParentInvocationId("inv-loop-1");
        retryAttempt1.setNodeType(NodeType.ACTION);
        retryAttempt1.setAction(ActionType.CLICK);
        retryAttempt1.setExecutionSeq(3);
        retryAttempt1.setLoopIteration(1);
        retryAttempt1.setAttemptNumber(1);
        retryAttempt1.setStepName("Flaky Click");
        retryAttempt1.setStatus(StepExecutionStatus.FAILED);
        retryAttempt1.setErrorMessage("Recovered failure");
        retryAttempt1.setDurationMs(150);

        StepExecutionResult retryAttempt2 = new StepExecutionResult();
        retryAttempt2.setInvocationId("inv-act-retry-2");
        retryAttempt2.setParentInvocationId("inv-loop-1");
        retryAttempt2.setNodeType(NodeType.ACTION);
        retryAttempt2.setAction(ActionType.CLICK);
        retryAttempt2.setExecutionSeq(4);
        retryAttempt2.setLoopIteration(1);
        retryAttempt2.setAttemptNumber(2);
        retryAttempt2.setStepName("Flaky Click");
        retryAttempt2.setStatus(StepExecutionStatus.PASSED);
        retryAttempt2.setDurationMs(120);

        StepExecutionResult skippedBranch = new StepExecutionResult();
        skippedBranch.setInvocationId("inv-bnt-1");
        skippedBranch.setParentInvocationId("inv-loop-1");
        skippedBranch.setNodeType(NodeType.ACTION);
        skippedBranch.setAction(ActionType.CLICK);
        skippedBranch.setExecutionSeq(5);
        skippedBranch.setLoopIteration(1);
        skippedBranch.setStepName("Skipped Else Branch");
        skippedBranch.setStatus(StepExecutionStatus.SKIPPED);
        skippedBranch.setSkipReason("BRANCH_NOT_TAKEN");
        skippedBranch.setDurationMs(0);

        result.setStepResults(List.of(callComp, loop, retryAttempt1, retryAttempt2, skippedBranch));

        ExecutionReportExporter exporter = new ExecutionReportExporter();
        String html = exporter.exportExecutionToHtml(result, List.of());
        String json = exporter.exportExecutionToJson(result);

        assertThat(html).contains("Phase 1-9 Composed Audit Flow");
        assertThat(html).contains("inv-call-1");
        assertThat(html).contains("inv-act-retry-2");
        assertThat(html).contains("BRANCH_NOT_TAKEN");
        assertThat(json).contains("inv-call-1").contains("comp-pipeline");

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        PlaywrightStepMetricsService stepMetrics = new PlaywrightStepMetricsService(registry, null);
        stepMetrics.initialize();
        for (StepExecutionResult step : result.getStepResults()) {
            stepMetrics.recordInvocation(step);
        }
        PlatformExecutionMetricsService platformMetrics = new PlatformExecutionMetricsService(registry, null);
        platformMetrics.initialize();
        platformMetrics.recordTerminalExecution(ExecutionStatus.PASSED);

        assertThat(registry.get("openautomate_invocation_executions_total")
                .tag("node_type", "CALL_COMPONENT")
                .tag("action_or_node", "CALL_COMPONENT")
                .tag("status", "PASSED")
                .tag("skip_reason", "NONE")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_invocation_executions_total")
                .tag("node_type", "LOOP")
                .tag("action_or_node", "LOOP")
                .tag("status", "PASSED")
                .tag("skip_reason", "NONE")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_execution_terminal_outcomes_total")
                .tag("status", "PASSED").counter().count()).isEqualTo(1.0);
    }
}
