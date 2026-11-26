package com.openautomate.controller;

import com.microsoft.playwright.*;
import com.openautomate.dto.*;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.grid.AssignmentAckRequestDto;
import com.openautomate.dto.grid.AssignmentCompleteRequestDto;
import com.openautomate.dto.grid.AssignmentProgressRequestDto;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.dto.grid.WorkerAssignmentPollRequestDto;
import com.openautomate.dto.grid.WorkerAssignmentPollResponseDto;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.flow.*;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.*;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.flow.*;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true",
        "openautomate.grid.enabled=true",
        "openautomate.redis.enabled=false"
})
class Phase5RecoveryAndGridParityIntegrationTest {

    private static HttpServer localServer;
    private static int localPort;

    @Autowired private ProjectService projectService;
    @Autowired private ObjectRepositoryService objectRepositoryService;
    @Autowired private TestCaseService testCaseService;
    @Autowired private ExecutionService executionService;
    @Autowired private ExecutionDispatchService dispatchService;
    @Autowired private StepExecutionResultJpaRepository stepResultRepository;
    @Autowired private ExecutionWorkerJpaRepository workerRepository;
    @Autowired private UserJpaRepository userRepository;

    @TempDir Path tempDir;

    private String projectId;
    private String pageUrl;

    @BeforeAll
    static void startServer() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localPort = localServer.getAddress().getPort();
        localServer.createContext("/p5-recovery", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                      <body>
                        <div id="delayed" style="display:none">Loaded</div>
                        <button id="ok-btn">Continue</button>
                        <script>
                          setTimeout(() => {
                            document.getElementById('delayed').style.display = 'block';
                          }, 250);
                        </script>
                      </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        localServer.start();
    }

    @AfterAll
    static void stopServer() {
        if (localServer != null) {
            localServer.stop(0);
        }
    }

