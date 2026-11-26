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
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true",
        "openautomate.grid.enabled=true",
        "openautomate.redis.enabled=false"
})
class Phase4DataDrivenGridIsolationIntegrationTest {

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
        localServer.createContext("/p4-grid", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                      <body>
                        <div id="role-banner">ADMIN_PORTAL</div>
                        <button id="admin-btn">Admin Action</button>
                        <button id="guest-btn">Guest Action</button>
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
                userRepository.saveAndFlush(new UserEntity("phase4-grid@test.local", "hash", "Phase4 Tester")));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user.getEmail(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_USER"))
                )
        );
        ProjectSummaryResponse proj = projectService.createProject(
                new CreateProjectRequest("Phase4Grid_" + System.currentTimeMillis(), "Phase4 Parity", ProjectType.WEB, null));
        projectId = proj.getId();
        pageUrl = "http://127.0.0.1:" + localPort + "/p4-grid";
    }

    @Test
    void parallelGridRowsRemainIsolatedAndMatchLocalExecutionWithSensitiveMasking() throws Exception {
        var objBanner = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_banner", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#role-banner", 1))));
        var objAdminBtn = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_admin_btn", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#admin-btn", 1))));
        var objGuestBtn = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_guest_btn", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#guest-btn", 1))));

        ActionNode openPage = new ActionNode("act-open", "Open Page", ActionType.OPEN_URL, null, Map.of("url", pageUrl));

        VariableNode capturePortal = new VariableNode();
        capturePortal.setId("var-portal");
        capturePortal.setVariableName("portalName");
        capturePortal.setOperation(VariableOperation.CAPTURE_TEXT);
        capturePortal.setObjectId(objBanner.getId());

        VariableNode setRowSecret = new VariableNode();
        setRowSecret.setId("var-secret");
        setRowSecret.setVariableName("rowToken");
        setRowSecret.setSensitive(true);
        setRowSecret.setOperation(VariableOperation.SET_VARIABLE);
        setRowSecret.setValue("${data.api_token}");

        // IF: data.userRole == "ADMIN" AND portalName CONTAINS "ADMIN"
        ConditionClause roleAdmin = new ConditionClause();
        roleAdmin.setConditionType(ConditionType.VARIABLE_COMPARE);
        roleAdmin.setVariableName("data.userRole");
        roleAdmin.setOperator(ComparisonOperator.EQUALS);
        roleAdmin.setExpectedValue("ADMIN");

        ConditionClause portalCheck = new ConditionClause();
        portalCheck.setConditionType(ConditionType.VARIABLE_COMPARE);
        portalCheck.setVariableName("portalName");
        portalCheck.setOperator(ComparisonOperator.CONTAINS);
        portalCheck.setExpectedValue("ADMIN");

        ConditionGroup ifGroup = new ConditionGroup();
        ifGroup.setOperator(LogicalOperator.AND);
        ifGroup.setClauses(List.of(roleAdmin, portalCheck));

        ConditionalBranch ifBranch = new ConditionalBranch();
        ifBranch.setBranchKey("if");
        ifBranch.setCondition(ifGroup);
        ifBranch.setNodes(List.of(new ActionNode("act-admin", "Click Admin", ActionType.CLICK, objAdminBtn.getId(), Map.of())));

        ConditionalNode condNode = new ConditionalNode();
        condNode.setId("cond-role");
        condNode.setBranches(List.of(ifBranch));
        condNode.setElseNodes(List.of(new ActionNode("act-guest", "Click Guest", ActionType.CLICK, objGuestBtn.getId(), Map.of())));

        TestCaseResponse tcResp = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Phase 4 Grid Isolation",
                "Verifies row isolation and sensitive masking",
                null,
                List.of(openPage, capturePortal, setRowSecret, condNode)
        ));

        // 1. Local execution with ADMIN row
        ExecutionRequest localAdminReq = new ExecutionRequest();
        localAdminReq.setHeadless(true);
        localAdminReq.setDistributed(false);
        localAdminReq.setIterationVariables(Map.of("userRole", "ADMIN", "api_token", "SECRET_ADMIN_999"));
        ExecutionResponse localAdminResp = executionService.startExecution(projectId, tcResp.getId(), localAdminReq, true);
        assertThat(localAdminResp.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        List<StepExecutionResultEntity> localAdminRows = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(localAdminResp.getExecutionId());
        assertThat(localAdminRows).anyMatch(r -> "cond-role".equals(r.getAuthoredNodeId()) && "if".equals(r.getBranchKey()));
        assertThat(localAdminRows).anyMatch(r -> "act-admin".equals(r.getAuthoredNodeId()) && r.getStatus().name().equals("PASSED"));

        // 2. Parallel Grid Worker executions: Row 1 (ADMIN) and Row 2 (GUEST)
        String worker1 = registerWorker("p4-w1");
        String worker2 = registerWorker("p4-w2");

        ExecutionRequest gridReq1 = new ExecutionRequest();
        gridReq1.setHeadless(true);
        gridReq1.setDistributed(true);
        gridReq1.setDataIterationIndex(1);
        gridReq1.setIterationVariables(Map.of("userRole", "ADMIN", "api_token", "SECRET_ROW1_AAA"));

        ExecutionRequest gridReq2 = new ExecutionRequest();
        gridReq2.setHeadless(true);
        gridReq2.setDistributed(true);
        gridReq2.setDataIterationIndex(2);
        gridReq2.setIterationVariables(Map.of("userRole", "GUEST", "api_token", "SECRET_ROW2_BBB"));

        ExecutionResponse q1 = executionService.startExecution(projectId, tcResp.getId(), gridReq1, true);
        ExecutionResponse q2 = executionService.startExecution(projectId, tcResp.getId(), gridReq2, true);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<String> f1 = pool.submit(() -> runClaimedAssignment(worker1, "inc-1"));
            Future<String> f2 = pool.submit(() -> runClaimedAssignment(worker2, "inc-2"));
            f1.get(30, TimeUnit.SECONDS);
            f2.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        List<StepExecutionResultEntity> gridRows1 = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(q1.getExecutionId());
        List<StepExecutionResultEntity> gridRows2 = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(q2.getExecutionId());

        // Row 1 (ADMIN) took 'if' branch, matching localAdminRows
        assertThat(gridRows1).anyMatch(r -> "cond-role".equals(r.getAuthoredNodeId()) && "if".equals(r.getBranchKey()));
        assertThat(gridRows1).anyMatch(r -> "act-admin".equals(r.getAuthoredNodeId()));
        // Row 2 (GUEST) took 'else' branch (zero cross-row contamination from Row 1!)
        assertThat(gridRows2).anyMatch(r -> "cond-role".equals(r.getAuthoredNodeId()) && "else".equals(r.getBranchKey()));
        assertThat(gridRows2).anyMatch(r -> "act-guest".equals(r.getAuthoredNodeId()));

        // Sensitive values MUST NOT appear in persisted telemetry!
        for (StepExecutionResultEntity r : gridRows1) {
            if (r.getDiagnostic() != null) assertThat(r.getDiagnostic()).doesNotContain("SECRET_ROW1_AAA");
            if (r.getConditionSummary() != null) assertThat(r.getConditionSummary()).doesNotContain("SECRET_ROW1_AAA");
        }
        for (StepExecutionResultEntity r : gridRows2) {
            if (r.getDiagnostic() != null) assertThat(r.getDiagnostic()).doesNotContain("SECRET_ROW2_BBB");
            if (r.getConditionSummary() != null) assertThat(r.getConditionSummary()).doesNotContain("SECRET_ROW2_BBB");
        }
    }

    private String registerWorker(String prefix) {
        String workerId = prefix + "-" + UUID.randomUUID().toString().substring(0, 6);
        String incId = workerId.startsWith("p4-w1") ? "inc-1" : "inc-2";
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
        worker.setSessionTokenHash("hash_" + workerId);
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.saveAndFlush(worker);
        return workerId;
    }

    private String runClaimedAssignment(String workerId, String incarnationId) {
        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(
                workerId, incarnationId, new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 10));
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage assignment = pollResp.getAssignment();
        String execId = assignment.getExecutionId();
        dispatchService.acknowledgeAssignment(workerId, incarnationId, assignment.getAssignmentId(),
                new AssignmentAckRequestDto(assignment.getAssignmentId(), execId, assignment.getClaimGeneration()));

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
             BrowserSessionContext sessionCtx = new BrowserSessionContext(ctx, page, tempDir, execId)) {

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
                    dispatchService.recordAssignmentProgress(workerId, incarnationId, assignment.getAssignmentId(),
                            toProgressDto(result, execId, assignment.getClaimGeneration(), incarnationId));
                }

                @Override
                public void onInvocationCompleted(StepExecutionResult result) {
                    dispatchService.recordAssignmentProgress(workerId, incarnationId, assignment.getAssignmentId(),
                            toProgressDto(result, execId, assignment.getClaimGeneration(), incarnationId));
                }
            };

            ExecutionVariableStack rowStack = new ExecutionVariableStack(assignment.getIterationVariables());
            FlowExecutionContext flowCtx = new FlowExecutionContext(
                    execId, projectId,
                    assignment.getDataIterationIndex() > 0 ? assignment.getDataIterationIndex() : 1,
                    assignment.getClaimGeneration(),
                    sessionCtx, inMemoryResolver, tempDir, 15000,
                    rowStack, Map.of(), ExecutionGuard.NOOP,
                    gridSink, null, null, Map.of()
            );

            FlowExecutionResult res = flowEngine.execute(assignment.getTestCase().getNodes(), flowCtx);
            assertThat(res.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);

            AssignmentCompleteRequestDto completeDto = new AssignmentCompleteRequestDto();
            completeDto.setWorkerIncarnationId(incarnationId);
            completeDto.setExecutionId(execId);
            completeDto.setClaimGeneration(assignment.getClaimGeneration());
            completeDto.setStatus("PASSED");
            completeDto.setDurationMs(100L);
            completeDto.setCleanupStatus("CLEAN_EXIT");
            dispatchService.completeAssignment(workerId, incarnationId, assignment.getAssignmentId(), completeDto);
        }
        return execId;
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
