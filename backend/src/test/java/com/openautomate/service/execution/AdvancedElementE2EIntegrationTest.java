package com.openautomate.service.execution;

import tools.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.*;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.grid.*;
import com.openautomate.exception.TestCaseValidationException;
import com.openautomate.model.*;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.StepExecutionResultEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.*;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true",
        "openautomate.grid.enabled=true",
        "openautomate.grid.bootstrap-token=owk_boot_b7_e2e_token_999",
        "openautomate.grid.session-token-ttl-seconds=30",
        "openautomate.grid.heartbeat-interval-seconds=5",
        "openautomate.redis.enabled=false"
})
public class AdvancedElementE2EIntegrationTest {

    private static final String BOOTSTRAP_TOKEN = "owk_boot_b7_e2e_token_999";

    @LocalServerPort
    private int controlPlanePort;

    private static HttpServer localWebServer;
    private static int localWebPort;

    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Autowired
    private ObjectMapper objectMapper;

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
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private StepExecutionResultJpaRepository stepResultRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UserEntity executionUser;

    @BeforeAll
    static void startLocalServer() throws IOException {
        localWebServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localWebServer.createContext("/fixtures/phase9-all-actions-fixture.html", exchange -> {
            try (InputStream is = AdvancedElementE2EIntegrationTest.class.getClassLoader()
                    .getResourceAsStream("fixtures/advanced/phase9-all-actions-fixture.html")) {
                if (is == null) {
                    byte[] err = "Fixture not found".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(404, err.length);
                    exchange.getResponseBody().write(err);
                    exchange.close();
                    return;
                }
                byte[] bytes = is.readAllBytes();
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });
        localWebServer.start();
        localWebPort = localWebServer.getAddress().getPort();
    }

    @AfterAll
    static void stopLocalServer() {
        if (localWebServer != null) {
            localWebServer.stop(0);
        }
    }

    @BeforeEach
    void setUpSecurityContext() {
        if (!userRepository.existsByEmailIgnoreCase("e2e-b7@integration.test")) {
            executionUser = new UserEntity("e2e-b7@integration.test", "hash", "E2E B7 User");
            executionUser = userRepository.saveAndFlush(executionUser);
        } else {
            executionUser = userRepository.findByEmailIgnoreCase("e2e-b7@integration.test").get();
        }

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                executionUser.getEmail(), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @AfterEach
    void cleanUpTestProjects() {
        for (String id : createdProjectIds) {
            try {
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM execution_dispatch_queue WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM project_memberships WHERE project_id = ?::uuid", id);
                jdbcTemplate.update("DELETE FROM projects WHERE id = ?::uuid", id);
                projectService.unregisterProject(id);
            } catch (Exception ignored) {
            }
        }
        createdProjectIds.clear();
        SecurityContextHolder.clearContext();
    }

    private Map<String, String> registerPhase9TestObjects(String projectId) {
        Map<String, String> objects = new LinkedHashMap<>();

        // 1. Contenteditable
        var ceObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_contenteditable", "Contenteditable Editor", "DIV",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#unified-ce-editor", 1, true, false))
        ));
        objects.put("CE", ceObj.getId());

        // 2. Rich Text
        var richObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_richtext", "Rich Text Editor", "DIV",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#unified-rich-editor", 1, true, false))
        ));
        objects.put("RICH", richObj.getId());

        // 3. Combobox
        var cbObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_combobox", "Deployment Tier Combobox", "INPUT",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#unified-cb-input", 1, true, false))
        ));
        objects.put("COMBOBOX", cbObj.getId());

        // 4. Calendar Date
        var dateObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_date", "Native Date Input", "INPUT",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#unified-native-date", 1, true, false))
        ));
        objects.put("DATE", dateObj.getId());

        // 5. Slider
        var sliderObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_slider", "HTML5 Range Slider", "INPUT",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#unified-range-input", 1, true, false))
        ));
        objects.put("SLIDER", sliderObj.getId());

        // 6. Table Cell
        var tableObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_table", "Users Data Grid", "TABLE",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#unified-data-grid", 1, true, false))
        ));
        objects.put("TABLE", tableObj.getId());

        // 7 & 8. Tree
        var treeObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_tree", "Organization Hierarchy Tree", "DIV",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#unified-org-tree", 1, true, false))
        ));
        objects.put("TREE", treeObj.getId());

        // 9. Virtual List
        var vlistObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_vlist", "Virtualized Scroll Viewport", "DIV",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#unified-virtual-list", 1, true, false))
        ));
        objects.put("VLIST", vlistObj.getId());

        return objects;
    }

    private List<TestStepDto> buildNineActionSteps(String fixtureUrl, Map<String, String> objIds) {
        return List.of(
                // 0. OPEN_URL
                new TestStepDto("s-0", "Navigate to Unified Fixture", ActionType.OPEN_URL, null, Map.of("url", fixtureUrl)),

                // 1. SET_CONTENTEDITABLE_TEXT
                new TestStepDto("s-1", "Set Contenteditable Text", ActionType.SET_CONTENTEDITABLE_TEXT, objIds.get("CE"),
                        Map.of("text", "Automated E2E Content", "clearFirst", true)),

                // 2. FORMAT_RICH_TEXT
                new TestStepDto("s-2", "Format Rich Text Bold", ActionType.FORMAT_RICH_TEXT, objIds.get("RICH"),
                        Map.of("command", "BOLD")),

                // 3. SELECT_COMBOBOX_OPTION
                new TestStepDto("s-3", "Select Enterprise Tier Combobox Option", ActionType.SELECT_COMBOBOX_OPTION, objIds.get("COMBOBOX"),
                        Map.of("optionText", "Enterprise Tier")),

                // 4. SELECT_CALENDAR_DATE
                new TestStepDto("s-4", "Select Target Calendar Date", ActionType.SELECT_CALENDAR_DATE, objIds.get("DATE"),
                        Map.of("date", "2026-11-28")),

                // 5. SET_SLIDER_VALUE
                new TestStepDto("s-5", "Set Slider to 80", ActionType.SET_SLIDER_VALUE, objIds.get("SLIDER"),
                        Map.of("value", 80, "tolerance", 0.0)),

                // 6. INTERACT_TABLE_CELL
                new TestStepDto("s-6", "Edit and Commit Table Cell", ActionType.INTERACT_TABLE_CELL, objIds.get("TABLE"),
                        Map.of("rowIndex", 0, "columnHeader", "Role", "operation", "SET_VALUE", "cellValue", "Lead Architect", "commitMode", "ENTER")),

                // 7. EXPAND_TREE_NODE
                new TestStepDto("s-7", "Expand Engineering Tree Node", ActionType.EXPAND_TREE_NODE, objIds.get("TREE"),
                        Map.of("nodePath", "Engineering", "desiredState", "EXPAND")),

                // 8. SELECT_TREE_NODE
                new TestStepDto("s-8", "Select Platform Team Tree Node", ActionType.SELECT_TREE_NODE, objIds.get("TREE"),
                        Map.of("nodePath", "Engineering > Quality Automation", "selectionMode", "SINGLE")),

                // 9. SCROLL_TO_VIRTUAL_ITEM
                new TestStepDto("s-9", "Scroll to Virtual Item #50", ActionType.SCROLL_TO_VIRTUAL_ITEM, objIds.get("VLIST"),
                        Map.of("targetText", "Item #50: Target Scroll Checkpoint", "direction", "DOWN", "alignment", "CENTER"))
        );
    }

    @Test
    @DisplayName("Stage B7 E2E: Complete Authoring-to-Execution Lifecycle for All 9 Phase 9 Actions")
    void testFullAuthoringToExecutionLifecycleAllNineActions() {
        // 1. Create Project
        var proj = projectService.createProject(new CreateProjectRequest(
                "E2E_Phase9_Lifecycle_" + System.currentTimeMillis(),
                "Full product authoring and execution lifecycle test for all 9 Phase 9 actions",
                ProjectType.WEB,
                null
        ));
        String projectId = proj.getId();
        createdProjectIds.add(projectId);

        // 2. Register Object Repository items
        Map<String, String> objIds = registerPhase9TestObjects(projectId);
        assertThat(objIds).hasSize(8);

        // 3. Validate Draft Step Payload in-flight via TestCaseService
        String fixtureUrl = "http://127.0.0.1:" + localWebPort + "/fixtures/phase9-all-actions-fixture.html";
        List<TestStepDto> steps = buildNineActionSteps(fixtureUrl, objIds);

        UpdateTestCaseRequest draftRequest = new UpdateTestCaseRequest(
                "Draft TC", "Draft Description", List.of("draft"), steps
        );
        TestCaseValidationResult draftValidation = testCaseService.validateDraft(projectId, draftRequest);
        assertThat(draftValidation.isValid()).as("Draft steps must be valid: " + draftValidation.getIssues()).isTrue();
        assertThat(draftValidation.getErrorCount()).isEqualTo(0);

        // 4. Persist Test Case via TestCaseService
        TestCaseResponse createdTestCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "All_Nine_Phase9_Actions_TestCase",
                "Executes all nine Phase 9 advanced interactions against real browser",
                List.of("phase9", "b7", "e2e"),
                steps
        ));
        assertThat(createdTestCase.getId()).isNotBlank();
        assertThat(createdTestCase.getSteps()).hasSize(10);

        // 5. Reload from YAML and verify parameter fidelity
        TestCaseResponse reloaded = testCaseService.getTestCase(projectId, createdTestCase.getId());
        assertThat(reloaded.getSteps()).hasSize(10);
        for (int i = 0; i < steps.size(); i++) {
            assertThat(reloaded.getSteps().get(i).getAction()).isEqualTo(steps.get(i).getAction());
            assertThat(reloaded.getSteps().get(i).getObjectId()).isEqualTo(steps.get(i).getObjectId());
            assertThat(reloaded.getSteps().get(i).getParameters()).containsAllEntriesOf(steps.get(i).getParameters());
        }

        // 6. Execute Test Case synchronously via Control Plane
        ExecutionRequest execRequest = new ExecutionRequest();
        execRequest.setHeadless(true);
        execRequest.setBrowser(BrowserEngine.CHROMIUM);
        execRequest.setTimeoutMs(15000);

        ExecutionResponse response = executionService.startExecution(projectId, createdTestCase.getId(), execRequest, true);

        // 7. Verify Execution Status and Step Results
        assertNotNull(response);
        assertThat(response.getStatus()).as("Execution must PASS: " + response.getErrorMessage()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(response.getStepResults()).hasSize(10);

        for (var stepRes : response.getStepResults()) {
            assertThat(stepRes.getStatus()).as("Step " + stepRes.getStepIndex() + " (" + stepRes.getStepName() + ") failed: " + stepRes.getErrorMessage())
                    .isEqualTo(StepExecutionStatus.PASSED);
            assertThat(stepRes.getDurationMs()).isGreaterThanOrEqualTo(0);
        }

        // 8. Verify Step Results Persisted to Database
        List<StepExecutionResultEntity> dbStepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(response.getExecutionId());
        assertThat(dbStepResults).hasSize(10);
        for (StepExecutionResultEntity entity : dbStepResults) {
            assertThat(entity.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        }

        // 9. Verify Telemetry in Execution Response
        assertThat(response.getStartTime()).isNotNull();
        assertThat(response.getEndTime()).isNotNull();
        assertThat(response.getDurationMs()).isGreaterThan(0);
    }

    @Test
    @DisplayName("Stage B7 E2E: Distributed Worker Execution Parity for All 9 Actions")
    void testDistributedWorkerExecutionParityAllNineActions() throws Exception {
        String baseUrl = "http://localhost:" + controlPlanePort;
        String workerId = "worker-b7-e2e-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String executionId = "exec-b7-e2e-" + UUID.randomUUID().toString().substring(0, 8);
        var proj = projectService.createProject(new CreateProjectRequest(
                "Distributed_B7_Lifecycle_" + System.currentTimeMillis(),
                "Distributed Grid Worker execution parity test for all 9 Phase 9 actions",
                ProjectType.WEB,
                null
        ));
        String projectId = proj.getId();
        createdProjectIds.add(projectId);
        ProjectEntity project = projectRepository.findById(projectId).orElseThrow();
        String fixtureUrl = "http://127.0.0.1:" + localWebPort + "/fixtures/phase9-all-actions-fixture.html";

        // 1. Worker registers and acquires session token
        String sessionToken = registerWorker(baseUrl, workerId, incarnationId);
        assertThat(sessionToken).startsWith("owk_sess_");

        // Activate worker to ONLINE via heartbeat
        WorkerHeartbeatRequestDto hbDto = new WorkerHeartbeatRequestDto(incarnationId, 0, Collections.emptyMap());
        HttpResponse<String> hbResp = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbDto)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(hbResp.statusCode()).isEqualTo(200);

        // 2. Control plane creates execution entity and enqueues task
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId(executionId);
        exec.setProject(project);
        exec.setTestCaseId("tc-b7-dist");
        exec.setTestCaseName("Distributed Phase 9 All-Actions E2E");
        exec.setStatus(ExecutionStatus.QUEUED);
        exec.setStartTime(Instant.now());
        exec.setTotalSteps(10);
        exec.setClaimGeneration(1L);
        executionRepository.saveAndFlush(exec);

        // Build execution package
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(executionId);
        pkg.setProjectId(projectId);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        cfg.setTimeoutMs(15000);
        pkg.setExecutionConfiguration(cfg);

        // Objects
        Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objectPayloads = new HashMap<>();
        objectPayloads.put("obj-ce", createObjectDto("obj-ce", "Contenteditable Editor", "#unified-ce-editor"));
        objectPayloads.put("obj-rich", createObjectDto("obj-rich", "Rich Text Editor", "#unified-rich-editor"));
        objectPayloads.put("obj-cb", createObjectDto("obj-cb", "Combobox", "#unified-cb-input"));
        objectPayloads.put("obj-date", createObjectDto("obj-date", "Native Date", "#unified-native-date"));
        objectPayloads.put("obj-slider", createObjectDto("obj-slider", "Slider", "#unified-range-input"));
        objectPayloads.put("obj-table", createObjectDto("obj-table", "Table Grid", "#unified-data-grid"));
        objectPayloads.put("obj-tree", createObjectDto("obj-tree", "Org Tree", "#unified-org-tree"));
        objectPayloads.put("obj-vlist", createObjectDto("obj-vlist", "Virtual List", "#unified-virtual-list"));
        pkg.setTestObjects(objectPayloads);

        // Steps
        List<ExecutionAssignmentPackage.TestStepPayloadDto> stepDtos = new ArrayList<>();
        stepDtos.add(createStepDto("s-0", "Navigate", "OPEN_URL", null, Map.of("url", fixtureUrl)));
        stepDtos.add(createStepDto("s-1", "Set CE Text", "SET_CONTENTEDITABLE_TEXT", "obj-ce", Map.of("text", "Automated E2E Content", "clearFirst", true)));
        stepDtos.add(createStepDto("s-2", "Format Bold", "FORMAT_RICH_TEXT", "obj-rich", Map.of("command", "BOLD")));
        stepDtos.add(createStepDto("s-3", "Select Combobox", "SELECT_COMBOBOX_OPTION", "obj-cb", Map.of("optionText", "Enterprise Tier")));
        stepDtos.add(createStepDto("s-4", "Select Date", "SELECT_CALENDAR_DATE", "obj-date", Map.of("date", "2026-11-28")));
        stepDtos.add(createStepDto("s-5", "Set Slider", "SET_SLIDER_VALUE", "obj-slider", Map.of("value", 80, "tolerance", 0.0)));
        stepDtos.add(createStepDto("s-6", "Edit Table Cell", "INTERACT_TABLE_CELL", "obj-table", Map.of("rowIndex", 0, "columnHeader", "Role", "operation", "SET_VALUE", "cellValue", "Lead Architect", "commitMode", "ENTER")));
        stepDtos.add(createStepDto("s-7", "Expand Tree", "EXPAND_TREE_NODE", "obj-tree", Map.of("nodePath", "Engineering", "desiredState", "EXPAND")));
        stepDtos.add(createStepDto("s-8", "Select Tree Node", "SELECT_TREE_NODE", "obj-tree", Map.of("nodePath", "Engineering > Quality Automation", "selectionMode", "SINGLE")));
        stepDtos.add(createStepDto("s-9", "Scroll Virtual Item", "SCROLL_TO_VIRTUAL_ITEM", "obj-vlist", Map.of("targetText", "Item #50: Target Scroll Checkpoint", "direction", "DOWN", "alignment", "CENTER")));

        pkg.setTestCase(new ExecutionAssignmentPackage.TestCasePayloadDto("tc-b7-dist", "B7 Dist Test Case", stepDtos));

        // 3. Enqueue execution
        dispatchService.enqueueExecution(executionId, projectId, null, 100, com.openautomate.model.grid.BrowserEngine.CHROMIUM, "chromium", pkg);

        // 4. Worker Polls
        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 5);
        HttpResponse<String> pollResp = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(pollResp.statusCode()).isEqualTo(200);

        WorkerAssignmentPollResponseDto pollDto = objectMapper.readValue(pollResp.body(), WorkerAssignmentPollResponseDto.class);
        assertThat(pollDto.isHasAssignment()).isTrue();
        String assignmentId = pollDto.getAssignment().getAssignmentId();

        // 5. Worker Acks
        AssignmentAckRequestDto ackDto = new AssignmentAckRequestDto(incarnationId, executionId, 2L);
        HttpResponse<String> ackResp = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(ackDto)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(ackResp.statusCode()).isEqualTo(200);

        // 6. Worker Executes Steps via StepExecutor and Playwright
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        StepExecutor stepExecutor = new StepExecutor(
                locatorResolver,
                validator,
                new ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver),
                new AssertionActionHandler(locatorResolver),
                new AdvancedElementDispatcher(locatorResolver),
                new NetworkRouteStrategyHandler(validator),
                new com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler(new com.openautomate.service.data.VariableInterpolator())
        );
        Map<String, TestObject> testObjectMap = new HashMap<>();
        for (var entry : objectPayloads.entrySet()) {
            testObjectMap.put(entry.getKey(), new TestObject(
                    entry.getValue().getId(), entry.getValue().getName(),
                    List.of(new TestObjectLocator(null, LocatorStrategy.CSS, entry.getValue().getLocators().get(0).getValue(), 1, true, null))
            ));
        }
        TestObjectResolver objResolver = testObjectMap::get;

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            for (int i = 0; i < stepDtos.size(); i++) {
                var sDto = stepDtos.get(i);
                ActionType actionType = ActionType.valueOf(sDto.getAction());
                TestStep tStep = new TestStep(sDto.getId(), sDto.getName(), actionType, sDto.getTargetObjectId(), sDto.getParameters());

                StepExecutionResult r = stepExecutor.executeStep(sessionContext, projectId, tStep, i + 1, 15000, objResolver, null);
                assertThat(r.getStatus()).as("Distributed step " + sDto.getName() + " failed: " + r.getErrorMessage()).isEqualTo(StepExecutionStatus.PASSED);

                // Send progress to control plane
                sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, i + 1, tStep, r);
            }

            // 7. Verify DOM mutations in real browser (Exact-Input Parity with Local Control Plane)
            assertThat(page.locator("#unified-ce-editor").innerText().trim()).isEqualTo("Automated E2E Content");
            assertThat(page.locator("#unified-cb-input").inputValue()).isEqualTo("Enterprise Tier");
            assertThat(page.locator("#unified-native-date").inputValue()).isEqualTo("2026-11-28");
            assertThat(Double.parseDouble(page.locator("#unified-range-input").inputValue())).isEqualTo(80.0);
            assertThat(page.locator("#unified-data-grid tbody tr").first().locator("td.role-cell").innerText().trim()).isEqualTo("Lead Architect");
            assertThat(page.locator("#tree-eng").getAttribute("aria-expanded")).isEqualTo("true");
            assertThat(page.locator("#tree-qa").getAttribute("aria-selected")).isEqualTo("true");

            // 8. Send completion result
            AssignmentCompleteRequestDto compDto = new AssignmentCompleteRequestDto();
            compDto.setExecutionId(executionId);
            compDto.setWorkerIncarnationId(incarnationId);
            compDto.setClaimGeneration(2L);
            compDto.setStatus("PASSED");
            compDto.setStartTime(Instant.now());
            compDto.setEndTime(Instant.now());
            compDto.setDurationMs(450L);
            compDto.setCleanupStatus("CLEAN_EXIT");
            HttpResponse<String> compResp = httpClient.send(HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("X-Worker-Id", workerId)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(compDto)))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertThat(compResp.statusCode()).isEqualTo(200);
        }

        // 9. Verify Control Plane Status
        ExecutionEntity finalExec = executionRepository.findById(executionId).orElseThrow();
        assertThat(finalExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("Stage B7 E2E: Missing Object Repository Reference Fails Gracefully")
    void testMissingObjectRepositoryReferenceFailure() {
        var proj = projectService.createProject(new CreateProjectRequest(
                "E2E_Missing_Obj_" + System.currentTimeMillis(), "Missing object failure test", ProjectType.WEB, null
        ));
        String projectId = proj.getId();
        createdProjectIds.add(projectId);

        String fixtureUrl = "http://127.0.0.1:" + localWebPort + "/fixtures/phase9-all-actions-fixture.html";

        TestCaseResponse createdTestCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Missing_Object_TC",
                "Executes action referencing missing objectId",
                List.of("error-handling"),
                List.of(
                        new TestStepDto("s-0", "Open Page", ActionType.OPEN_URL, null, Map.of("url", fixtureUrl)),
                        new TestStepDto("s-1", "Set Slider Missing Obj", ActionType.SET_SLIDER_VALUE, "non-existent-obj-id", Map.of("value", 50))
                )
        ));

        ExecutionRequest execRequest = new ExecutionRequest();
        execRequest.setHeadless(true);
        execRequest.setTimeoutMs(5000);

        TestCaseValidationException ex = assertThrows(TestCaseValidationException.class, () ->
                executionService.startExecution(projectId, createdTestCase.getId(), execRequest, true));

        assertThat(ex.getMessage()).contains("non-existent-obj-id");
        assertThat(ex.getMessage()).contains("does not exist in the Object Repository");
    }

    @Test
    @DisplayName("Stage B7 E2E: Action Timeout Fails Gracefully Without False Success")
    void testActionTimeoutFailure() {
        var proj = projectService.createProject(new CreateProjectRequest(
                "E2E_Timeout_" + System.currentTimeMillis(), "Timeout failure test", ProjectType.WEB, null
        ));
        String projectId = proj.getId();
        createdProjectIds.add(projectId);

        var ghostObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "ghost_obj", "Non Existent Element", "DIV",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#element-that-never-appears-in-dom", 1, true, false))
        ));

        String fixtureUrl = "http://127.0.0.1:" + localWebPort + "/fixtures/phase9-all-actions-fixture.html";

        TestCaseResponse createdTestCase = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Timeout_TC",
                "Executes action against non-existent element with short timeout",
                List.of("timeout"),
                List.of(
                        new TestStepDto("s-0", "Open Page", ActionType.OPEN_URL, null, Map.of("url", fixtureUrl)),
                        new TestStepDto("s-1", "Click Ghost Element", ActionType.CLICK, ghostObj.getId(), Map.of("timeoutMs", 500))
                )
        ));

        ExecutionRequest execRequest = new ExecutionRequest();
        execRequest.setHeadless(true);
        execRequest.setTimeoutMs(2000);

        ExecutionResponse response = executionService.startExecution(projectId, createdTestCase.getId(), execRequest, true);

        assertNotNull(response);
        assertThat(response.getStatus()).as("Execution must fail on timeout").isEqualTo(ExecutionStatus.FAILED);
        assertThat(response.getStepResults().get(1).getStatus()).isEqualTo(StepExecutionStatus.FAILED);
    }

    @Test
    @DisplayName("Stage B7 E2E: Cross-Browser Control Plane Execution on Firefox & WebKit")
    void testCrossBrowserExecutionViaControlPlane() {
        var proj = projectService.createProject(new CreateProjectRequest(
                "E2E_XB_CP_" + System.currentTimeMillis(), "Cross-browser control plane test", ProjectType.WEB, null
        ));
        String projectId = proj.getId();
        createdProjectIds.add(projectId);

        Map<String, String> objIds = registerPhase9TestObjects(projectId);
        String fixtureUrl = "http://127.0.0.1:" + localWebPort + "/fixtures/phase9-all-actions-fixture.html";

        TestCaseResponse tc = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "XB_ControlPlane_TC",
                "Executes Phase 9 actions on Firefox and WebKit",
                List.of("cross-browser"),
                List.of(
                        new TestStepDto("s-0", "Open Page", ActionType.OPEN_URL, null, Map.of("url", fixtureUrl)),
                        new TestStepDto("s-1", "Set Slider", ActionType.SET_SLIDER_VALUE, objIds.get("SLIDER"), Map.of("value", 60, "tolerance", 0.0)),
                        new TestStepDto("s-2", "Select Combobox", ActionType.SELECT_COMBOBOX_OPTION, objIds.get("COMBOBOX"), Map.of("optionText", "Starter Tier")),
                        new TestStepDto("s-3", "Expand Tree", ActionType.EXPAND_TREE_NODE, objIds.get("TREE"), Map.of("nodePath", "Engineering", "desiredState", "EXPAND"))
                )
        ));

        // Firefox
        ExecutionRequest ffRequest = new ExecutionRequest();
        ffRequest.setHeadless(true);
        ffRequest.setBrowser(BrowserEngine.FIREFOX);
        ffRequest.setTimeoutMs(15000);

        ExecutionResponse ffResponse = executionService.startExecution(projectId, tc.getId(), ffRequest, true);
        assertNotNull(ffResponse);
        assertThat(ffResponse.getBrowser()).isEqualTo(BrowserEngine.FIREFOX);
        assertThat(ffResponse.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        // WebKit
        ExecutionRequest wkRequest = new ExecutionRequest();
        wkRequest.setHeadless(true);
        wkRequest.setBrowser(BrowserEngine.WEBKIT);
        wkRequest.setTimeoutMs(15000);

        ExecutionResponse wkResponse = executionService.startExecution(projectId, tc.getId(), wkRequest, true);
        assertNotNull(wkResponse);
        assertThat(wkResponse.getBrowser()).isEqualTo(BrowserEngine.WEBKIT);
        assertThat(wkResponse.getStatus()).isEqualTo(ExecutionStatus.PASSED);
    }

    // Helper utilities
    private String registerWorker(String baseUrl, String workerId, String incarnationId) throws Exception {
        Map<String, Object> regPayload = new HashMap<>();
        regPayload.put("workerId", workerId);
        regPayload.put("workerIncarnationId", incarnationId);
        regPayload.put("hostname", workerId + ".grid.local");
        regPayload.put("os", "DARWIN");
        regPayload.put("osVersion", "26.0.0");
        regPayload.put("architecture", "x86_64");
        regPayload.put("cpuCores", 4);
        regPayload.put("memoryMb", 8192);
        regPayload.put("maxConcurrency", 2);
        regPayload.put("labels", List.of("remote-playwright"));
        regPayload.put("capabilities", List.of(
                Map.of(
                        "browserEngine", "CHROMIUM",
                        "browserChannel", "chromium",
                        "browserVersion", "130.0.6723.58",
                        "playwrightRevision", "1140",
                        "supportsHeadless", true,
                        "supportsHeaded", false
                )
        ));

        HttpRequest regRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/register"))
                .header("Authorization", "Bearer " + BOOTSTRAP_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(regPayload)))
                .build();
        HttpResponse<String> response = httpClient.send(regRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isIn(200, 201);
        WorkerRegistrationResponseDto resp = objectMapper.readValue(response.body(), WorkerRegistrationResponseDto.class);
        return resp.getSessionToken();
    }

    private ExecutionAssignmentPackage.TestObjectPayloadDto createObjectDto(String id, String name, String cssSelector) {
        ExecutionAssignmentPackage.TestObjectPayloadDto dto = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        dto.setId(id);
        dto.setName(name);
        dto.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", cssSelector, 1, true, null)));
        return dto;
    }

    private ExecutionAssignmentPackage.TestStepPayloadDto createStepDto(String id, String name, String action, String targetObjectId, Map<String, Object> params) {
        ExecutionAssignmentPackage.TestStepPayloadDto dto = new ExecutionAssignmentPackage.TestStepPayloadDto();
        dto.setId(id);
        dto.setName(name);
        dto.setAction(action);
        dto.setTargetObjectId(targetObjectId);
        dto.setParameters(params);
        return dto;
    }

    private void sendProgress(String baseUrl, String workerId, String sessionToken, String assignmentId,
                              String executionId, String incarnationId, int stepIdx, TestStep step,
                              StepExecutionResult result) throws Exception {
        AssignmentProgressRequestDto progReq = new AssignmentProgressRequestDto();
        progReq.setExecutionId(executionId);
        progReq.setWorkerIncarnationId(incarnationId);
        progReq.setClaimGeneration(2L);
        progReq.setStepIndex(stepIdx);
        progReq.setStepId(step.getId());
        progReq.setStepName(step.getName());
        progReq.setAction(step.getAction().name());
        progReq.setStatus(result.getStatus().name());
        progReq.setDurationMs(result.getDurationMs());
        progReq.setResolvedObjectId(result.getResolvedObjectId());
        progReq.setResolvedObjectName(result.getResolvedObjectName());
        if (result.getMatchedLocatorStrategy() != null) {
            progReq.setMatchedLocatorStrategy(result.getMatchedLocatorStrategy().name());
            progReq.setMatchedLocatorValue(result.getMatchedLocatorValue());
        }

        HttpRequest progHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/progress"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(progReq)))
                .build();
        httpClient.send(progHttpReq, HttpResponse.BodyHandlers.ofString());
    }
}
