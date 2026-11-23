package com.openautomate.service.data;

import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.model.TestCase;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.execution.ExecutionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("DataProvider Parent Aggregation & Single-Expansion Tests")
public class DataProviderParentAggregationTest {

    private DataProviderExecutionOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        orchestrator = new DataProviderExecutionOrchestrator(null, null, null, null, null, null);
    }

    @Test
    @DisplayName("1. All children PASSED aggregates to PASSED")
    void testAllChildrenPassed() {
        List<ExecutionStatus> children = List.of(ExecutionStatus.PASSED, ExecutionStatus.PASSED, ExecutionStatus.PASSED);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(children, false, false);
        assertEquals(ExecutionStatus.PASSED, parent);
    }

    @Test
    @DisplayName("2. All children SKIPPED aggregates to SKIPPED")
    void testAllChildrenSkipped() {
        List<ExecutionStatus> children = List.of(ExecutionStatus.SKIPPED, ExecutionStatus.SKIPPED);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(children, false, false);
        assertEquals(ExecutionStatus.SKIPPED, parent);
    }

    @Test
    @DisplayName("3. Mixed PASSED and SKIPPED aggregates to PASSED")
    void testMixedPassedAndSkipped() {
        List<ExecutionStatus> children = List.of(ExecutionStatus.PASSED, ExecutionStatus.SKIPPED, ExecutionStatus.PASSED);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(children, false, false);
        assertEquals(ExecutionStatus.PASSED, parent);
    }

    @Test
    @DisplayName("4. Any FAILED child aggregates to FAILED")
    void testAnyFailedChild() {
        List<ExecutionStatus> children = List.of(ExecutionStatus.PASSED, ExecutionStatus.FAILED, ExecutionStatus.PASSED);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(children, false, false);
        assertEquals(ExecutionStatus.FAILED, parent);
    }

    @Test
    @DisplayName("5. Any ERROR child aggregates to ERROR (precedence over FAILED)")
    void testAnyErrorChildPrecedenceOverFailed() {
        List<ExecutionStatus> children = List.of(ExecutionStatus.PASSED, ExecutionStatus.FAILED, ExecutionStatus.ERROR);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(children, false, false);
        assertEquals(ExecutionStatus.ERROR, parent);
    }

    @Test
    @DisplayName("6. Cancellation without preceding failure aggregates to CANCELLED")
    void testCancellationWithoutPrecedingFailure() {
        List<ExecutionStatus> children = List.of(ExecutionStatus.PASSED, ExecutionStatus.CANCELLED, ExecutionStatus.SKIPPED);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(children, false, false);
        assertEquals(ExecutionStatus.CANCELLED, parent);

        // Parent cancellation requested with settled passed children
        List<ExecutionStatus> childrenPassed = List.of(ExecutionStatus.PASSED, ExecutionStatus.SKIPPED);
        ExecutionStatus parentWithFlag = orchestrator.aggregateParentStatus(childrenPassed, true, false);
        assertEquals(ExecutionStatus.CANCELLED, parentWithFlag);
    }

    @Test
    @DisplayName("7. Failure followed by cancellation aggregates to FAILED (authoritative failure cannot be overwritten)")
    void testFailureFollowedByCancellation() {
        List<ExecutionStatus> children = List.of(ExecutionStatus.FAILED, ExecutionStatus.CANCELLED, ExecutionStatus.SKIPPED);
        // Even with parentCancellationRequested = true, prior failure is authoritative
        ExecutionStatus parent = orchestrator.aggregateParentStatus(children, true, false);
        assertEquals(ExecutionStatus.FAILED, parent);
    }

    @Test
    @DisplayName("8. Error followed by cancellation aggregates to ERROR")
    void testErrorFollowedByCancellation() {
        List<ExecutionStatus> children = List.of(ExecutionStatus.ERROR, ExecutionStatus.CANCELLED);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(children, true, false);
        assertEquals(ExecutionStatus.ERROR, parent);
    }

    @Test
    @DisplayName("9. STOP_ON_FAILURE with remaining iterations skipped aggregates to FAILED or ERROR")
    void testStopOnFailureWithRemainingSkipped() {
        // Failed on iteration 1, remainder skipped
        List<ExecutionStatus> failFast = List.of(ExecutionStatus.FAILED, ExecutionStatus.SKIPPED, ExecutionStatus.SKIPPED);
        assertEquals(ExecutionStatus.FAILED, orchestrator.aggregateParentStatus(failFast, false, false));

        // Error on iteration 2, remainder skipped
        List<ExecutionStatus> errorFast = List.of(ExecutionStatus.PASSED, ExecutionStatus.ERROR, ExecutionStatus.SKIPPED);
        assertEquals(ExecutionStatus.ERROR, orchestrator.aggregateParentStatus(errorFast, false, false));
    }

    @Test
    @DisplayName("10. Parent cancellation while iterations are queued or running aggregates to CANCEL_PENDING")
    void testParentCancellationWhileRunningOrQueued() {
        List<ExecutionStatus> inFlight = List.of(ExecutionStatus.PASSED, ExecutionStatus.RUNNING, ExecutionStatus.QUEUED);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(inFlight, true, false);
        assertEquals(ExecutionStatus.CANCEL_PENDING, parent);

        List<ExecutionStatus> hasCancelPending = List.of(ExecutionStatus.PASSED, ExecutionStatus.CANCEL_PENDING);
        assertEquals(ExecutionStatus.CANCEL_PENDING, orchestrator.aggregateParentStatus(hasCancelPending, false, false));
    }

    @Test
    @DisplayName("11. In-flight iterations without cancellation aggregates to RUNNING")
    void testInFlightWithoutCancellationAggregatesToRunning() {
        List<ExecutionStatus> inFlight = List.of(ExecutionStatus.PASSED, ExecutionStatus.RUNNING);
        ExecutionStatus parent = orchestrator.aggregateParentStatus(inFlight, false, false);
        assertEquals(ExecutionStatus.RUNNING, parent);
    }

    @Test
    @DisplayName("12. DATASET_EMPTY diagnostic error aggregates to ERROR")
    void testDatasetEmptyAggregatesToError() {
        ExecutionStatus parent = orchestrator.aggregateParentStatus(Collections.emptyList(), false, true);
        assertEquals(ExecutionStatus.ERROR, parent);
    }

    @Test
    @DisplayName("13. shouldExpand enforces single logical expansion guarantee")
    void testShouldExpandSingleExpansionGuarantee() {
        TestCase testCase = new TestCase();
        DataProviderConfig config = new DataProviderConfig();
        config.setDatasetId("dataset-123");
        testCase.setDataProvider(config);

        // 1. Fresh standalone run -> SHOULD expand
        ExecutionRequest freshReq = new ExecutionRequest();
        assertTrue(orchestrator.shouldExpand(testCase, freshReq));

        // 2. Child iteration with dataIterationIndex -> MUST NOT expand
        ExecutionRequest childWithIndex = new ExecutionRequest();
        childWithIndex.setDataIterationIndex(2);
        assertFalse(orchestrator.shouldExpand(testCase, childWithIndex));

        // 3. Child iteration with parentExecutionId (even if index is null) -> MUST NOT expand
        ExecutionRequest childWithParentId = new ExecutionRequest();
        childWithParentId.setParentExecutionId("parent-exec-001");
        assertFalse(orchestrator.shouldExpand(testCase, childWithParentId));

        // 4. Suite-owned execution -> MUST NOT expand in ExecutionService
        ExecutionRequest suiteReq = new ExecutionRequest();
        suiteReq.setSuiteExecutionId("suite-exec-001");
        assertFalse(orchestrator.shouldExpand(testCase, suiteReq));

        // 5. Test case without data provider -> MUST NOT expand
        TestCase plainTc = new TestCase();
        assertFalse(orchestrator.shouldExpand(plainTc, freshReq));
    }
}
