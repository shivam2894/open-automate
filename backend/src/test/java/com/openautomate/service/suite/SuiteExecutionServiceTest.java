package com.openautomate.service.suite;

import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.exception.SuiteExecutionConflictException;
import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestCase;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.ValidationIssue;
import com.openautomate.model.suite.*;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.execution.ExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SuiteExecutionServiceTest {

    @Mock
    private ProjectRegistryService projectRegistryService;
    @Mock
    private TestSuiteService testSuiteService;
    @Mock
    private TestCaseFilesystemService testCaseFilesystemService;
    @Mock
    private ExecutionService executionService;
    @Mock
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    private SuiteExecutionHistoryService historyService;
    private SuiteExecutionService suiteExecutionService;

    private final String projectId = "proj-1";
    private final String suiteId = "suite-1";
    private Path projectPath;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        projectPath = tempDir.resolve("ExecutionProject");
        historyService = new SuiteExecutionHistoryService();
        suiteExecutionService = new SuiteExecutionService(
                projectRegistryService,
                testSuiteService,
                testCaseFilesystemService,
                executionService,
                historyService,
                securityService
        );

        Project project = new Project(projectId, "Exec Project", "desc", ProjectType.WEB, projectPath.toString(), Instant.now(), Instant.now());
        lenient().when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
    }

    @Test
    void shouldExecuteAllTestCasesSuccessfullyWhenAllPass() {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-2", 2);
        TestSuite suite = new TestSuite(
                suiteId,
                "Passing Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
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

        ExecutionResponse resp1 = new ExecutionResponse();
        resp1.setExecutionId("exec-tc-1");
        resp1.setStatus(ExecutionStatus.PASSED);
        resp1.setDurationMs(200);

        ExecutionResponse resp2 = new ExecutionResponse();
        resp2.setExecutionId("exec-tc-2");
        resp2.setStatus(ExecutionStatus.PASSED);
        resp2.setDurationMs(300);

        when(executionService.startExecution(eq(projectId), eq("tc-1"), any(), eq(true))).thenReturn(resp1);
        when(executionService.startExecution(eq(projectId), eq("tc-2"), any(), eq(true))).thenReturn(resp2);

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());
        assertThat(initial).isNotNull();
        assertThat(initial.getTotalTestCases()).isEqualTo(2);

        // Wait for asynchronous sequential execution to complete
        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(finished.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
            assertThat(finished.getPassedCount()).isEqualTo(2);
            assertThat(finished.getFailedCount()).isEqualTo(0);
            assertThat(finished.getNotRunCount()).isEqualTo(0);
            assertThat(finished.getTestCaseResults()).hasSize(2);
            assertThat(finished.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            assertThat(finished.getTestCaseResults().get(0).getExecutionId()).isEqualTo("exec-tc-1");
            assertThat(finished.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            assertThat(finished.getTestCaseResults().get(1).getExecutionId()).isEqualTo("exec-tc-2");
        });

        // Verify sequential invocation: first tc-1, then tc-2
        inOrder(executionService).verify(executionService).startExecution(eq(projectId), eq("tc-1"), any(), eq(true));
        inOrder(executionService).verify(executionService).startExecution(eq(projectId), eq("tc-2"), any(), eq(true));
    }

    @Test
    void shouldContinueOnFailureWhenConfigured() {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-2", 2);
        TestSuite suite = new TestSuite(
                suiteId,
                "Continue Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                List.of(link1, link2),
                null,
                null
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));

        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "Failing TC", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-2"))
                .thenReturn(Optional.of(new TestCase("tc-2", "Passing TC", null, null, null, null, null)));

        ExecutionResponse failResp = new ExecutionResponse();
        failResp.setExecutionId("exec-fail");
        failResp.setStatus(ExecutionStatus.FAILED);
        failResp.setErrorMessage("Element not found");

        ExecutionResponse passResp = new ExecutionResponse();
        passResp.setExecutionId("exec-pass");
        passResp.setStatus(ExecutionStatus.PASSED);

        when(executionService.startExecution(eq(projectId), eq("tc-1"), any(), eq(true))).thenReturn(failResp);
        when(executionService.startExecution(eq(projectId), eq("tc-2"), any(), eq(true))).thenReturn(passResp);

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(finished.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);
            assertThat(finished.getPassedCount()).isEqualTo(1);
            assertThat(finished.getFailedCount()).isEqualTo(1);
            assertThat(finished.getNotRunCount()).isEqualTo(0);
            assertThat(finished.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.FAILED);
            assertThat(finished.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
        });

        // Both tc-1 and tc-2 must have run
        verify(executionService).startExecution(eq(projectId), eq("tc-1"), any(), eq(true));
        verify(executionService).startExecution(eq(projectId), eq("tc-2"), any(), eq(true));
    }

    @Test
    void shouldStopOnFailureAndMarkRemainingAsNotRun() {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-2", 2);
        TestSuite suite = new TestSuite(
                suiteId,
                "Stop Suite",
                null,
                null,
                FailurePolicy.STOP_ON_FAILURE,
                List.of(link1, link2),
                null,
                null
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));

        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "First TC", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-2"))
                .thenReturn(Optional.of(new TestCase("tc-2", "Second TC", null, null, null, null, null)));

        ExecutionResponse failResp = new ExecutionResponse();
        failResp.setExecutionId("exec-fail");
        failResp.setStatus(ExecutionStatus.FAILED);
        failResp.setErrorMessage("Assertion timeout");

        when(executionService.startExecution(eq(projectId), eq("tc-1"), any(), eq(true))).thenReturn(failResp);

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(finished.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);
            assertThat(finished.getPassedCount()).isEqualTo(0);
            assertThat(finished.getFailedCount()).isEqualTo(1);
            assertThat(finished.getNotRunCount()).isEqualTo(1);
            assertThat(finished.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.FAILED);
            assertThat(finished.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.NOT_RUN);
            assertThat(finished.getStopReason()).contains("STOP_ON_FAILURE");
        });

        // tc-2 must NOT have been executed
        verify(executionService, never()).startExecution(eq(projectId), eq("tc-2"), any(), anyBoolean());
    }

    @Test
    void shouldRejectExecutionIfValidationFails() {
        TestSuite suite = new TestSuite(suiteId, "Invalid Suite", null, null, FailurePolicy.CONTINUE_ON_FAILURE, List.of(), null, null);
        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of(new ValidationIssue("testCases", "Empty", com.openautomate.model.ValidationSeverity.ERROR))));

        assertThatThrownBy(() -> suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest()))
                .isInstanceOf(TestSuiteValidationException.class)
                .hasMessageContaining("Cannot execute suite 'Invalid Suite'");
    }

    @Test
    void shouldExecuteAllTestCasesInSharedSessionModeAndCloseSessionWhenDone() {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-2", 2);
        TestSuite suite = new TestSuite(
                suiteId,
                "Shared Session Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.SHARED_SESSION,
                List.of(link1, link2),
                null,
                null
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));

        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "Login TC", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-2"))
                .thenReturn(Optional.of(new TestCase("tc-2", "Cart TC", null, null, null, null, null)));

        com.openautomate.service.execution.SharedBrowserSession mockSession = mock(com.openautomate.service.execution.SharedBrowserSession.class);
        when(executionService.createSharedBrowserSession(any())).thenReturn(mockSession);

        ExecutionResponse resp1 = new ExecutionResponse();
        resp1.setExecutionId("exec-tc-1");
        resp1.setStatus(ExecutionStatus.PASSED);

        ExecutionResponse resp2 = new ExecutionResponse();
        resp2.setExecutionId("exec-tc-2");
        resp2.setStatus(ExecutionStatus.PASSED);

        when(executionService.executeWithSession(eq(projectId), eq("tc-1"), any(), eq(mockSession))).thenReturn(resp1);
        when(executionService.executeWithSession(eq(projectId), eq("tc-2"), any(), eq(mockSession))).thenReturn(resp2);

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());
        assertThat(initial.getBrowserMode()).isEqualTo(SuiteBrowserMode.SHARED_SESSION);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(finished.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
            assertThat(finished.getPassedCount()).isEqualTo(2);
            assertThat(finished.getFailedCount()).isEqualTo(0);
            assertThat(finished.getBrowserMode()).isEqualTo(SuiteBrowserMode.SHARED_SESSION);
        });

        // Verify dispatch via executeWithSession rather than startExecution
        verify(executionService).executeWithSession(eq(projectId), eq("tc-1"), any(), eq(mockSession));
        verify(executionService).executeWithSession(eq(projectId), eq("tc-2"), any(), eq(mockSession));
        verify(executionService, never()).startExecution(any(), any(), any(), anyBoolean());

        // Verify sharedSession.close() was called upon completion
        verify(mockSession).close();
    }

    @Test
    void shouldStopOnFailureInSharedSessionModeAndCloseSession() {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-2", 2);
        TestSuite suite = new TestSuite(
                suiteId,
                "Shared Stop Suite",
                null,
                null,
                FailurePolicy.STOP_ON_FAILURE,
                SuiteBrowserMode.SHARED_SESSION,
                List.of(link1, link2),
                null,
                null
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));

        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "Login TC", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-2"))
                .thenReturn(Optional.of(new TestCase("tc-2", "Cart TC", null, null, null, null, null)));

        com.openautomate.service.execution.SharedBrowserSession mockSession = mock(com.openautomate.service.execution.SharedBrowserSession.class);
        when(executionService.createSharedBrowserSession(any())).thenReturn(mockSession);

        ExecutionResponse failResp = new ExecutionResponse();
        failResp.setExecutionId("exec-fail");
        failResp.setStatus(ExecutionStatus.FAILED);
        failResp.setErrorMessage("Login failed");

        when(executionService.executeWithSession(eq(projectId), eq("tc-1"), any(), eq(mockSession))).thenReturn(failResp);

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(finished.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);
            assertThat(finished.getPassedCount()).isEqualTo(0);
            assertThat(finished.getFailedCount()).isEqualTo(1);
            assertThat(finished.getNotRunCount()).isEqualTo(1);
            assertThat(finished.getStopReason()).contains("STOP_ON_FAILURE");
        });

        // tc-2 never called
        verify(executionService, never()).executeWithSession(eq(projectId), eq("tc-2"), any(), any());

        // Session was closed
        verify(mockSession).close();
    }

    @Test
    void shouldCloseSharedSessionEvenWhenExceptionOccursDuringExecution() {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuite suite = new TestSuite(
                suiteId,
                "Exception Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.SHARED_SESSION,
                List.of(link1),
                null,
                null
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));

        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "Crash TC", null, null, null, null, null)));

        com.openautomate.service.execution.SharedBrowserSession mockSession = mock(com.openautomate.service.execution.SharedBrowserSession.class);
        when(executionService.createSharedBrowserSession(any())).thenReturn(mockSession);

        when(executionService.executeWithSession(eq(projectId), eq("tc-1"), any(), eq(mockSession)))
                .thenThrow(new RuntimeException("Simulated Playwright process crash"));

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(finished.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);
        });

        // mockSession.close() MUST be called in finally block
        verify(mockSession).close();
    }

    @Test
    void testSuiteExecutionPropagatesSettingsToTestCases() {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuite suite = new TestSuite(
                suiteId,
                "Settings Prop Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                List.of(link1),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "TC 1", null, null, null, null, null)));

        ExecutionResponse tcResp = new ExecutionResponse();
        tcResp.setStatus(ExecutionStatus.PASSED);
        tcResp.setExecutionId("exec-tc1");
        tcResp.setDurationMs(100L);

        when(executionService.startExecution(eq(projectId), eq("tc-1"), any(), eq(true)))
                .thenReturn(tcResp);

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setScreenshotOnFailure(false);
        req.setScreenshotBeforeStep(true);
        req.setScreenshotAfterStep(true);
        req.setFullPageScreenshot(true);
        req.setTraceMode(com.openautomate.model.execution.TraceRecordingMode.ALL);

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suiteId, req);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(finished.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
            assertThat(finished.getScreenshotOnFailure()).isFalse();
            assertThat(finished.getScreenshotBeforeStep()).isTrue();
            assertThat(finished.getScreenshotAfterStep()).isTrue();
            assertThat(finished.getFullPageScreenshot()).isTrue();
            assertThat(finished.getTraceMode()).isEqualTo(com.openautomate.model.execution.TraceRecordingMode.ALL);
        });

        org.mockito.ArgumentCaptor<com.openautomate.dto.execution.ExecutionRequest> captor =
                org.mockito.ArgumentCaptor.forClass(com.openautomate.dto.execution.ExecutionRequest.class);
        verify(executionService).startExecution(eq(projectId), eq("tc-1"), captor.capture(), eq(true));

        com.openautomate.dto.execution.ExecutionRequest captured = captor.getValue();
        assertThat(captured.getScreenshotOnFailure()).isFalse();
        assertThat(captured.getScreenshotBeforeStep()).isTrue();
        assertThat(captured.getScreenshotAfterStep()).isTrue();
        assertThat(captured.getFullPageScreenshot()).isTrue();
        assertThat(captured.getTraceMode()).isEqualTo(com.openautomate.model.execution.TraceRecordingMode.ALL);
    }
}
