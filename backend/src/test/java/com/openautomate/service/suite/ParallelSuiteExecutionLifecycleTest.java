package com.openautomate.service.suite;

import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestCase;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.*;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.TestCaseValidationService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ParallelSuiteExecutionLifecycleTest {

    @Mock
    private ProjectRegistryService projectRegistryService;
    @Mock
    private TestSuiteFilesystemService testSuiteFilesystemService;
    @Mock
    private TestCaseFilesystemService testCaseFilesystemService;
    @Mock
    private ExecutionService executionService;
    @Mock
    private com.openautomate.service.auth.ProjectSecurityService securityService;
    @Mock
    private com.openautomate.service.ObjectRepositoryFilesystemService objectFilesystemService;
    @Mock
    private TestCaseValidationService testCaseValidationService;

    private TestSuiteService testSuiteService;
    private SuiteExecutionHistoryService historyService;
    private SuiteExecutionService suiteExecutionService;
    private OpenAutomateConcurrencyGatekeeper gatekeeper;

    private final String projectId = "proj-par";
    private final String suiteId = "suite-par";
    private Path projectPath;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        projectPath = tempDir.resolve("ParallelProject");

        Project project = new Project(projectId, "Parallel Project", "desc", ProjectType.WEB, projectPath.toString(), java.time.Instant.now(), java.time.Instant.now());
        lenient().when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        lenient().when(testCaseValidationService.validate(any(), any())).thenReturn(new com.openautomate.model.TestCaseValidationResult(List.of()));

        testSuiteService = new TestSuiteService(
                projectRegistryService,
                testSuiteFilesystemService,
                testCaseFilesystemService,
                objectFilesystemService,
                testCaseValidationService,
                securityService
        );

        historyService = new SuiteExecutionHistoryService();
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(16, 8);
        suiteExecutionService = new SuiteExecutionService(
                projectRegistryService,
                testSuiteService,
                testCaseFilesystemService,
                executionService,
                historyService,
                null,
                null,
                securityService,
                null,
                null,
                gatekeeper
        );
    }

    @AfterEach
    void tearDown() {
        if (gatekeeper != null) {
            gatekeeper.shutdown();
        }
    }

    private TestSuite buildSuite(int testCaseCount, FailurePolicy failurePolicy, int parallelWorkers) {
        TestSuite suite = new TestSuite("Parallel Suite", failurePolicy, SuiteBrowserMode.ISOLATED, parallelWorkers);
        suite.setId(suiteId);
        List<TestSuiteTestCaseLink> links = new ArrayList<>();
        for (int i = 1; i <= testCaseCount; i++) {
            String tcId = "tc-" + i;
            links.add(new TestSuiteTestCaseLink(i, tcId));

            TestCase tc = new TestCase();
            tc.setId(tcId);
            tc.setName("Test Case " + i);
            lenient().when(testCaseFilesystemService.readTestCase(any(), eq(tcId))).thenReturn(Optional.of(tc));
        }
        suite.setTestCases(links);
        lenient().when(testSuiteFilesystemService.readTestSuite(any(), eq(suiteId))).thenReturn(Optional.of(suite));
        return suite;
    }

    @Test
    void testParallelExecutionSuccessAllPassed() {
        buildSuite(4, FailurePolicy.CONTINUE_ON_FAILURE, 2);

        when(executionService.startExecution(eq(projectId), anyString(), any(), eq(true)))
                .thenAnswer(invocation -> {
                    String tcId = invocation.getArgument(1);
                    ExecutionResponse resp = new ExecutionResponse();
                    resp.setExecutionId("exec-" + tcId);
                    resp.setStatus(ExecutionStatus.PASSED);
                    resp.setDurationMs(50L);
                    return resp;
                });

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setParallelWorkers(2);
        SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suiteId, req);

        assertThat(initialResp.getStatus()).isEqualTo(SuiteExecutionStatus.RUNNING);
        assertThat(initialResp.getParallelWorkers()).isEqualTo(2);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finalResp = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
            assertThat(finalResp.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
            assertThat(finalResp.getPassedCount()).isEqualTo(4);
            assertThat(finalResp.getFailedCount()).isEqualTo(0);
            assertThat(finalResp.getNotRunCount()).isEqualTo(0);
        });

        // Verify all 4 were dispatched
        verify(executionService, times(4)).startExecution(eq(projectId), anyString(), any(), eq(true));
    }

    @Test
    void testParallelExecutionDeterministicResultOrder() {
        buildSuite(3, FailurePolicy.CONTINUE_ON_FAILURE, 2);

        // Intentionally simulate out-of-order completion: tc-3 completes faster than tc-1
        when(executionService.startExecution(eq(projectId), anyString(), any(), eq(true)))
                .thenAnswer(invocation -> {
                    String tcId = invocation.getArgument(1);
                    if ("tc-1".equals(tcId)) {
                        Thread.sleep(80);
                    } else {
                        Thread.sleep(10);
                    }
                    ExecutionResponse resp = new ExecutionResponse();
                    resp.setExecutionId("exec-" + tcId);
                    resp.setStatus(ExecutionStatus.PASSED);
                    resp.setDurationMs(30L);
                    return resp;
                });

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setParallelWorkers(2);
        SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suiteId, req);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finalResp = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
            assertThat(finalResp.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);

            // Test case summaries must retain their original order (1, 2, 3)
            assertThat(finalResp.getTestCaseResults().get(0).getOrder()).isEqualTo(1);
            assertThat(finalResp.getTestCaseResults().get(0).getTestCaseId()).isEqualTo("tc-1");

            assertThat(finalResp.getTestCaseResults().get(1).getOrder()).isEqualTo(2);
            assertThat(finalResp.getTestCaseResults().get(1).getTestCaseId()).isEqualTo("tc-2");

            assertThat(finalResp.getTestCaseResults().get(2).getOrder()).isEqualTo(3);
            assertThat(finalResp.getTestCaseResults().get(2).getTestCaseId()).isEqualTo("tc-3");
        });
    }

    @Test
    void testParallelExecutionContinueOnFailure() {
        buildSuite(4, FailurePolicy.CONTINUE_ON_FAILURE, 2);

        when(executionService.startExecution(eq(projectId), anyString(), any(), eq(true)))
                .thenAnswer(invocation -> {
                    String tcId = invocation.getArgument(1);
                    ExecutionResponse resp = new ExecutionResponse();
                    resp.setExecutionId("exec-" + tcId);
                    if ("tc-2".equals(tcId)) {
                        resp.setStatus(ExecutionStatus.FAILED);
                        resp.setErrorMessage("Assertion failed on step 3");
                    } else {
                        resp.setStatus(ExecutionStatus.PASSED);
                    }
                    resp.setDurationMs(40L);
                    return resp;
                });

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setParallelWorkers(2);
        SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suiteId, req);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finalResp = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
            assertThat(finalResp.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);
            assertThat(finalResp.getPassedCount()).isEqualTo(3);
            assertThat(finalResp.getFailedCount()).isEqualTo(1);
            assertThat(finalResp.getNotRunCount()).isEqualTo(0);
        });
    }

    @Test
    void testParallelExecutionStopOnFailurePolicy() {
        buildSuite(4, FailurePolicy.STOP_ON_FAILURE, 2);

        when(executionService.startExecution(eq(projectId), anyString(), any(), eq(true)))
                .thenAnswer(invocation -> {
                    String tcId = invocation.getArgument(1);
                    ExecutionResponse resp = new ExecutionResponse();
                    resp.setExecutionId("exec-" + tcId);
                    if ("tc-1".equals(tcId)) {
                        resp.setStatus(ExecutionStatus.FAILED);
                        resp.setErrorMessage("Fatal locator timeout");
                    } else {
                        resp.setStatus(ExecutionStatus.PASSED);
                    }
                    resp.setDurationMs(50L);
                    return resp;
                });

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setParallelWorkers(2);
        SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suiteId, req);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finalResp = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
            assertThat(finalResp.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);
            assertThat(finalResp.getStopReason()).isNotNull();
            assertThat(finalResp.getStopReason()).contains("STOP_ON_FAILURE policy");
            assertThat(finalResp.getNotRunCount()).isGreaterThanOrEqualTo(1);
        });
    }

    @Test
    void testPrecedenceHierarchyErrorOverFailed() {
        buildSuite(3, FailurePolicy.CONTINUE_ON_FAILURE, 2);

        when(executionService.startExecution(eq(projectId), anyString(), any(), eq(true)))
                .thenAnswer(invocation -> {
                    String tcId = invocation.getArgument(1);
                    ExecutionResponse resp = new ExecutionResponse();
                    resp.setExecutionId("exec-" + tcId);
                    if ("tc-1".equals(tcId)) {
                        resp.setStatus(ExecutionStatus.FAILED);
                        resp.setErrorMessage("Failed assertion");
                    } else if ("tc-2".equals(tcId)) {
                        resp.setStatus(ExecutionStatus.ERROR);
                        resp.setErrorMessage("Internal Playwright driver crash");
                    } else {
                        resp.setStatus(ExecutionStatus.PASSED);
                    }
                    return resp;
                });

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setParallelWorkers(2);
        SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suiteId, req);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finalResp = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
            // Precedence ERROR > FAILED > PASSED
            assertThat(finalResp.getStatus()).isEqualTo(SuiteExecutionStatus.ERROR);
        });
    }
}
