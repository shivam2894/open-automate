package com.openautomate.service.execution;

import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.ExecutionTarget;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionResult;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.suite.SuiteExecutionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExecutionTargetResolverTest {

    private final ExecutionTargetResolver resolver = new ExecutionTargetResolver();

    @Test
    void resolve_legacyDistributedTrue_returnsDistributedGrid() {
        ExecutionRequest req = new ExecutionRequest();
        req.setDistributed(true);

        var resolved = resolver.resolve(req, null);
        assertEquals(ExecutionTarget.DISTRIBUTED_GRID, resolved.executionTarget());
        assertTrue(resolved.isDistributed());
        assertNull(resolved.targetWorkerId());
    }

    @Test
    void resolve_legacyDistributedFalse_returnsLocalEngine() {
        ExecutionRequest req = new ExecutionRequest();
        req.setDistributed(false);

        var resolved = resolver.resolve(req, mock(ExecutionDispatchService.class));
        assertEquals(ExecutionTarget.LOCAL_ENGINE, resolved.executionTarget());
        assertFalse(resolved.isDistributed());
    }

    @Test
    void resolve_legacyDistributedNull_usesActiveWorkers() {
        ExecutionDispatchService dispatchService = mock(ExecutionDispatchService.class);
        when(dispatchService.hasActiveWorkers()).thenReturn(true);

        ExecutionRequest req = new ExecutionRequest();
        assertEquals(ExecutionTarget.DISTRIBUTED_GRID, resolver.resolve(req, dispatchService).executionTarget());

        when(dispatchService.hasActiveWorkers()).thenReturn(false);
        assertEquals(ExecutionTarget.LOCAL_ENGINE, resolver.resolve(req, dispatchService).executionTarget());
        assertEquals(ExecutionTarget.LOCAL_ENGINE, resolver.resolve(req, null).executionTarget());
    }

    @Test
    void resolve_explicitTargetsAndCompatibleDistributedFlags() {
        ExecutionRequest localReq = new ExecutionRequest();
        localReq.setExecutionTarget(ExecutionTarget.LOCAL_ENGINE);
        localReq.setDistributed(false);
        assertEquals(ExecutionTarget.LOCAL_ENGINE, resolver.resolve(localReq, null).executionTarget());

        ExecutionRequest gridReq = new ExecutionRequest();
        gridReq.setExecutionTarget(ExecutionTarget.DISTRIBUTED_GRID);
        gridReq.setDistributed(true);
        assertEquals(ExecutionTarget.DISTRIBUTED_GRID, resolver.resolve(gridReq, null).executionTarget());
    }

    @Test
    void resolve_personalAgent_failsFastWith409InPhase1_neverFallsBack() {
        ExecutionRequest req = new ExecutionRequest();
        req.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        req.setTargetWorkerId("agent-1");

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> resolver.resolve(req, null));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    void resolve_conflictingCombinations_throwIllegalArgumentException400() {
        ExecutionRequest localWithTrue = new ExecutionRequest();
        localWithTrue.setExecutionTarget(ExecutionTarget.LOCAL_ENGINE);
        localWithTrue.setDistributed(true);
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(localWithTrue, null));

        ExecutionRequest gridWithFalse = new ExecutionRequest();
        gridWithFalse.setExecutionTarget(ExecutionTarget.DISTRIBUTED_GRID);
        gridWithFalse.setDistributed(false);
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(gridWithFalse, null));

        ExecutionRequest personalWithFalse = new ExecutionRequest();
        personalWithFalse.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        personalWithFalse.setDistributed(false);
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(personalWithFalse, null));

        ExecutionRequest workerOnLocal = new ExecutionRequest();
        workerOnLocal.setExecutionTarget(ExecutionTarget.LOCAL_ENGINE);
        workerOnLocal.setTargetWorkerId("agent-1");
        assertThrows(IllegalArgumentException.class, () -> resolver.resolve(workerOnLocal, null));
    }

    @Test
    void resolveForSharedSession_restrictsToLocalEngine() {
        ExecutionRequest localReq = new ExecutionRequest();
        assertEquals(ExecutionTarget.LOCAL_ENGINE, resolver.resolveForSharedSession(localReq).executionTarget());

        ExecutionRequest paReq = new ExecutionRequest();
        paReq.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        assertThrows(IllegalArgumentException.class, () -> resolver.resolveForSharedSession(paReq));

        ExecutionRequest gridReq = new ExecutionRequest();
        gridReq.setExecutionTarget(ExecutionTarget.DISTRIBUTED_GRID);
        assertThrows(IllegalArgumentException.class, () -> resolver.resolveForSharedSession(gridReq));
    }

    @Test
    void resolveForSuite_preservesGridEnabledAndRejectsPersonalAgentInPhase1() {
        StartSuiteExecutionRequest defaultReq = new StartSuiteExecutionRequest();
        assertEquals(ExecutionTarget.DISTRIBUTED_GRID,
                resolver.resolveForSuite(defaultReq, true, null).executionTarget());
        assertEquals(ExecutionTarget.LOCAL_ENGINE,
                resolver.resolveForSuite(defaultReq, false, null).executionTarget());

        StartSuiteExecutionRequest paReq = new StartSuiteExecutionRequest();
        paReq.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> resolver.resolveForSuite(paReq, true, null));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    void executionEntity_historicalNullUsesHeuristic_explicitTargetIsAuthoritative() throws Exception {
        ProjectEntity project = new ProjectEntity();
        project.setId("proj-1");

        ExecutionEntity historical = new ExecutionEntity();
        historical.setId("exec-hist");
        historical.setProject(project);
        historical.setTestCaseId("tc-1");
        historical.setTestCaseName("Historical");
        historical.setStatus(ExecutionStatus.PASSED);
        historical.setClaimedByWorker("grid-worker-01");
        assertNull(historical.getExecutionTarget());
        ExecutionResult histModel = historical.toModel();
        assertNull(histModel.getExecutionTarget());
        assertTrue(histModel.isDistributed());

        ExecutionResult explicit = new ExecutionResult("exec-new", "proj-1", "tc-1", "New");
        explicit.setExecutionTarget(ExecutionTarget.LOCAL_ENGINE);
        explicit.setClaimedByWorker("grid-worker-01");
        ExecutionEntity explicitEntity = ExecutionEntity.fromModel(explicit, project);
        ExecutionResult roundTrip = explicitEntity.toModel();
        assertEquals(ExecutionTarget.LOCAL_ENGINE, roundTrip.getExecutionTarget());
        assertFalse(roundTrip.isDistributed());

        ExecutionEntity missingTarget = new ExecutionEntity();
        Method prePersist = ExecutionEntity.class.getDeclaredMethod("ensureExecutionTargetForNewRow");
        prePersist.setAccessible(true);
        var invocationEx = assertThrows(java.lang.reflect.InvocationTargetException.class,
                () -> prePersist.invoke(missingTarget));
        assertInstanceOf(IllegalStateException.class, invocationEx.getCause());
    }

    @Test
    void suiteFinalization_notRunGuard_preventsPassedAndPreservesPrecedence() throws Exception {
        Method finalizeMethod = SuiteExecutionService.class.getDeclaredMethod(
                "finalizeSuiteStatus",
                SuiteExecutionResult.class, boolean.class, boolean.class, int.class, int.class,
                boolean.class, String.class, SuiteExecutionService.ActiveSuiteContext.class, boolean.class, int.class);
        finalizeMethod.setAccessible(true);

        SuiteExecutionResult notRunResult = new SuiteExecutionResult(
                "sexec-1", "proj-1", "suite-1", "Suite",
                com.openautomate.model.suite.FailurePolicy.STOP_ON_FAILURE, SuiteBrowserMode.ISOLATED, 1);
        finalizeMethod.invoke(null, notRunResult, false, true, 0, 2, true, null, null, false, 3);
        assertEquals(SuiteExecutionStatus.ERROR, notRunResult.getStatus());
        assertTrue(notRunResult.getFailureSummary().contains("NOT_RUN"));

        SuiteExecutionResult passedResult = new SuiteExecutionResult(
                "sexec-2", "proj-1", "suite-1", "Suite",
                com.openautomate.model.suite.FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.ISOLATED, 1);
        finalizeMethod.invoke(null, passedResult, false, true, 0, 0, false, null, null, false, 3);
        assertEquals(SuiteExecutionStatus.PASSED, passedResult.getStatus());

        SuiteExecutionResult failedResult = new SuiteExecutionResult(
                "sexec-3", "proj-1", "suite-1", "Suite",
                com.openautomate.model.suite.FailurePolicy.STOP_ON_FAILURE, SuiteBrowserMode.ISOLATED, 1);
        finalizeMethod.invoke(null, failedResult, false, true, 1, 2, true, "Stopped", null, false, 3);
        assertEquals(SuiteExecutionStatus.FAILED, failedResult.getStatus());
    }
}
