package com.openautomate.service.execution;

import com.openautomate.dto.*;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.recorder.AddRecorderAssertionRequest;
import com.openautomate.dto.recorder.SaveRecordedTestCaseRequest;
import com.openautomate.dto.recorder.StartRecorderSessionRequest;
import com.openautomate.dto.recorder.WebRecorderSessionResponse;
import com.openautomate.dto.spy.SaveInspectedObjectRequest;
import com.openautomate.dto.spy.SelectElementRequest;
import com.openautomate.dto.spy.StartWebSpySessionRequest;
import com.openautomate.dto.spy.WebSpySessionResponse;
import com.openautomate.model.*;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.execution.*;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.recorder.WebRecorderSessionStatus;
import com.openautomate.model.spy.WebSpySessionStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.recorder.WebRecorderSessionService;
import com.openautomate.service.spy.WebSpySessionService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 11 — End-to-End Multi-Browser Regression Integration Test Suite.
 *
 * Validates the complete 14-step browser interaction workflow across:
 * - Chromium
 * - Firefox
 * - WebKit
 *
 * Sequence verified:
 * 1. Create or open an OpenAutomate project.
 * 2. Launch browser and establish appropriate browser session.
 * 3. Use Spy functionality to identify and capture elements.
 * 4. Add captured elements to the Object Repository.
 * 5. Record browser interactions using the Recorder.
 * 6. Open the recorded test case in the editor.
 * 7. Edit the recorded steps.
 * 8. Save the test case.
 * 9. Reload the project or test case.
 * 10. Verify that the saved test case and its steps are restored correctly.
 * 11. Configure and execute the test case with the applicable dataset.
 * 12. Verify execution results.
 * 13. Review generated reports.
 * 14. Verify availability and correctness of traces, screenshots, videos, and logs.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true",
        "openautomate.redis.enabled=false"
})
class Phase11EndToEndMultiBrowserRegressionIntegrationTest {