    @BeforeEach
    void setUp() {
        UserEntity user = userRepository.findAll().stream().findFirst().orElseGet(() ->
                userRepository.saveAndFlush(new UserEntity("phase5-grid@test.local", "hash", "Phase5 Tester")));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user.getEmail(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_USER"))
                )
        );
        ProjectSummaryResponse proj = projectService.createProject(
                new CreateProjectRequest("Phase5Grid_" + System.currentTimeMillis(), "Phase5 Parity", ProjectType.WEB, null));
        projectId = proj.getId();
        pageUrl = "http://127.0.0.1:" + localPort + "/p5-recovery";
    }

    @Test
    void waitUntilAndTryCatchFinallyProduceLocalAndGridWorkerParityWithoutTelemetryCollisions() {
        var objDelayed = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_delayed", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#delayed", 1))));
        var objMissing = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_missing", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#never-exists", 1))));
        var objOkBtn = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_ok_btn", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#ok-btn", 1))));

        ActionNode openPage = new ActionNode("act-open", "Open Page", ActionType.OPEN_URL, null, Map.of("url", pageUrl));

        ConditionClause waitClause = new ConditionClause();
        waitClause.setConditionType(ConditionType.ELEMENT_VISIBLE);
        waitClause.setObjectId(objDelayed.getId());
        ConditionGroup waitGroup = new ConditionGroup();
        waitGroup.setClauses(List.of(waitClause));

        WaitNode waitNode = new WaitNode();
        waitNode.setId("wait-delayed");
        waitNode.setName("Wait For Delayed Banner");
        waitNode.setCondition(waitGroup);
        waitNode.setTimeoutMs(3000);
        waitNode.setPollIntervalMs(50);

        TryCatchNode tcNode = new TryCatchNode();
        tcNode.setId("tc-recover");
        tcNode.setName("Recover Missing Click");
        tcNode.setTryNodes(List.of(new ActionNode("act-try-fail", "Click Missing", ActionType.CLICK, objMissing.getId(), Map.of())));
        VariableNode captureErr = new VariableNode();
        captureErr.setId("var-err");
        captureErr.setVariableName("caughtErr");
        captureErr.setOperation(VariableOperation.SET_VARIABLE);
        captureErr.setValue("${_error}");
        tcNode.setCatchNodes(List.of(
                captureErr,
                new ActionNode("act-catch-ok", "Click Fallback", ActionType.CLICK, objOkBtn.getId(), Map.of())
        ));
        tcNode.setFinallyNodes(List.of(
                new ActionNode("act-fin-ok", "Final Readiness", ActionType.WAIT_FOR_PAGE_READINESS, null, Map.of("state", "domcontentloaded"))
        ));

        TestCaseResponse tcResp = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Phase 5 Parity Flow",
                "WAIT_UNTIL + TRY/CATCH/FINALLY parity",
                null,
                List.of(openPage, waitNode, tcNode)
        ));

        // 1. Local execution
        ExecutionRequest localReq = new ExecutionRequest();
        localReq.setHeadless(true);
        localReq.setDistributed(false);
        localReq.setTimeoutMs(15000);
        ExecutionResponse localResp = executionService.startExecution(projectId, tcResp.getId(), localReq, true);
        assertThat(localResp.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        List<StepExecutionResultEntity> localRows = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(localResp.getExecutionId());

        // 2. Grid Worker execution
        String workerId = "p5-worker-" + UUID.randomUUID().toString().substring(0, 6);
        String incId = UUID.randomUUID().toString();
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incId);
        worker.setHostname(workerId + ".local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("DARWIN");
        worker.setArchitecture("arm64");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(0);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("hash_p5");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.saveAndFlush(worker);

        ExecutionRequest gridReq = new ExecutionRequest();
        gridReq.setHeadless(true);
        gridReq.setDistributed(true);
        gridReq.setTimeoutMs(15000);
        ExecutionResponse gridQueued = executionService.startExecution(projectId, tcResp.getId(), gridReq, true);
        String gridExecId = gridQueued.getExecutionId();

        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(
                workerId, incId, new WorkerAssignmentPollRequestDto(incId, 1, List.of("CHROMIUM"), 10));
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage assignment = pollResp.getAssignment();
        dispatchService.acknowledgeAssignment(workerId, incId, assignment.getAssignmentId(),
                new AssignmentAckRequestDto(assignment.getAssignmentId(), gridExecId, assignment.getClaimGeneration()));

        Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objPayloads = assignment.getTestObjects();
        TestObjectResolver inMemoryResolver = objectId -> {
            if (objectId == null || objPayloads == null) return null;
            var dto = objPayloads.get(objectId);
            if (dto == null) return null;
            TestObject obj = new TestObject();
            obj.setId(dto.getId());
            obj.setName(dto.getName());
            List<TestObjectLocator> locs = new ArrayList<>();
            if (dto.getLocators() != null) {
                for (var l : dto.getLocators()) {
                    TestObjectLocator loc = new TestObjectLocator();
                    loc.setStrategy(LocatorStrategy.valueOf(l.getStrategy()));
                    loc.setValue(l.getValue());
                    loc.setPriority(l.getPriority());
                    loc.setEnabled(l.isEnabled());
                    loc.setExact(l.getExact());
                    locs.add(loc);
                }
            }
            obj.setLocators(locs);
            return obj;
        };

        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext ctx = browser.newContext();
             Page page = ctx.newPage();
             BrowserSessionContext sessionCtx = new BrowserSessionContext(ctx, page, tempDir, gridExecId)) {

            PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
            NetworkSafetyValidator safetyValidator = new NetworkSafetyValidator(true);
            VariableInterpolator interpolator = new VariableInterpolator();
            StepExecutor stepExecutor = new StepExecutor(
                    locatorResolver, safetyValidator, new ProjectResourcePathValidator(), null,
                    new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver),
                    new AssertionActionHandler(locatorResolver),
                    new AdvancedElementDispatcher(locatorResolver),
                    new NetworkRouteStrategyHandler(safetyValidator, interpolator),
                    new BrowserPermissionStrategyHandler(interpolator)
            );
            FlowExecutionEngine flowEngine = new FlowExecutionEngine(stepExecutor, interpolator);

            FlowTelemetrySink gridSink = new FlowTelemetrySink() {
                @Override
                public void onInvocationStarted(StepExecutionResult result) {
                    dispatchService.recordAssignmentProgress(workerId, incId, assignment.getAssignmentId(),
                            toProgressDto(result, gridExecId, assignment.getClaimGeneration(), incId));
                }

                @Override
                public void onInvocationCompleted(StepExecutionResult result) {
                    dispatchService.recordAssignmentProgress(workerId, incId, assignment.getAssignmentId(),
                            toProgressDto(result, gridExecId, assignment.getClaimGeneration(), incId));
                }
            };

            FlowExecutionContext flowCtx = new FlowExecutionContext(
                    gridExecId, projectId, 1, assignment.getClaimGeneration(),
                    sessionCtx, inMemoryResolver, tempDir, 3000,
                    new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP,
                    gridSink, null, null, Map.of()
            );

            FlowExecutionResult res = flowEngine.execute(assignment.getTestCase().getNodes(), flowCtx);
            assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);

            AssignmentCompleteRequestDto completeDto = new AssignmentCompleteRequestDto();
            completeDto.setWorkerIncarnationId(incId);
            completeDto.setExecutionId(gridExecId);
            completeDto.setClaimGeneration(assignment.getClaimGeneration());
            completeDto.setStatus("PASSED");
            completeDto.setDurationMs(100L);
            completeDto.setCleanupStatus("CLEAN_EXIT");
            dispatchService.completeAssignment(workerId, incId, assignment.getAssignmentId(), completeDto);
        }

        List<StepExecutionResultEntity> gridRows = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(gridExecId);
        assertThat(gridRows).hasSameSizeAs(localRows);
        for (int i = 0; i < localRows.size(); i++) {
            assertThat(gridRows.get(i).getAuthoredNodeId()).isEqualTo(localRows.get(i).getAuthoredNodeId());
            assertThat(gridRows.get(i).getNodeType()).isEqualTo(localRows.get(i).getNodeType());
            assertThat(gridRows.get(i).getStatus()).isEqualTo(localRows.get(i).getStatus());
        }
        assertThat(gridRows).anyMatch(r -> "wait-delayed".equals(r.getAuthoredNodeId()) && r.getStatus().name().equals("PASSED"));
        assertThat(gridRows).anyMatch(r -> "act-try-fail".equals(r.getAuthoredNodeId()) && r.getStatus().name().equals("FAILED"));
        assertThat(gridRows).anyMatch(r -> "act-catch-ok".equals(r.getAuthoredNodeId()) && r.getStatus().name().equals("PASSED"));
        assertThat(gridRows).anyMatch(r -> "act-fin-ok".equals(r.getAuthoredNodeId()) && r.getStatus().name().equals("PASSED"));
    }

    @Test
    void retryNodePersistsParentChildFkAttemptNumbersAndDistinctInvocationIdsInPostgres() {
        var objMissing = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_retry_missing", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#never-exists-retry", 1))));
        var objOkBtn = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_retry_ok_btn", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#ok-btn", 1))));

        ActionNode openPage = new ActionNode("act-retry-open", "Open Page", ActionType.OPEN_URL, null, Map.of("url", pageUrl));

        RetryNode retryNode = new RetryNode();
        retryNode.setId("retry-pg-1");
        retryNode.setName("Bounded Retry In Postgres");
        RetryPolicy rp = new RetryPolicy();
        rp.setMaxAttempts(2);
        rp.setBackoffMs(10L);
        retryNode.setPolicy(rp);
        retryNode.setNodes(List.of(
                new ActionNode("act-retry-child", "Click Missing In Retry", ActionType.CLICK, objMissing.getId(), Map.of())
        ));

        TryCatchNode wrapper = new TryCatchNode();
        wrapper.setId("tc-retry-wrap");
        wrapper.setName("Recover Exhausted Retry");
        wrapper.setTryNodes(List.of(retryNode));
        wrapper.setCatchNodes(List.of(
                new ActionNode("act-retry-catch-ok", "Click Fallback", ActionType.CLICK, objOkBtn.getId(), Map.of())
        ));

        TestCaseResponse tcResp = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Phase 5 Retry Postgres Persistence",
                "Verifies RETRY parent-child FK, attemptNumber, and distinct invocationId rows in PostgreSQL",
                null,
                List.of(openPage, wrapper)
        ));

        ExecutionRequest req = new ExecutionRequest();
        req.setHeadless(true);
        req.setDistributed(false);
        req.setTimeoutMs(15000);
        ExecutionResponse resp = executionService.startExecution(projectId, tcResp.getId(), req, true);
        assertThat(resp.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> rows = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(resp.getExecutionId());
        StepExecutionResultEntity retryParentRow = rows.stream()
                .filter(r -> "retry-pg-1".equals(r.getAuthoredNodeId()))
                .findFirst().orElseThrow();
        assertThat(retryParentRow.getNodeType().name()).isEqualTo("RETRY");
        assertThat(retryParentRow.getAttemptNumber()).isEqualTo(2);

        List<StepExecutionResultEntity> retryChildRows = rows.stream()
                .filter(r -> "act-retry-child".equals(r.getAuthoredNodeId()))
                .toList();
        assertThat(retryChildRows).hasSize(2);
        assertThat(retryChildRows.get(0).getAttemptNumber()).isEqualTo(1);
        assertThat(retryChildRows.get(1).getAttemptNumber()).isEqualTo(2);
        assertThat(retryChildRows.get(0).getParentInvocationId()).isEqualTo(retryParentRow.getInvocationId());
        assertThat(retryChildRows.get(1).getParentInvocationId()).isEqualTo(retryParentRow.getInvocationId());
        assertThat(retryChildRows.get(0).getInvocationId()).isNotEqualTo(retryChildRows.get(1).getInvocationId());
        assertThat(retryChildRows.get(0).getExecutionSeq()).isLessThan(retryChildRows.get(1).getExecutionSeq());
        assertThat(retryParentRow.getExecutionSeq()).isLessThan(retryChildRows.get(0).getExecutionSeq());
    }

    private AssignmentProgressRequestDto toProgressDto(
            StepExecutionResult r,
            String executionId,
            long claimGeneration,
            String incarnationId
    ) {
        AssignmentProgressRequestDto dto = new AssignmentProgressRequestDto();
        dto.setExecutionId(executionId);
        dto.setWorkerIncarnationId(incarnationId);
        dto.setClaimGeneration(claimGeneration);
        dto.setInvocationId(r.getInvocationId());
        dto.setInvocationRevision(r.getInvocationRevision());
        dto.setEventId(r.getEventId());
        dto.setAuthoredNodeId(r.getAuthoredNodeId());
        dto.setParentInvocationId(r.getParentInvocationId());
        dto.setExecutionPath(r.getExecutionPath());
        dto.setDepth(r.getDepth());
        dto.setNodeType(r.getNodeType() != null ? r.getNodeType().name() : "ACTION");
        dto.setBranchKey(r.getBranchKey());
        dto.setSkipReason(r.getSkipReason());
        dto.setConditionOutcome(r.getConditionOutcome());
        dto.setConditionSummary(r.getConditionSummary());
        dto.setAttemptNumber(r.getAttemptNumber());
        dto.setExecutionSeq(r.getExecutionSeq());
        dto.setStepIndex(r.getExecutionSeq());
        dto.setStepId(r.getStepId());
        dto.setStepName(r.getStepName());
        dto.setAction(r.getAction() != null ? r.getAction().name() : null);
        dto.setStatus(r.getStatus().name());
        dto.setDurationMs(r.getDurationMs());
        dto.setDiagnostic(r.getDiagnostic());
        dto.setErrorCode(r.getErrorCode());
        dto.setErrorMessage(r.getErrorMessage());
        return dto;
    }
}
