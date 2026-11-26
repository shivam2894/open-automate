package com.openautomate.service.telemetry;

import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.NodeType;
import com.openautomate.repository.StepExecutionResultJpaRepository;
import com.openautomate.repository.entity.StepExecutionResultEntity;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlaywrightStepMetricsServiceTest {

    private static final Set<String> FORBIDDEN_HIGH_CARDINALITY_TAGS = Set.of(
            "executionId", "execution_id",
            "invocationId", "invocation_id",
            "testCaseId", "test_case_id",
            "projectId", "project_id",
            "workerId", "worker_id",
            "executionPath", "execution_path"
    );

    @Test
    void startupPrepopulationHandlesNullActionContainerNodesAndBoundedTags() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        StepExecutionResultJpaRepository repo = mock(StepExecutionResultJpaRepository.class);

        StepExecutionResultEntity actionRow = entity(NodeType.ACTION, ActionType.CLICK, StepExecutionStatus.PASSED, 25, null, null, null, null);
        StepExecutionResultEntity condTrue = entity(NodeType.CONDITIONAL, null, StepExecutionStatus.PASSED, 5, null, true, null, null);
        StepExecutionResultEntity condFalse = entity(NodeType.CONDITIONAL, null, StepExecutionStatus.PASSED, 5, null, false, null, null);
        StepExecutionResultEntity condErr = entity(NodeType.CONDITIONAL, null, StepExecutionStatus.ERROR, 5, "CONDITION_ERROR", null, null, null);
        StepExecutionResultEntity branchSkipped = entity(NodeType.ACTION, ActionType.CLICK, StepExecutionStatus.SKIPPED, 0, "BRANCH_NOT_TAKEN", null, null, null);
        StepExecutionResultEntity retryNode = entity(NodeType.RETRY, null, StepExecutionStatus.PASSED, 120, null, null, 3, null);
        StepExecutionResultEntity loopNode = entity(NodeType.LOOP, null, StepExecutionStatus.PASSED, 300, null, null, null, 7);
        StepExecutionResultEntity compNode = entity(NodeType.CALL_COMPONENT, null, StepExecutionStatus.PASSED, 80, null, null, null, null);

        when(repo.findAll()).thenReturn(List.of(
                actionRow, condTrue, condFalse, condErr, branchSkipped, retryNode, loopNode, compNode
        ));

        PlaywrightStepMetricsService service = new PlaywrightStepMetricsService(registry, repo);
        service.initialize();

        assertThat(registry.get("openautomate_condition_evaluations_total").tag("outcome", "TRUE").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_condition_evaluations_total").tag("outcome", "FALSE").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_condition_evaluations_total").tag("outcome", "EVALUATION_ERROR").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_retry_outcomes_total").tag("status", "PASSED").tag("attempt_bucket", "3_PLUS").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_loop_outcomes_total").tag("status", "PASSED").tag("iteration_bucket", "6_20").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_invocation_executions_total")
                .tag("node_type", "ACTION")
                .tag("action_or_node", "CLICK")
                .tag("status", "SKIPPED")
                .tag("skip_reason", "BRANCH_NOT_TAKEN")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_invocation_executions_total")
                .tag("node_type", "CALL_COMPONENT")
                .tag("action_or_node", "CALL_COMPONENT")
                .tag("status", "PASSED")
                .tag("skip_reason", "NONE")
                .counter().count()).isEqualTo(1.0);

        for (Meter meter : registry.getMeters()) {
            meter.getId().getTags().forEach(t ->
                    assertThat(FORBIDDEN_HIGH_CARDINALITY_TAGS).doesNotContain(t.getKey()));
        }
    }

    @Test
    void liveRecordInvocationMatchesStartupClassificationParity() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        PlaywrightStepMetricsService service = new PlaywrightStepMetricsService(registry, null);
        service.initialize();

        StepExecutionResult liveLoop = new StepExecutionResult();
        liveLoop.setNodeType(NodeType.LOOP);
        liveLoop.setStatus(StepExecutionStatus.PASSED);
        liveLoop.setDurationMs(450);
        liveLoop.setLoopIteration(25);
        service.recordInvocation(liveLoop);

        StepExecutionResult liveCondErr = new StepExecutionResult();
        liveCondErr.setNodeType(NodeType.CONDITIONAL);
        liveCondErr.setStatus(StepExecutionStatus.ERROR);
        liveCondErr.setSkipReason("CONDITION_ERROR");
        liveCondErr.setDurationMs(12);
        service.recordInvocation(liveCondErr);

        assertThat(registry.get("openautomate_loop_outcomes_total")
                .tag("status", "PASSED")
                .tag("iteration_bucket", "21_PLUS")
                .counter().count()).isEqualTo(1.0);
        assertThat(registry.get("openautomate_condition_evaluations_total")
                .tag("outcome", "EVALUATION_ERROR")
                .counter().count()).isEqualTo(1.0);
    }

    private static StepExecutionResultEntity entity(NodeType nodeType,
                                                    ActionType action,
                                                    StepExecutionStatus status,
                                                    long durationMs,
                                                    String skipReason,
                                                    Boolean conditionOutcome,
                                                    Integer attemptNumber,
                                                    Integer loopIteration) {
        StepExecutionResultEntity e = new StepExecutionResultEntity();
        e.setNodeType(nodeType);
        e.setAction(action);
        e.setStatus(status);
        e.setDurationMs(durationMs);
        e.setSkipReason(skipReason);
        e.setConditionOutcome(conditionOutcome);
        e.setAttemptNumber(attemptNumber);
        e.setLoopIteration(loopIteration);
        return e;
    }
}
