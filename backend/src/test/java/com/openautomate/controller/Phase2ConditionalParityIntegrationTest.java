package com.openautomate.controller;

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
import com.openautomate.model.execution.*;
import com.openautomate.model.flow.*;
import com.openautomate.model.grid.BrowserEngine;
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
import com.microsoft.playwright.*;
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
class Phase2ConditionalParityIntegrationTest {

    private static HttpServer localServer;
    private static int localPort;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private ExecutionDispatchService dispatchService;

    @Autowired
    private StepExecutionResultJpaRepository stepResultRepository;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @TempDir
    Path tempDir;

    private String projectId;
    private String pageUrl;

    @BeforeAll
    static void startServer() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localPort = localServer.getAddress().getPort();
        localServer.createContext("/cond-parity", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                      <body>
                        <h1 id="heading">Phase 2 Parity</h1>
                        <button id="active-btn">Continue</button>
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
                userRepository.saveAndFlush(new UserEntity("phase2-parity@test.local", "hash", "Parity Tester")));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user.getEmail(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_USER"))
                )
        );
        ProjectSummaryResponse proj = projectService.createProject(
                new CreateProjectRequest("Phase2Parity_" + System.currentTimeMillis(), "Parity", ProjectType.WEB, null));
        projectId = proj.getId();
        pageUrl = "http://127.0.0.1:" + localPort + "/cond-parity";
    }

    private ConditionGroup singleClause(ConditionType type, String objectId, String expectedValue) {
        ConditionClause c = new ConditionClause();
        c.setConditionType(type);
        c.setObjectId(objectId);
        c.setExpectedValue(expectedValue);
        ConditionGroup g = new ConditionGroup();
        g.setClauses(List.of(c));
        return g;
    }

    @Test
    void localAndGridWorkerConditionalExecutionProduceIdenticalBranchAndTelemetryParity() {
        var objMissing = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_missing", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#missing-banner", 1))));
        var objBtn = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_btn", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#active-btn", 1))));
        var objHeading = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_heading", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#heading", 1))));

        ActionNode openPage = new ActionNode("act-open", "Open Page", ActionType.OPEN_URL, null, Map.of("url", pageUrl));
        ActionNode ifNever = new ActionNode("act-if-never", "If Never", ActionType.WAIT_FOR_PAGE_READINESS, null, Map.of("state", "domcontentloaded"));
        ActionNode nestedClick = new ActionNode("act-nested-click", "Click Active Button", ActionType.CLICK, objBtn.getId(), Map.of());
        ActionNode elseNever = new ActionNode("act-else-never", "Else Never", ActionType.WAIT_FOR_PAGE_READINESS, null, Map.of("state", "domcontentloaded"));
        ActionNode postSibling = new ActionNode("act-post", "Post Conditional Wait", ActionType.WAIT_FOR_PAGE_READINESS, null, Map.of("state", "domcontentloaded"));

        ConditionalBranch nestedIf = new ConditionalBranch();
        nestedIf.setBranchKey("if");
        nestedIf.setLabel("Heading Contains Parity");
        nestedIf.setCondition(singleClause(ConditionType.ELEMENT_TEXT_CONTAINS, objHeading.getId(), "Parity"));
        nestedIf.setNodes(List.of(nestedClick));

        ConditionalNode nestedCond = new ConditionalNode();
        nestedCond.setId("cond-nested");
        nestedCond.setName("Nested Heading Check");
        nestedCond.setBranches(List.of(nestedIf));

        ConditionalBranch outerIf = new ConditionalBranch();
        outerIf.setBranchKey("if");
        outerIf.setLabel("Missing Banner");
        outerIf.setCondition(singleClause(ConditionType.ELEMENT_EXISTS, objMissing.getId(), null));
        outerIf.setNodes(List.of(ifNever));

        ConditionalBranch outerElseIf = new ConditionalBranch();
        outerElseIf.setBranchKey("else_if_1");
        outerElseIf.setLabel("Button Visible");
        outerElseIf.setCondition(singleClause(ConditionType.ELEMENT_VISIBLE, objBtn.getId(), null));
        outerElseIf.setNodes(List.of(nestedCond));

        ConditionalNode outerCond = new ConditionalNode();
        outerCond.setId("cond-outer");
        outerCond.setName("Outer Decision");
        outerCond.setBranches(List.of(outerIf, outerElseIf));
        outerCond.setElseNodes(List.of(elseNever));

        TestCaseResponse tcResp = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Phase 2 Parity Conditional",
                "Verifies local vs grid parity",
                null,
                List.of(openPage, outerCond, postSibling)
        ));

        // 1. Local execution
        ExecutionRequest localReq = new ExecutionRequest();
        localReq.setHeadless(true);
        localReq.setDistributed(false);
        ExecutionResponse localResp = executionService.startExecution(projectId, tcResp.getId(), localReq, true);
        assertThat(localResp.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> localRows = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(localResp.getExecutionId());

        // 2. Grid Worker execution via ExecutionDispatchService + FlowExecutionEngine (zero DB lookups during evaluation)
        String workerId = "phase2-parity-worker-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname(workerId + ".local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("DARWIN");
        worker.setArchitecture("arm64");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(0);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("hash_p2");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.saveAndFlush(worker);

        ExecutionRequest gridReq = new ExecutionRequest();
        gridReq.setHeadless(true);
        gridReq.setDistributed(true);
        ExecutionResponse gridQueued = executionService.startExecution(projectId, tcResp.getId(), gridReq, true);
        String gridExecId = gridQueued.getExecutionId();

        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(
                workerId, incarnationId, new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 10));
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage assignment = pollResp.getAssignment();
        dispatchService.acknowledgeAssignment(workerId, incarnationId, assignment.getAssignmentId(),
                new AssignmentAckRequestDto(assignment.getAssignmentId(), gridExecId, assignment.getClaimGeneration()));

        Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objPayloads = assignment.getTestObjects();
        TestObjectResolver inMemoryResolver = objectId -> {
            if (objectId == null || objPayloads == null) return null;
            ExecutionAssignmentPackage.TestObjectPayloadDto dto = objPayloads.get(objectId);
            if (dto == null) return null;
            TestObject obj = new TestObject();
            obj.setId(dto.getId());
            obj.setName(dto.getName());
            List<TestObjectLocator> locs = new ArrayList<>();
            if (dto.getLocators() != null) {
                for (ExecutionAssignmentPackage.LocatorPayloadDto l : dto.getLocators()) {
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
             BrowserContext browserCtx = browser.newContext();
             Page page = browserCtx.newPage();
             BrowserSessionContext sessionCtx = new BrowserSessionContext(browserCtx, page, tempDir, gridExecId)) {

            PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
            NetworkSafetyValidator safetyValidator = new NetworkSafetyValidator(true);
            VariableInterpolator interpolator = new VariableInterpolator();
            StepExecutor stepExecutor = new StepExecutor(
                    locatorResolver,
                    safetyValidator,
                    new ProjectResourcePathValidator(),
                    null,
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
                            toProgressDto(result, gridExecId, assignment.getClaimGeneration(), incarnationId));
                }

                @Override
                public void onInvocationCompleted(StepExecutionResult result) {
                    dispatchService.recordAssignmentProgress(workerId, incarnationId, assignment.getAssignmentId(),
                            toProgressDto(result, gridExecId, assignment.getClaimGeneration(), incarnationId));
                }
            };

            FlowExecutionContext flowCtx = new FlowExecutionContext(
                    gridExecId, projectId, 1, assignment.getClaimGeneration(),
                    sessionCtx, inMemoryResolver, tempDir, 15000,
                    new ExecutionVariableStack(), Map.of(), ExecutionGuard.NOOP,
                    gridSink, null, null, Map.of()
            );

            FlowExecutionResult gridFlowResult = flowEngine.execute(assignment.getTestCase().getNodes(), flowCtx);
            assertThat(gridFlowResult.getStatus()).isEqualTo(FlowExecutionStatus.PASSED);

            AssignmentCompleteRequestDto completeDto = new AssignmentCompleteRequestDto();
            completeDto.setWorkerIncarnationId(incarnationId);
            completeDto.setExecutionId(gridExecId);
            completeDto.setClaimGeneration(assignment.getClaimGeneration());
            completeDto.setStatus("PASSED");
            completeDto.setDurationMs(100L);
            completeDto.setCleanupStatus("CLEAN_EXIT");
            dispatchService.completeAssignment(workerId, incarnationId, assignment.getAssignmentId(), completeDto);
        }

        List<StepExecutionResultEntity> gridRows = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(gridExecId);

        // 3. Assert semantic parity between local and Grid execution
        assertThat(gridRows).hasSameSizeAs(localRows);
        for (int i = 0; i < localRows.size(); i++) {
            StepExecutionResultEntity l = localRows.get(i);
            StepExecutionResultEntity g = gridRows.get(i);
            assertThat(g.getAuthoredNodeId()).isEqualTo(l.getAuthoredNodeId());
            assertThat(g.getNodeType()).isEqualTo(l.getNodeType());
            assertThat(g.getStatus()).isEqualTo(l.getStatus());
            assertThat(g.getBranchKey()).isEqualTo(l.getBranchKey());
            assertThat(g.getSkipReason()).isEqualTo(l.getSkipReason());
            assertThat(g.getConditionOutcome()).isEqualTo(l.getConditionOutcome());
            assertThat(g.getExecutionPath()).isEqualTo(l.getExecutionPath());
            assertThat(g.getDepth()).isEqualTo(l.getDepth());
        }

        assertThat(localRows).anyMatch(r -> "cond-outer".equals(r.getAuthoredNodeId()) && "else_if_1".equals(r.getBranchKey()) && Boolean.TRUE.equals(r.getConditionOutcome()));
        assertThat(localRows).anyMatch(r -> "cond-nested".equals(r.getAuthoredNodeId()) && "if".equals(r.getBranchKey()) && Boolean.TRUE.equals(r.getConditionOutcome()));
        assertThat(localRows).anyMatch(r -> "act-nested-click".equals(r.getAuthoredNodeId()) && r.getStatus() == StepExecutionStatus.PASSED);
        assertThat(localRows).anyMatch(r -> "act-post".equals(r.getAuthoredNodeId()) && r.getStatus() == StepExecutionStatus.PASSED);
        assertThat(localRows.stream().filter(r -> "BRANCH_NOT_TAKEN".equals(r.getSkipReason())).count()).isEqualTo(2);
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
        dto.setErrorCode(r.getErrorCode());
        dto.setErrorMessage(r.getErrorMessage());
        return dto;
    }
}
