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
import com.openautomate.service.FlowComponentService;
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
import org.springframework.web.server.ResponseStatusException;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true",
        "openautomate.grid.enabled=true",
        "openautomate.redis.enabled=false"
})
class Phase7ComponentAndGridParityIntegrationTest {

    private static HttpServer localServer;
    private static int localPort;

    @Autowired private ProjectService projectService;
    @Autowired private ObjectRepositoryService objectRepositoryService;
    @Autowired private FlowComponentService componentService;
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
        localServer.createContext("/p7-comp", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                      <body>
                        <input id="name-input" type="text" />
                        <button id="apply-btn">Apply</button>
                        <div id="greeting"></div>
                        <script>
                          document.getElementById('apply-btn').addEventListener('click', () => {
                            const v = document.getElementById('name-input').value;
                            document.getElementById('greeting').textContent = 'Hello, ' + v;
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
                userRepository.saveAndFlush(new UserEntity("phase7-grid@test.local", "hash", "Phase7 Tester")));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user.getEmail(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"), new SimpleGrantedAuthority("ROLE_USER"))
                )
        );
        ProjectSummaryResponse proj = projectService.createProject(
                new CreateProjectRequest("Phase7Grid_" + System.currentTimeMillis(), "Phase7 Parity", ProjectType.WEB, null));
        projectId = proj.getId();
        pageUrl = "http://127.0.0.1:" + localPort + "/p7-comp";
    }