    private static final byte[] WEBM_MAGIC_BYTES = new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3};

    private static HttpServer localServer;
    private static int localServerPort;

    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();
    private final List<String> activeSpySessionIds = new CopyOnWriteArrayList<>();
    private final List<String> activeRecorderSessionIds = new CopyOnWriteArrayList<>();

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private WebSpySessionService spySessionService;

    @Autowired
    private WebRecorderSessionService recorderSessionService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private ExecutionReportFilesystemService reportFilesystemService;

    @Autowired
    private DatasetJpaRepository datasetRepository;

    @Autowired
    private DatasetExecutionSnapshotJpaRepository snapshotRepository;

    @Autowired
    private ExecutionJpaRepository executionJpaRepository;

    @Autowired
    private ExecutionArtifactJpaRepository artifactRepository;

    @Autowired
    private StepExecutionResultJpaRepository stepResultRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UserEntity testUser;

    @BeforeAll
    static void startLocalServer() throws IOException {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        // Playground for Spy, Recorder, and Execution
        localServer.createContext("/e2e-playground", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String html = """
                        <!DOCTYPE html>
                        <html>
                        <head><title>Phase 11 E2E Playground</title></head>
                        <body>
                          <h1 id="header-title">E2E Regression Portal</h1>
                          <div id="status-badge">READY</div>
                          
                          <div class="form-section">
                            <label for="username-input">Username</label>
                            <input type="text" id="username-input" name="username" data-testid="username-field" placeholder="Enter username..." />
                            
                            <label for="role-select">Role</label>
                            <select id="role-select" data-testid="role-dropdown">
                              <option value="admin">Administrator</option>
                              <option value="developer">Developer</option>
                              <option value="tester">QA Engineer</option>
                            </select>
                            
                            <button id="btn-process" data-testid="process-btn" onclick="processAction()">Process</button>
                          </div>
                          
                          <div id="output-panel">none</div>
                          
                          <script>
                            function processAction() {
                              const user = document.getElementById('username-input').value;
                              const role = document.getElementById('role-select').value;
                              document.getElementById('status-badge').innerText = 'PROCESSED';
                              document.getElementById('output-panel').innerText = 'User: ' + user + ' [' + role + ']';
                              console.log('Action processed for: ' + user);
                            }
                          </script>
                        </body>
                        </html>
                        """;
                byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });

        // Mockable JSON API for Phase 10 network mocking integration
        localServer.createContext("/api/v1/user-info", exchange -> {
            String json = "{\"source\": \"real-server\", \"status\": \"online\"}";
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localServer.start();
        localServerPort = localServer.getAddress().getPort();
    }

    @AfterAll
    static void stopLocalServer() {
        if (localServer != null) {
            localServer.stop(0);
        }
    }

    @BeforeEach
    void setUpSecurityContext() {
        if (!userRepository.existsByEmailIgnoreCase("phase11-runner@openautomate.test")) {
            testUser = new UserEntity("phase11-runner@openautomate.test", "hash", "Phase 11 Runner");
            testUser = userRepository.saveAndFlush(testUser);
        } else {
            testUser = userRepository.findByEmailIgnoreCase("phase11-runner@openautomate.test").get();
        }

        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(
                        testUser.getEmail(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"), new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @AfterEach
    void cleanUp() {
        for (String sessionId : activeSpySessionIds) {
            for (String projectId : createdProjectIds) {
                try {
                    spySessionService.closeSession(projectId, sessionId);
                } catch (Exception ignored) {
                }
            }
        }
        activeSpySessionIds.clear();

        for (String sessionId : activeRecorderSessionIds) {
            for (String projectId : createdProjectIds) {
                try {
                    recorderSessionService.discardSession(projectId, sessionId);
                } catch (Exception ignored) {
                }
            }
        }
        activeRecorderSessionIds.clear();

        for (String id : createdProjectIds) {
            try {
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM dataset_execution_snapshots WHERE project_id = ?", id);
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

    private String calculateSha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private String getPlaygroundUrl() {
        return "http://127.0.0.1:" + localServerPort + "/e2e-playground";
    }

    // =========================================================================
    // Core Workflow Execution Engine across Supported Browsers
    // =========================================================================

    private void executeComplete14StepWorkflow(BrowserEngine engine) throws Exception {
        String testRunId = engine.name().toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8);
        String playgroundUrl = getPlaygroundUrl();

        // ---------------------------------------------------------------------
        // Step 1: Create or open an OpenAutomate project
        // ---------------------------------------------------------------------
        ProjectSummaryResponse projectDto = projectService.createProject(new CreateProjectRequest(
                "E2E_Project_" + testRunId,
                "End-to-End Multi-Browser Regression Project for " + engine.name(),
                ProjectType.WEB,
                null
        ));
        String projectId = projectDto.getId();
        createdProjectIds.add(projectId);
        assertThat(projectId).isNotBlank();
        Path projectPath = Path.of(projectRegistryService.findById(projectId).orElseThrow().getPath());

        // ---------------------------------------------------------------------
        // Step 2: Launch browser and establish appropriate browser session (Web Spy)
        // ---------------------------------------------------------------------
        WebSpySessionResponse spySession = spySessionService.startSession(
                projectId,
                new StartWebSpySessionRequest(playgroundUrl, true)
        );
        String spySessionId = spySession.getSessionId();
        activeSpySessionIds.add(spySessionId);
        assertThat(spySession.getStatus()).isEqualTo(WebSpySessionStatus.ACTIVE);
        assertThat(spySession.getPageTitle()).isEqualTo("Phase 11 E2E Playground");

        // ---------------------------------------------------------------------
        // Step 3: Use Spy functionality to identify and capture elements
        // ---------------------------------------------------------------------
        WebSpySessionResponse elementSelected = spySessionService.selectElement(
                projectId,
                spySessionId,
                new SelectElementRequest("button#btn-process")
        );
        assertThat(elementSelected.getStatus()).isEqualTo(WebSpySessionStatus.ELEMENT_SELECTED);
        assertThat(elementSelected.getSelectedElement()).isNotNull();
        assertThat(elementSelected.getSelectedElement().getTagName()).isEqualTo("button");

        // ---------------------------------------------------------------------
        // Step 4: Add captured elements to the Object Repository
        // ---------------------------------------------------------------------
        List<TestObjectLocatorDto> locators = List.of(
                new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "process-btn", 1, true, false),
                new TestObjectLocatorDto(null, LocatorStrategy.CSS, "button#btn-process", 2, true, false)
        );
        TestObjectResponse savedButtonObj = spySessionService.saveInspectedObject(
                projectId,
                spySessionId,
                new SaveInspectedObjectRequest("process_button_" + testRunId, "Process Action Button", "BUTTON", locators)
        );
        assertThat(savedButtonObj.getId()).isNotBlank();
        spySessionService.closeSession(projectId, spySessionId);
        activeSpySessionIds.remove(spySessionId);

        // Also create input and output test objects in the repository
        TestObjectResponse usernameObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "username_input_" + testRunId,
                "Username Input Field",
                "INPUT",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "username-field", 1, true, false),
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, "input#username-input", 2, true, false)
                )
        ));
        TestObjectResponse outputPanelObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "output_panel_" + testRunId,
                "Output Panel",
                "DIV",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#output-panel", 1, true, false))
        ));
        TestObjectResponse statusBadgeObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "status_badge_" + testRunId,
                "Status Badge",
                "DIV",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#status-badge", 1, true, false))
        ));

        // ---------------------------------------------------------------------
        // Step 5: Record browser interactions using the Recorder
        // ---------------------------------------------------------------------
        WebRecorderSessionResponse recSession = recorderSessionService.startSession(
                projectId,
                new StartRecorderSessionRequest(playgroundUrl, true)
        );
        String recSessionId = recSession.getSessionId();
        activeRecorderSessionIds.add(recSessionId);
        assertThat(recSession.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);

        recorderSessionService.navigate(projectId, recSessionId, playgroundUrl);
        recorderSessionService.addAssertion(
                projectId,
                recSessionId,
                new AddRecorderAssertionRequest(
                        ActionType.VERIFY_ELEMENT_VISIBLE,
                        null,
                        null
                )
        );

        // ---------------------------------------------------------------------
        // Step 6: Open the recorded test case in the editor (Save as Test Case)
        // ---------------------------------------------------------------------
        TestCaseResponse savedRecordedTc = recorderSessionService.saveAsTestCase(
                projectId,
                recSessionId,
                new SaveRecordedTestCaseRequest(
                        "Recorded_Test_" + testRunId,
                        "Test recorded via Web Recorder for " + engine.name(),
                        List.of("regression", "recorder", engine.name().toLowerCase())
                )
        );
        String testCaseId = savedRecordedTc.getId();
        activeRecorderSessionIds.remove(recSessionId);
        assertThat(testCaseId).isNotBlank();

        // ---------------------------------------------------------------------
        // Step 7: Edit the recorded steps (Add parameterization & assertions)
        // ---------------------------------------------------------------------
        List<TestNode> editedSteps = List.of(
                new ActionNode("s-1", "Navigate to playground", ActionType.OPEN_URL, null, Map.of("url", playgroundUrl)),
                new ActionNode("s-2", "Verify input visible", ActionType.VERIFY_ELEMENT_VISIBLE, usernameObj.getId(), Map.of()),
                new ActionNode("s-3", "Enter username from dataset", ActionType.SET_TEXT, usernameObj.getId(), Map.of("text", "${data_user}")),
                new ActionNode("s-4", "Click process button", ActionType.CLICK, savedButtonObj.getId(), Map.of()),
                new ActionNode("s-5", "Verify status badge changed", ActionType.VERIFY_TEXT, statusBadgeObj.getId(), Map.of("expectedText", "PROCESSED", "comparisonMode", "EQUALS")),
                new ActionNode("s-6", "Verify output panel contains user", ActionType.VERIFY_TEXT, outputPanelObj.getId(), Map.of("expectedText", "${data_user}", "comparisonMode", "CONTAINS"))
        );

        // ---------------------------------------------------------------------
        // Step 8: Save the test case (Attach dataset configuration)
        // ---------------------------------------------------------------------
        Path dataDir = projectPath.resolve("data");
        Files.createDirectories(dataDir);
        String csvFilename = "dataset_" + testRunId + ".csv";
        Path csvFile = dataDir.resolve(csvFilename);
        String csvContent = "username,role\nAlice_E2E,QA_Lead\nBob_E2E,Developer\n";
        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);
        Files.writeString(csvFile, csvContent, StandardCharsets.UTF_8);
        String csvSha256 = calculateSha256(csvBytes);

        DatasetEntity dataset = new DatasetEntity();
        dataset.setId(UUID.randomUUID().toString());
        dataset.setProjectId(projectId);
        dataset.setName("Dataset " + testRunId);
        dataset.setOriginalFilename("dataset.csv");
        dataset.setStoragePath("data/" + csvFilename);
        dataset.setFormat("CSV");
        dataset.setSha256Hash(csvSha256);
        dataset.setRowCount(2);
        dataset.setColumnCount(2);
        dataset.setSizeBytes((long) csvBytes.length);
        dataset.setVersion(1);
        dataset.setCreatedByUserId(testUser.getId());
        datasetRepository.saveAndFlush(dataset);

        DataProviderConfig dpConfig = new DataProviderConfig(dataset.getId());
        dpConfig.setIterationFailurePolicy(DataProviderConfig.IterationFailurePolicy.CONTINUE_ON_FAILURE);
        dpConfig.setMappingOverrides(Map.of("data_user", "username"));

        UpdateTestCaseRequest updateReq = new UpdateTestCaseRequest(
                "Edited_Test_" + testRunId,
                "Edited and parameterized test case for " + engine.name(),
                List.of("regression", "edited", engine.name().toLowerCase()),
                editedSteps
        );
        updateReq.setDataProvider(dpConfig);
        TestCaseResponse updatedTc = testCaseService.updateTestCase(projectId, testCaseId, updateReq);
        assertThat(updatedTc.getName()).isEqualTo("Edited_Test_" + testRunId);

        // ---------------------------------------------------------------------
        // Step 9 & 10: Reload project/testcase and verify restoration fidelity
        // ---------------------------------------------------------------------
        ProjectDetailsResponse reloadedProject = projectService.getProjectDetails(projectId);
        assertThat(reloadedProject.getName()).isEqualTo("E2E_Project_" + testRunId);

        TestCaseResponse reloadedTc = testCaseService.getTestCase(projectId, testCaseId);
        assertThat(reloadedTc.getName()).isEqualTo("Edited_Test_" + testRunId);
        assertThat(reloadedTc.getNodes()).hasSize(6);
        assertThat(((ActionNode) reloadedTc.getNodes().get(2)).getAction()).isEqualTo(ActionType.SET_TEXT);
        assertThat(((ActionNode) reloadedTc.getNodes().get(2)).getObjectId()).isEqualTo(usernameObj.getId());
        assertThat(reloadedTc.getDataProvider()).isNotNull();
        assertThat(reloadedTc.getDataProvider().getDatasetId()).isEqualTo(dataset.getId());

        // ---------------------------------------------------------------------
        // Step 11: Configure and execute test case with dataset across specified engine
        // ---------------------------------------------------------------------
        ExecutionRequest execRequest = new ExecutionRequest(true, 15000, 0);
        execRequest.setBrowser(engine);
        execRequest.setRecordVideo(true);
        execRequest.setCaptureConsoleLogs(true);
        execRequest.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse execResponse = executionService.startExecution(
                projectId,
                testCaseId,
                execRequest,
                true // Synchronous
        );

        // ---------------------------------------------------------------------
        // Step 12: Verify execution results
        // ---------------------------------------------------------------------
        assertThat(execResponse).isNotNull();
        assertThat(execResponse.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(execResponse.getTotalIterations()).isEqualTo(2);

        String parentExecutionId = execResponse.getExecutionId();
        var childExecutions = executionJpaRepository.findByParentExecutionId(parentExecutionId);
        assertThat(childExecutions).hasSize(2);
        for (var child : childExecutions) {
            assertThat(child.getStatus()).isEqualTo(ExecutionStatus.PASSED);

            var stepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(child.getId());
            assertThat(stepResults).hasSize(6);
            assertThat(stepResults).allMatch(sr -> sr.getStatus() == StepExecutionStatus.PASSED);
        }

        // ---------------------------------------------------------------------
        // Step 13: Review generated reports
        // ---------------------------------------------------------------------
        ExecutionResult filesystemReport = reportFilesystemService.getExecution(projectPath, projectId, parentExecutionId);
        assertThat(filesystemReport).isNotNull();
        assertThat(filesystemReport.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(filesystemReport.getTotalIterations()).isEqualTo(2);

        // ---------------------------------------------------------------------
        // Step 14: Verify availability and correctness of artifacts
        // ---------------------------------------------------------------------
        for (var child : childExecutions) {
            List<ExecutionArtifactEntity> childArtifacts = artifactRepository.findByExecutionId(child.getId());
            assertThat(childArtifacts).isNotEmpty();

            boolean hasReport = childArtifacts.stream().anyMatch(a ->
                    "REPORT_JSON".equals(a.getArtifactType()) || "REPORT_HTML".equals(a.getArtifactType()));
            assertThat(hasReport).as("Child iteration on %s must produce report artifacts", engine.name()).isTrue();
        }

        // Direct execution on this engine verifying video, trace, and report artifacts
        TestCaseResponse directTc = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Direct_Artifact_Test_" + testRunId,
                "Direct execution for video and trace verification on " + engine.name(),
                List.of("artifact", "direct"),
                List.of(
                        new ActionNode("d-1", "Navigate to playground", ActionType.OPEN_URL, null, Map.of("url", playgroundUrl)),
                        new ActionNode("d-2", "Click process button", ActionType.CLICK, savedButtonObj.getId(), Map.of()),
                        new ActionNode("d-3", "Verify status badge", ActionType.VERIFY_TEXT, statusBadgeObj.getId(), Map.of("expectedText", "PROCESSED", "comparisonMode", "EQUALS"))
                )
        ));

        ExecutionRequest directReq = new ExecutionRequest(true, 15000, 0);
        directReq.setBrowser(engine);
        directReq.setRecordVideo(true);
        directReq.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse directResp = executionService.startExecution(
                projectId,
                directTc.getId(),
                directReq,
                true
        );
        assertThat(directResp.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<ExecutionArtifactEntity> directArtifacts = artifactRepository.findByExecutionId(directResp.getExecutionId());
        assertThat(directArtifacts).isNotEmpty();

        boolean hasDirectVideo = directArtifacts.stream().anyMatch(a ->
                "VIDEO".equals(a.getArtifactType()) && a.getFileSizeBytes() > 0 && a.getSha256Hash() != null);
        assertThat(hasDirectVideo).as("Direct execution on %s must produce valid video artifact", engine.name()).isTrue();

        boolean hasDirectTrace = directArtifacts.stream().anyMatch(a ->
                "TRACE".equals(a.getArtifactType()) && a.getFileSizeBytes() > 0 && a.getSha256Hash() != null);
        assertThat(hasDirectTrace).as("Direct execution on %s must produce valid trace artifact", engine.name()).isTrue();

        boolean hasDirectReport = directArtifacts.stream().anyMatch(a ->
                "REPORT_HTML".equals(a.getArtifactType()) || "REPORT_JSON".equals(a.getArtifactType()));
        assertThat(hasDirectReport).as("Direct execution on %s must produce report artifacts", engine.name()).isTrue();
    }

    // =========================================================================
    // Test 1: Complete E2E Workflow on Chromium
    // =========================================================================

    @Test
    @DisplayName("Phase 11 E2E Workflow 1: Complete 14-step workflow on Chromium")
    void testEndToEndWorkflow_Chromium() throws Exception {
        executeComplete14StepWorkflow(BrowserEngine.CHROMIUM);
    }

    // =========================================================================
    // Test 2: Complete E2E Workflow on Firefox
    // =========================================================================

    @Test
    @DisplayName("Phase 11 E2E Workflow 2: Complete 14-step workflow on Firefox")
    void testEndToEndWorkflow_Firefox() throws Exception {
        executeComplete14StepWorkflow(BrowserEngine.FIREFOX);
    }

    // =========================================================================
    // Test 3: Complete E2E Workflow on WebKit
    // =========================================================================

    @Test
    @DisplayName("Phase 11 E2E Workflow 3: Complete 14-step workflow on WebKit")
    void testEndToEndWorkflow_WebKit() throws Exception {
        executeComplete14StepWorkflow(BrowserEngine.WEBKIT);
    }

    // =========================================================================
    // Test 4: Cross-Browser Diagnosability & Failure Reporting
    // =========================================================================

    @Test
    @DisplayName("Phase 11 Cross-Browser Diagnosability: Reproducible failure reporting across Chromium, Firefox, WebKit")
    void testCrossBrowserDiagnosabilityAndErrorReporting() throws Exception {
        BrowserEngine[] engines = new BrowserEngine[]{BrowserEngine.CHROMIUM, BrowserEngine.FIREFOX, BrowserEngine.WEBKIT};

        for (BrowserEngine engine : engines) {
            String testId = "fail-" + engine.name().toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 6);
            ProjectSummaryResponse proj = projectService.createProject(new CreateProjectRequest(
                    "Diag_Proj_" + testId, "Testing failure reporting on " + engine.name(), ProjectType.WEB, null
            ));
            String projectId = proj.getId();
            createdProjectIds.add(projectId);

            TestObjectResponse statusObj = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                    "status_badge_" + testId, "Status Badge", "DIV",
                    List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#status-badge", 1, true, false))
            ));

            // Test case with intentional assertion failure
            TestCaseResponse tc = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                    "Assertion_Fail_Test_" + testId,
                    "Intentional assertion failure on " + engine.name(),
                    List.of("diagnosability"),
                    List.of(
                            new ActionNode("s1", "Open playground", ActionType.OPEN_URL, null, Map.of("url", getPlaygroundUrl())),
                            new ActionNode("s2", "Assert impossible text", ActionType.VERIFY_TEXT, statusObj.getId(),
                                    Map.of("expectedText", "NON_EXISTENT_VALUE", "comparisonMode", "EQUALS"))
                    )
            ));

            ExecutionRequest req = new ExecutionRequest(true, 10000, 0);
            req.setBrowser(engine);
            req.setScreenshotOnFailure(true);

            ExecutionResponse resp = executionService.startExecution(projectId, tc.getId(), req, true);
            assertThat(resp.getStatus()).isEqualTo(ExecutionStatus.FAILED);

            // Verify failed step diagnostics
            var stepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(resp.getExecutionId());
            assertThat(stepResults).hasSize(2);
            assertThat(stepResults.get(0).getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(stepResults.get(1).getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(stepResults.get(1).getDiagnostic()).contains("NON_EXISTENT_VALUE");

            // Verify failure screenshot was captured and registered
            List<ExecutionArtifactEntity> artifacts = artifactRepository.findByExecutionId(resp.getExecutionId());
            boolean hasFailureScreenshot = artifacts.stream().anyMatch(a ->
                    "STEP_FAILURE".equals(a.getArtifactType()) || (a.getFilename() != null && a.getFilename().contains("failure")));
            assertThat(hasFailureScreenshot).as("Failure screenshot must be captured on %s", engine.name()).isTrue();
        }
    }

    // =========================================================================
    // Test 5: Phase 10 & Multi-Action Interaction Regression
    // =========================================================================

    @Test
    @DisplayName("Phase 11 Legacy Regression: Phase 10 network mock & permissions workflow across Chromium, Firefox, WebKit")
    void testPhase10AndLegacyCapabilitiesRegression() throws Exception {
        BrowserEngine[] engines = new BrowserEngine[]{BrowserEngine.CHROMIUM, BrowserEngine.FIREFOX, BrowserEngine.WEBKIT};

        for (BrowserEngine engine : engines) {
            String testId = "legacy-" + engine.name().toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 6);
            ProjectSummaryResponse proj = projectService.createProject(new CreateProjectRequest(
                    "Legacy_Proj_" + testId, "Testing Phase 10 regression on " + engine.name(), ProjectType.WEB, null
            ));
            String projectId = proj.getId();
            createdProjectIds.add(projectId);

            List<TestNode> steps = new ArrayList<>();
            steps.add(new ActionNode("s1", "Mock API endpoint", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                    "urlPattern", "**/api/v1/user-info",
                    "httpMethod", "GET",
                    "statusCode", 200,
                    "contentType", "application/json",
                    "responseBody", "{\"mocked\": true, \"engine\": \"" + engine.name() + "\"}"
            )));
            steps.add(new ActionNode("s2", "Grant permissions", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation")
            )));
            steps.add(new ActionNode("s3", "Navigate to playground", ActionType.OPEN_URL, null, Map.of("url", getPlaygroundUrl())));
            steps.add(new ActionNode("s4", "Clear network mocks", ActionType.CLEAR_NETWORK_MOCKS, null, Map.of()));

            TestCaseResponse tc = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                    "Phase10_Legacy_Test_" + testId,
                    "Verifies Phase 10 capabilities on " + engine.name(),
                    List.of("phase10", "regression"),
                    steps
            ));

            ExecutionRequest req = new ExecutionRequest(true, 12000, 0);
            req.setBrowser(engine);
            req.setRecordVideo(true);
            req.setCaptureConsoleLogs(true);

            ExecutionResponse resp = executionService.startExecution(projectId, tc.getId(), req, true);
            assertThat(resp.getStatus()).isEqualTo(ExecutionStatus.PASSED);

            var stepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(resp.getExecutionId());
            assertThat(stepResults).hasSize(4);
            assertThat(stepResults).allMatch(sr -> sr.getStatus() == StepExecutionStatus.PASSED);
        }
    }
}
