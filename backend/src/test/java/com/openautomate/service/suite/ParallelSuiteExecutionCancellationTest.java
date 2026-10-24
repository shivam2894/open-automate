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
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ParallelSuiteExecutionCancellationTest {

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

    private final String projectId = "proj-canc";
    private final String suiteId = "suite-canc";
    private Path projectPath;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        projectPath = tempDir.resolve("CancellationProject");

        Project project = new Project(projectId, "Cancellation Project", "desc", ProjectType.WEB, projectPath.toString(), java.time.Instant.now(), java.time.Instant.now());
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

    private TestSuite buildSuite(int testCaseCount, int parallelWorkers) {
        TestSuite suite = new TestSuite("Cancel Suite", FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.ISOLATED, parallelWorkers);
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
    void testParallelExecutionCancellationPropagatesToAllActiveChildren() throws Exception {
        buildSuite(4, 2);

        CountDownLatch bothRunningLatch = new CountDownLatch(2);
        CountDownLatch releaseChildrenLatch = new CountDownLatch(1);
        AtomicBoolean cancelledObserved = new AtomicBoolean(false);

        when(executionService.startExecution(eq(projectId), anyString(), any(), eq(true)))
                .thenAnswer(invocation -> {
                    String tcId = invocation.getArgument(1);
                    bothRunningLatch.countDown();
                    // Wait until cancel is triggered
                    releaseChildrenLatch.await(3, TimeUnit.SECONDS);

                    ExecutionResponse resp = new ExecutionResponse();
                    resp.setExecutionId("exec-" + tcId);
                    resp.setStatus(ExecutionStatus.CANCELLED);
                    resp.setCancellationReason("Suite cancellation requested");
                    return resp;
                });

        when(executionService.cancelExecution(eq(projectId), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    cancelledObserved.set(true);
                    releaseChildrenLatch.countDown();
                    return new ExecutionResponse();
                });

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setParallelWorkers(2);
        SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suiteId, req);

        // Wait until both initial workers are in-flight
        boolean bothRunning = bothRunningLatch.await(3, TimeUnit.SECONDS);
        assertThat(bothRunning).isTrue();

        // Cancel the parallel suite
        SuiteExecutionResponse cancelResp = suiteExecutionService.cancelSuiteExecution(
                projectId, suiteId, initialResp.getSuiteExecutionId(), "User aborted parallel run"
        );
        assertThat(cancelResp.getStatus()).isIn(SuiteExecutionStatus.CANCEL_PENDING, SuiteExecutionStatus.CANCELLED);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finalResp = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
            assertThat(finalResp.getStatus()).isEqualTo(SuiteExecutionStatus.CANCELLED);
            assertThat(finalResp.getCleanupStatus()).isEqualTo("CLEAN_EXIT");
            assertThat(finalResp.getCancellationReason()).isEqualTo("User aborted parallel run");
            assertThat(finalResp.getNotRunCount()).isGreaterThanOrEqualTo(2);
        });

        // Verify active workers were cancelled
        verify(executionService, atLeastOnce()).cancelExecution(eq(projectId), anyString(), anyString());

        // Verify gatekeeper permits were fully released
        assertThat(gatekeeper.getActiveProjectWorkers(projectId)).isEqualTo(0);
        assertThat(gatekeeper.getAvailableGlobalPermits()).isEqualTo(16);
    }

    @Test
    void testCancellationIdempotencyOnParallelSuite() {
        buildSuite(2, 2);

        when(executionService.startExecution(eq(projectId), anyString(), any(), eq(true)))
                .thenAnswer(invocation -> {
                    ExecutionResponse resp = new ExecutionResponse();
                    resp.setStatus(ExecutionStatus.PASSED);
                    return resp;
                });

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setParallelWorkers(2);
        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution(projectId, suiteId, req);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse r = suiteExecutionService.getExecution(projectId, initial.getSuiteExecutionId());
            assertThat(r.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
        });

        // Cancel on already terminal suite is a safe no-op
        SuiteExecutionResponse cancelAfterTerminal = suiteExecutionService.cancelSuiteExecution(
                projectId, suiteId, initial.getSuiteExecutionId(), "Late cancel"
        );
        assertThat(cancelAfterTerminal.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
    }
}
