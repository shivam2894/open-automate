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
class Phase6LoopAndGridParityIntegrationTest {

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
        localServer.createContext("/p6-loop", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                      <body>
                        <div id="page-num">1</div>
                        <button id="next-btn">Next</button>
                        <script>
                          let p = 1;
                          document.getElementById('next-btn').addEventListener('click', () => {
                            p += 1;
                            document.getElementById('page-num').textContent = String(p);
                            if (p >= 3) {
                              document.getElementById('next-btn').setAttribute('disabled', 'true');
                            }
                          });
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
                userRepository.saveAndFlush(new UserEntity("phase6-grid@test.local", "hash", "Phase6 Tester")));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user.getEmail(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_USER"))
                )
        );
        ProjectSummaryResponse proj = projectService.createProject(
                new CreateProjectRequest("Phase6Grid_" + System.currentTimeMillis(), "Phase6 Parity", ProjectType.WEB, null));
        projectId = proj.getId();
        pageUrl = "http://127.0.0.1:" + localPort + "/p6-loop";
    }

    @Test
    void whilePaginationAndForEachWithBreakProduceLocalAndGridParityAndValidPostgresTelemetry() {
        var objNextBtn = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_next_btn", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#next-btn", 1))));

        ActionNode openPage = new ActionNode("act-open", "Open Pagination", ActionType.OPEN_URL, null, Map.of("url", pageUrl));

        // WHILE #next-btn is enabled -> click #next-btn (runs 2 times: page 1->2, 2->3 where button becomes disabled)
        ConditionClause nextEnabled = new ConditionClause();
        nextEnabled.setConditionType(ConditionType.ELEMENT_ENABLED);
        nextEnabled.setObjectId(objNextBtn.getId());
        ConditionGroup whileCond = new ConditionGroup();
        whileCond.setClauses(List.of(nextEnabled));

        LoopNode whileLoop = new LoopNode();
        whileLoop.setId("loop-while");
        whileLoop.setName("Paginate Until Disabled");
        whileLoop.setLoopType(LoopType.WHILE);
        whileLoop.setCondition(whileCond);
        whileLoop.setMaxIterations(5);
        whileLoop.setBodyNodes(List.of(
                new ActionNode("act-next", "Click Next", ActionType.CLICK, objNextBtn.getId(), Map.of())
        ));

        // FOR_EACH over ["row1", "target", "row3"] -> IF row == "target" -> BREAK
        VariableNode setRows = new VariableNode();
        setRows.setId("var-rows");
        setRows.setVariableName("rows");
        setRows.setOperation(VariableOperation.SET_VARIABLE);
        setRows.setValue("[\"row1\",\"target\",\"row3\"]");

        ConditionClause isTarget = new ConditionClause();
        isTarget.setConditionType(ConditionType.VARIABLE_COMPARE);
        isTarget.setVariableName("rowItem");
        isTarget.setOperator(ComparisonOperator.EQUALS);
        isTarget.setExpectedValue("target");
        ConditionGroup targetGroup = new ConditionGroup();
        targetGroup.setClauses(List.of(isTarget));

        LoopControlNode brk = new LoopControlNode();
        brk.setId("ctrl-break");
        brk.setControlType(LoopControlType.BREAK);

        ConditionalNode ifTarget = new ConditionalNode();
        ifTarget.setId("cond-target");
        ConditionalBranch b = new ConditionalBranch();
        b.setBranchKey("if");
        b.setCondition(targetGroup);
        b.setNodes(List.of(brk));
        ifTarget.setBranches(List.of(b));

        LoopNode forEachLoop = new LoopNode();
        forEachLoop.setId("loop-fe");
        forEachLoop.setName("Scan Rows");
        forEachLoop.setLoopType(LoopType.FOR_EACH);
        forEachLoop.setCollectionVariable("rows");
        forEachLoop.setItemVariable("rowItem");
        forEachLoop.setMaxIterations(5);
        forEachLoop.setBodyNodes(List.of(ifTarget));

        TestCaseResponse tcResp = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Phase 6 Parity Flow",
                "WHILE pagination + FOR_EACH + BREAK",
                null,
                List.of(openPage, whileLoop, setRows, forEachLoop)
        ));

        // 1. Local execution
        ExecutionRequest localReq = new ExecutionRequest();
        localReq.setHeadless(true);
        localReq.setDistributed(false);
        localReq.setTimeoutMs(15000);
        ExecutionResponse localResp = executionService.startExecution(projectId, tcResp.getId(), localReq, true);
        assertThat(localResp.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        List<StepExecutionResultEntity> localRows = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(localResp.getExecutionId());

        StepExecutionResultEntity localWhile = localRows.stream()
                .filter(r -> "loop-while".equals(r.getAuthoredNodeId())).findFirst().orElseThrow();
        List<StepExecutionResultEntity> localNextClicks = localRows.stream()
                .filter(r -> "act-next".equals(r.getAuthoredNodeId())).toList();
        assertThat(localNextClicks).hasSize(2);
        assertThat(localNextClicks).extracting(StepExecutionResultEntity::getLoopIteration).containsExactly(1, 2);
        assertThat(localNextClicks).allMatch(r -> localWhile.getInvocationId().equals(r.getParentInvocationId()));

        // 2. Grid Worker execution
        String workerId = "p6-worker-" + UUID.randomUUID().toString().substring(0, 6);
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
        worker.setSessionTokenHash("hash_p6");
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
                    sessionCtx, inMemoryResolver, tempDir, 15000,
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
            assertThat(gridRows.get(i).getLoopIteration()).isEqualTo(localRows.get(i).getLoopIteration());
        }
        assertThat(gridRows).anyMatch(r -> "ctrl-break".equals(r.getAuthoredNodeId()) && r.getStatus().name().equals("PASSED"));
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
        dto.setLoopIteration(r.getLoopIteration());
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