    @Test
    void reusableComponentReuseGuardsAndLocalGridParityWithPostgresTelemetry() {
        var objInput = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_name_input", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#name-input", 1))));
        var objApply = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_apply_btn", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#apply-btn", 1))));
        var objGreeting = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_greeting", "", "DEFAULT",
                List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#greeting", 1))));

        // Create reusable component: types ${userName}, clicks Apply, captures #greeting into outBanner
        VariableNode captureGreeting = new VariableNode();
        captureGreeting.setId("comp-var-1");
        captureGreeting.setVariableName("outBanner");
        captureGreeting.setOperation(VariableOperation.CAPTURE_TEXT);
        captureGreeting.setObjectId(objGreeting.getId());
        captureGreeting.setScope(VariableScope.LOCAL);

        FlowComponent compReq = new FlowComponent();
        compReq.setId("comp-greet");
        compReq.setName("Greet User");
        compReq.setInputParameters(List.of(
                new ComponentParameterDefinition("userName", ComponentParameterType.STRING, true, null)
        ));
        compReq.setOutputParameters(List.of(
                new ComponentParameterDefinition("outBanner", ComponentParameterType.STRING, false, null)
        ));
        compReq.setNodes(List.of(
                new ActionNode("comp-type", "Type User", ActionType.SET_TEXT, objInput.getId(), Map.of("text", "${userName}")),
                new ActionNode("comp-click", "Click Apply", ActionType.CLICK, objApply.getId(), Map.of()),
                captureGreeting
        ));
        FlowComponent savedComp = componentService.createComponent(projectId, compReq);
        assertThat(savedComp.getId()).isEqualTo("comp-greet");

        // Object deletion guard across components
        assertThatThrownBy(() -> objectRepositoryService.deleteObject(projectId, objInput.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("reusable component");

        // Cycle detection guard (A -> B -> A)
        FlowComponent compAInit = new FlowComponent();
        compAInit.setId("comp-A");
        compAInit.setName("Comp A");
        compAInit.setNodes(List.of());
        componentService.createComponent(projectId, compAInit);

        FlowComponent compB = new FlowComponent();
        compB.setId("comp-B");
        compB.setName("Comp B");
        CallComponentNode callBtoA = new CallComponentNode();
        callBtoA.setId("c-b-a");
        callBtoA.setComponentId("comp-A");
        compB.setNodes(List.of(callBtoA));
        componentService.createComponent(projectId, compB);

        FlowComponent compAUpdate = new FlowComponent();
        compAUpdate.setId("comp-A");
        compAUpdate.setName("Comp A");
        CallComponentNode callAtoB = new CallComponentNode();
        callAtoB.setId("c-a-b");
        callAtoB.setComponentId("comp-B");
        compAUpdate.setNodes(List.of(callAtoB));
        assertThatThrownBy(() -> componentService.updateComponent(projectId, "comp-A", compAUpdate))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Circular component dependency");

        // Test Case 1 & Test Case 2 both reuse comp-greet
        ActionNode openPage = new ActionNode("act-open", "Open Page", ActionType.OPEN_URL, null, Map.of("url", pageUrl));
        CallComponentNode callAlice = new CallComponentNode();
        callAlice.setId("call-alice");
        callAlice.setComponentId("comp-greet");
        callAlice.setInputBindings(Map.of("userName", "Alice"));
        callAlice.setOutputBindings(Map.of("outBanner", "callerBanner"));

        ConditionClause verifyCallerBanner = new ConditionClause();
        verifyCallerBanner.setConditionType(ConditionType.VARIABLE_COMPARE);
        verifyCallerBanner.setVariableName("callerBanner");
        verifyCallerBanner.setOperator(ComparisonOperator.EQUALS);
        verifyCallerBanner.setExpectedValue("Hello, Alice");
        ConditionGroup verifyGroup = new ConditionGroup();
        verifyGroup.setClauses(List.of(verifyCallerBanner));
        ConditionalNode checkOutput = new ConditionalNode();
        checkOutput.setId("cond-out");
        ConditionalBranch br = new ConditionalBranch();
        br.setBranchKey("if");
        br.setCondition(verifyGroup);
        br.setNodes(List.of(new ActionNode("act-ok", "Verify Click", ActionType.CLICK, objApply.getId(), Map.of())));
        checkOutput.setBranches(List.of(br));

        TestCaseResponse tc1 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Phase 7 Reuse TC1", "Reuses Greet User", null, List.of(openPage, callAlice, checkOutput)
        ));

        CallComponentNode callBob = new CallComponentNode();
        callBob.setId("call-bob");
        callBob.setComponentId("comp-greet");
        callBob.setInputBindings(Map.of("userName", "Bob"));
        TestCaseResponse tc2 = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Phase 7 Reuse TC2", "Reuses Greet User again", null, List.of(openPage, callBob)
        ));

        // Component deletion guard when referenced by test case
        assertThatThrownBy(() -> componentService.deleteComponent(projectId, "comp-greet"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("referenced by test case");

        // 1. Local execution of TC1 & TC2
        ExecutionRequest localReq = new ExecutionRequest();
        localReq.setHeadless(true);
        localReq.setDistributed(false);
        localReq.setTimeoutMs(15000);
        ExecutionResponse localResp1 = executionService.startExecution(projectId, tc1.getId(), localReq, true);
        assertThat(localResp1.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        ExecutionResponse localResp2 = executionService.startExecution(projectId, tc2.getId(), localReq, true);
        assertThat(localResp2.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> localRows = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(localResp1.getExecutionId());
        StepExecutionResultEntity localCallRow = localRows.stream()
                .filter(r -> "call-alice".equals(r.getAuthoredNodeId())).findFirst().orElseThrow();
        assertThat(localCallRow.getComponentId()).isEqualTo("comp-greet");
        assertThat(localRows).anyMatch(r -> "comp-type".equals(r.getAuthoredNodeId())
                && localCallRow.getInvocationId().equals(r.getParentInvocationId())
                && "comp-greet".equals(r.getComponentId()));
        assertThat(localRows).anyMatch(r -> "act-ok".equals(r.getAuthoredNodeId()) && r.getStatus().name().equals("PASSED"));

        // 2. Grid Worker execution of TC1 (verifying bundled components + objects)
        String workerId = "p7-worker-" + UUID.randomUUID().toString().substring(0, 6);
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
        worker.setSessionTokenHash("hash_p7");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.saveAndFlush(worker);

        ExecutionRequest gridReq = new ExecutionRequest();
        gridReq.setHeadless(true);
        gridReq.setDistributed(true);
        gridReq.setTimeoutMs(15000);
        ExecutionResponse gridQueued = executionService.startExecution(projectId, tc1.getId(), gridReq, true);
        String gridExecId = gridQueued.getExecutionId();

        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(
                workerId, incId, new WorkerAssignmentPollRequestDto(incId, 1, List.of("CHROMIUM"), 10));
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage assignment = pollResp.getAssignment();
        assertThat(assignment.getComponents()).containsKey("comp-greet");
        assertThat(assignment.getTestObjects()).containsKeys(objInput.getId(), objApply.getId(), objGreeting.getId());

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

        Map<String, FlowComponent> bundledComps = new HashMap<>();
        for (var e : assignment.getComponents().entrySet()) {
            var dto = e.getValue();
            FlowComponent fc = new FlowComponent();
            fc.setId(dto.getId());
            fc.setProjectId(projectId);
            fc.setName(dto.getName());
            fc.setInputParameters(dto.getInputParameters());
            fc.setOutputParameters(dto.getOutputParameters());
            fc.setNodes(dto.getNodes());
            bundledComps.put(e.getKey(), fc);
        }
        ComponentResolver inMemoryCompResolver = new ComponentResolver() {
            @Override public Optional<List<TestNode>> resolveComponentNodes(String p, String id) {
                return Optional.ofNullable(bundledComps.get(id)).map(FlowComponent::getNodes);
            }
            @Override public Optional<FlowComponent> resolveComponent(String p, String id) {
                return Optional.ofNullable(bundledComps.get(id));
            }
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
            flowCtx.setComponentResolver(inMemoryCompResolver);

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
            assertThat(gridRows.get(i).getComponentId()).isEqualTo(localRows.get(i).getComponentId());
        }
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
        dto.setComponentId(r.getComponentId());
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
