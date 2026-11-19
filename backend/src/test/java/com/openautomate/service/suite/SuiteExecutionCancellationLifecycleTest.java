package com.openautomate.service.suite;

import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.exception.SuiteExecutionNotFoundException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestCase;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.*;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.execution.ExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SuiteExecutionCancellationLifecycleTest {

    @Mock
    private ProjectRegistryService projectRegistryService;

    @Mock
    private TestSuiteService testSuiteService;

    @Mock
    private TestCaseFilesystemService testCaseFilesystemService;

    @Mock
    private ExecutionService executionService;

    @Mock
    private ProjectSecurityService securityService;

    @Mock
    private SecurityAuditService auditService;

    private SuiteExecutionHistoryService historyService;
    private SuiteExecutionService suiteExecutionService;

    private final String projectId = "proj-suite-1";
    private final String suiteId = "suite-101";
    private final String suiteExecutionId = "sexec-201";
    private Path projectPath;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        projectPath = tempDir.resolve("ExecSuiteProject");
        historyService = new SuiteExecutionHistoryService();
        suiteExecutionService = new SuiteExecutionService(
                projectRegistryService,
                testSuiteService,
                testCaseFilesystemService,
                executionService,
                historyService,
                securityService,
                auditService
        );

        Project project = new Project(projectId, "Exec Suite Project", "desc", ProjectType.WEB,
                projectPath.toString(), Instant.now(), Instant.now());
        lenient().when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        if (suiteExecutionService != null) {
            suiteExecutionService.shutdown();
        }
    }

    @Test
    @DisplayName("Active suite cancellation transitions to CANCEL_PENDING")
    void activeSuiteCancellationTransitionsToCancelPending() {
        SuiteExecutionResult runningSuite = new SuiteExecutionResult(
                suiteExecutionId,
                projectId,
                suiteId,
                "Regression Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED
        );
        runningSuite.setStatus(SuiteExecutionStatus.RUNNING);
        runningSuite.setTotalTestCases(3);
        runningSuite.setCurrentTestCaseName("tc-1");

        historyService.recordExecutionState(runningSuite);

        SuiteExecutionResponse response = suiteExecutionService.cancelSuiteExecution(
                projectId, suiteId, suiteExecutionId, "Suite cancel requested by test"
        );

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(SuiteExecutionStatus.CANCEL_PENDING);
        assertThat(response.getCancellationReason()).isEqualTo("Suite cancel requested by test");

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
        verify(auditService).recordProjectAuditEventTransactional(
                eq("EXECUTION_CANCEL_REQUESTED"),
                any(),
                any(),
                eq(projectId),
                any()
        );
    }

    @Test
    @DisplayName("Cancelling an already completed PASSED suite preserves PASSED outcome")
    void cancellingAlreadyPassedSuitePreservesOutcome() {
        SuiteExecutionResult passedSuite = new SuiteExecutionResult(
                suiteExecutionId,
                projectId,
                suiteId,
                "Passed Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED
        );
        passedSuite.setStatus(SuiteExecutionStatus.PASSED);
        passedSuite.setTotalTestCases(2);
        passedSuite.setPassedCount(2);

        historyService.recordExecutionState(passedSuite);

        SuiteExecutionResponse response = suiteExecutionService.cancelSuiteExecution(
                projectId, suiteId, suiteExecutionId, "Late cancel attempt"
        );

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("Cancelling non-existent suite execution throws SuiteExecutionNotFoundException")
    void nonExistentSuiteExecutionThrowsNotFound() {
        assertThatThrownBy(() -> suiteExecutionService.cancelSuiteExecution(projectId, suiteId, "unknown-sexec", "Cancel"))
                .isInstanceOf(SuiteExecutionNotFoundException.class);
    }

    @Test
    @DisplayName("Suite cancellation propagates to active in-flight child execution")
    void suiteCancellationPropagatesToInFlightChild() {
        SuiteExecutionResult runningSuite = new SuiteExecutionResult(
                suiteExecutionId,
                projectId,
                suiteId,
                "Propagating Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED
        );
        runningSuite.setStatus(SuiteExecutionStatus.RUNNING);
        runningSuite.setTotalTestCases(2);
        historyService.recordExecutionState(runningSuite);

        SuiteExecutionService.ActiveSuiteContext suiteCtx = new SuiteExecutionService.ActiveSuiteContext(
                suiteExecutionId, projectId, suiteId
        );
        suiteCtx.setCurrentChildExecutionId("child-exec-99");
        suiteExecutionService.getActiveSuiteContexts().put(suiteExecutionId, suiteCtx);

        // When
        SuiteExecutionResponse response = suiteExecutionService.cancelSuiteExecution(
                projectId, suiteId, suiteExecutionId, "Propagated cancel"
        );

        assertThat(response).isNotNull();
        assertThat(response.getStatus()).isEqualTo(SuiteExecutionStatus.CANCEL_PENDING);
        // Verify child cancellation was triggered on ExecutionService
        verify(executionService).cancelExecution(eq(projectId), eq("child-exec-99"), eq("Propagated cancel"));
    }

    @Test
    @DisplayName("Sequential suite run handles cancellation: completed child preserved, unstarted set to NOT_RUN")
    void sequentialSuiteCancellationPreservesCompletedAndSetsUnstartedToNotRun() throws Exception {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-2", 2);
        TestSuiteTestCaseLink link3 = new TestSuiteTestCaseLink("l3", "tc-3", 3);
        TestSuite suite = new TestSuite(
                suiteId,
                "Three Case Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                List.of(link1, link2, link3),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));

        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "Test 1", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-2"))
                .thenReturn(Optional.of(new TestCase("tc-2", "Test 2", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-3"))
                .thenReturn(Optional.of(new TestCase("tc-3", "Test 3", null, null, null, null, null)));

        CountDownLatch tc1StartedLatch = new CountDownLatch(1);
        CountDownLatch tc1ProceedLatch = new CountDownLatch(1);

        ExecutionResponse resp1 = new ExecutionResponse();
        resp1.setExecutionId("exec-tc-1");
        resp1.setStatus(ExecutionStatus.PASSED);
        resp1.setDurationMs(100);

        when(executionService.startExecution(eq(projectId), eq("tc-1"), any(), eq(true))).thenAnswer(invocation -> {
            tc1StartedLatch.countDown();
            tc1ProceedLatch.await(3, TimeUnit.SECONDS);
            return resp1;
        });

        // Start suite
        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(
                projectId, suiteId, new StartSuiteExecutionRequest()
        );
        String sExecId = initial.getSuiteExecutionId();

        // Wait until TC 1 starts
        assertThat(tc1StartedLatch.await(3, TimeUnit.SECONDS)).isTrue();

        // Cancel the suite while TC 1 is running
        suiteExecutionService.cancelSuiteExecution(projectId, suiteId, sExecId, "Abort suite");

        // Allow TC 1 to finish (it passed before cancellation took effect on next steps)
        tc1ProceedLatch.countDown();

        // Await suite completion
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finalRes = suiteExecutionService.getExecution(projectId, sExecId);
            assertThat(finalRes.getStatus()).isEqualTo(SuiteExecutionStatus.CANCELLED);
            assertThat(finalRes.getPassedCount()).isEqualTo(1);
            assertThat(finalRes.getNotRunCount()).isEqualTo(2);

            List<TestCaseExecutionSummary> summaries = finalRes.getTestCaseResults();
            assertThat(summaries).hasSize(3);
            // TC 1 retained authentic PASSED outcome
            assertThat(summaries.get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            // TC 2 and TC 3 became NOT_RUN
            assertThat(summaries.get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.NOT_RUN);
            assertThat(summaries.get(2).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.NOT_RUN);
        });

        // Ensure tc-2 and tc-3 were never started on ExecutionService
        verify(executionService, never()).startExecution(eq(projectId), eq("tc-2"), any(), anyBoolean());
        verify(executionService, never()).startExecution(eq(projectId), eq("tc-3"), any(), anyBoolean());
    }

    @Test
    @DisplayName("Finalization precedence: ERROR takes precedence over CANCELLED (ERROR > CANCELLED > FAILED > PASSED)")
    void finalizationPrecedenceErrorOverCancelled() throws Exception {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-2", 2);
        TestSuite suite = new TestSuite(
                suiteId,
                "Error Precedence Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                List.of(link1, link2),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));

        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "Test 1", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-2"))
                .thenReturn(Optional.of(new TestCase("tc-2", "Test 2", null, null, null, null, null)));

        CountDownLatch tc1StartedLatch = new CountDownLatch(1);
        CountDownLatch tc1ProceedLatch = new CountDownLatch(1);

        ExecutionResponse resp1 = new ExecutionResponse();
        resp1.setExecutionId("exec-tc-1");
        resp1.setStatus(ExecutionStatus.ERROR);
        resp1.setCleanupStatus("UNCONFIRMED_TIMEOUT");
        resp1.setDurationMs(100);

        when(executionService.startExecution(eq(projectId), eq("tc-1"), any(), eq(true))).thenAnswer(invocation -> {
            tc1StartedLatch.countDown();
            tc1ProceedLatch.await(3, TimeUnit.SECONDS);
            return resp1;
        });

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(
                projectId, suiteId, new StartSuiteExecutionRequest()
        );
        String sExecId = initial.getSuiteExecutionId();

        // Wait until TC 1 starts
        assertThat(tc1StartedLatch.await(3, TimeUnit.SECONDS)).isTrue();

        // Request cancellation while TC 1 is executing
        suiteExecutionService.cancelSuiteExecution(projectId, suiteId, sExecId, "Cancel");

        // Allow TC 1 to complete with ERROR
        tc1ProceedLatch.countDown();

        // Await completion
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finalRes = suiteExecutionService.getExecution(projectId, sExecId);
            // Must finalize to ERROR because child had ERROR (priority 1)
            assertThat(finalRes.getStatus()).isEqualTo(SuiteExecutionStatus.ERROR);
        });
    }

    @Test
    @DisplayName("Suite cleanup timeout watchdog detects hung worker and forces ERROR with UNCONFIRMED_TIMEOUT")
    void suiteCleanupTimeoutWatchdogEnforcesErrorAndUnconfirmedTimeout() {
        SuiteExecutionResult runningSuite = new SuiteExecutionResult(
                suiteExecutionId,
                projectId,
                suiteId,
                "Watchdog Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED
        );
        runningSuite.setStatus(SuiteExecutionStatus.RUNNING);
        historyService.recordExecutionState(runningSuite);

        SuiteExecutionService.ActiveSuiteContext suiteCtx = new SuiteExecutionService.ActiveSuiteContext(
                suiteExecutionId, projectId, suiteId
        );
        suiteExecutionService.getActiveSuiteContexts().put(suiteExecutionId, suiteCtx);

        // Configure short timeout: 100ms
        suiteExecutionService.setCleanupTimeoutMs(100);

        // Cancel suite execution
        SuiteExecutionResponse response = suiteExecutionService.cancelSuiteExecution(
                projectId, suiteId, suiteExecutionId, "Timeout suite test"
        );
        assertThat(response.getStatus()).isEqualTo(SuiteExecutionStatus.CANCEL_PENDING);

        // Await watchdog trigger
        await().atMost(2, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResult result = historyService.getExecution(projectPath, projectId, suiteExecutionId);
            assertThat(result.getStatus()).isEqualTo(SuiteExecutionStatus.ERROR);
            assertThat(result.getCleanupStatus()).isEqualTo("UNCONFIRMED_TIMEOUT");
            assertThat(result.getFailureSummary()).contains("Suite cancellation cleanup timed out");
        });
    }
}
