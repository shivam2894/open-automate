package com.openautomate.service.suite;

import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestCase;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.ExecutionTarget;
import com.openautomate.model.suite.*;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.SecurityUser;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.execution.ExecutionTargetResolver;
import com.openautomate.service.localagent.PersonalAgentEligibilityService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonalAgentSuitePinningTest {

    @Mock
    private ProjectRegistryService projectRegistryService;
    @Mock
    private TestSuiteService testSuiteService;
    @Mock
    private TestCaseFilesystemService testCaseFilesystemService;
    @Mock
    private ExecutionService executionService;
    private SuiteExecutionHistoryService historyService;
    @Mock
    private ProjectSecurityService securityService;
    @Mock
    private PersonalAgentEligibilityService eligibilityService;

    @TempDir
    Path tempDir;

    private SuiteExecutionService suiteExecutionService;
    private final UUID ownerId = UUID.randomUUID();
    private final String pinnedWorkerId = "pa-pinned-1";

    @BeforeEach
    void setUp() {
        historyService = new SuiteExecutionHistoryService();
        suiteExecutionService = new SuiteExecutionService(
                projectRegistryService, testSuiteService, testCaseFilesystemService,
                executionService, historyService, securityService);
        ExecutionTargetResolver resolver = new ExecutionTargetResolver(eligibilityService);
        ReflectionTestUtils.setField(suiteExecutionService, "executionTargetResolver", resolver);
        ReflectionTestUtils.setField(suiteExecutionService, "personalAgentEligibilityService", eligibilityService);

        UserEntity userEntity = new UserEntity();
        userEntity.setId(ownerId);
        userEntity.setEmail("tester@example.com");
        userEntity.setFullName("Tester");
        userEntity.setPasswordHash("h");
        SecurityUser principal = new SecurityUser(userEntity);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void pinsOneAgentForcesSequentialAndHaltsOnDisconnectBetweenChildrenUnderContinueOnFailure() {
        setupTwoTestSuite(FailurePolicy.CONTINUE_ON_FAILURE);
        when(eligibilityService.resolveEligibleWorkerId(ownerId, null)).thenReturn(pinnedWorkerId);
        // Eligible before child 1, disconnected/revoked before child 2
        when(eligibilityService.isWorkerEligible(ownerId, pinnedWorkerId)).thenReturn(true, false);

        ExecutionResponse tc1Resp = new ExecutionResponse();
        tc1Resp.setExecutionId("exec-tc-1");
        tc1Resp.setStatus(ExecutionStatus.PASSED);
        when(executionService.startExecution(eq("proj-1"), eq("tc-1"), any(ExecutionRequest.class), eq(true)))
                .thenReturn(tc1Resp);

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        req.setParallelWorkers(3); // Even if parallel > 1 requested, V1 Personal Agent runs sequentially

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution("proj-1", "suite-1", req);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution("proj-1", initial.getSuiteExecutionId());
            assertTrue(finished.getStatus().isTerminal());
            assertEquals(1, finished.getPassedCount());
            assertEquals(1, finished.getNotRunCount());
            assertEquals(TestCaseExecutionSummaryStatus.NOT_RUN, finished.getTestCaseResults().get(1).getStatus());
            assertEquals(SuiteExecutionStatus.ERROR, finished.getStatus());
        });

        ArgumentCaptor<ExecutionRequest> childReqCaptor = ArgumentCaptor.forClass(ExecutionRequest.class);
        verify(executionService, times(1)).startExecution(eq("proj-1"), eq("tc-1"), childReqCaptor.capture(), eq(true));
        verify(executionService, never()).startExecution(eq("proj-1"), eq("tc-2"), any(), anyBoolean());

        assertEquals(ExecutionTarget.PERSONAL_AGENT, childReqCaptor.getValue().getExecutionTarget());
        assertEquals(pinnedWorkerId, childReqCaptor.getValue().getTargetWorkerId());
        assertEquals(ownerId, childReqCaptor.getValue().getTargetOwnerUserId());
    }

    @Test
    void haltsImmediatelyWhenAgentRevokedBeforeFirstChildAndFinalizesAllNotRunAsError() {
        setupTwoTestSuite(FailurePolicy.STOP_ON_FAILURE);
        when(eligibilityService.resolveEligibleWorkerId(ownerId, null)).thenReturn(pinnedWorkerId);
        // Revoked right after suite started, before child 1
        when(eligibilityService.isWorkerEligible(ownerId, pinnedWorkerId)).thenReturn(false);

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);

        SuiteExecutionResponse initial = suiteExecutionService.startSuiteExecution("proj-1", "suite-1", req);

        await().atMost(5, TimeUnit.SECONDS).untilAsserted(() -> {
            SuiteExecutionResponse finished = suiteExecutionService.getExecution("proj-1", initial.getSuiteExecutionId());
            assertTrue(finished.getStatus().isTerminal());
            assertEquals(0, finished.getPassedCount());
            assertEquals(2, finished.getNotRunCount());
            assertEquals(TestCaseExecutionSummaryStatus.NOT_RUN, finished.getTestCaseResults().get(0).getStatus());
            assertEquals(TestCaseExecutionSummaryStatus.NOT_RUN, finished.getTestCaseResults().get(1).getStatus());
            assertEquals(SuiteExecutionStatus.ERROR, finished.getStatus());
        });

        verify(executionService, never()).startExecution(anyString(), anyString(), any(), anyBoolean());
    }

    @Test
    void duplicateFinalizationDoesNotMutateTerminalSuiteStatus() {
        SuiteExecutionResult result = new SuiteExecutionResult(
                "se-dup", "proj-1", "suite-1", "Suite", FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED, 1);
        result.setEndTime(Instant.now());

        SuiteExecutionService.finalizeSuiteStatus(result, false, true, 0, 1, true,
                "Pinned agent disconnected", null, false, 2);
        assertEquals(SuiteExecutionStatus.ERROR, result.getStatus());

        // Duplicate finalization call preserves terminal ERROR status
        SuiteExecutionService.finalizeSuiteStatus(result, false, true, 0, 0, false,
                null, null, false, 2);
        assertEquals(SuiteExecutionStatus.ERROR, result.getStatus());
    }

    private void setupTwoTestSuite(FailurePolicy policy) {
        Project project = new Project("proj-1", "Demo", "desc", ProjectType.WEB,
                tempDir.toString(), Instant.now(), Instant.now());
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-2", 2);
        TestSuite suite = new TestSuite(
                "suite-1",
                "PA Suite",
                null,
                null,
                policy,
                List.of(link1, link2),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(testSuiteService.getTestSuiteEntity("proj-1", "suite-1")).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(tempDir), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));
        when(testCaseFilesystemService.readTestCase(tempDir, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "Test 1", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(tempDir, "tc-2"))
                .thenReturn(Optional.of(new TestCase("tc-2", "Test 2", null, null, null, null, null)));
    }
}
