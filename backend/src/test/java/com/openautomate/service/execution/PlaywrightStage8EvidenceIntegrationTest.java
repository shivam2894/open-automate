package com.openautomate.service.execution;

import com.openautomate.dto.*;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.CreateTestSuiteRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.dto.suite.TestSuiteResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.ScreenshotPhase;
import com.openautomate.model.execution.TraceCaptureStatus;
import com.openautomate.model.execution.TraceRecordingMode;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.service.*;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true"
})
@org.springframework.security.test.context.support.WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
class PlaywrightStage8EvidenceIntegrationTest {

    private static HttpServer localServer;
    private static int localServerPort;

    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private TestSuiteService testSuiteService;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private SuiteExecutionService suiteExecutionService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @org.junit.jupiter.api.BeforeEach
    void setUpAdminUser() {
        if (!userRepository.existsByEmailIgnoreCase("admin@openautomate.local")) {
            com.openautomate.repository.entity.UserEntity admin = new com.openautomate.repository.entity.UserEntity(
                    "admin@openautomate.local", "hash", "Admin User");
            admin.addRole(com.openautomate.model.auth.PlatformRole.ROLE_ADMIN);
            admin.addRole(com.openautomate.model.auth.PlatformRole.ROLE_USER);
            userRepository.saveAndFlush(admin);
        }
    }

    @org.junit.jupiter.api.AfterEach
    void cleanUpTestProjects() {
        for (String id : createdProjectIds) {
            try {
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM suite_test_case_executions WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM suite_executions WHERE project_id = ?", id);
                projectService.unregisterProject(id);
            } catch (Exception ignored) {
            }
        }
        createdProjectIds.clear();
    }

    @BeforeAll
    static void startLocalServer() throws IOException {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localServer.createContext("/page", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String html = """
                        <!DOCTYPE html>
                        <html>
                        <head><title>Evidence Sandbox</title></head>
                        <body>
                          <h1>Stage 8 Evidence Playground</h1>
                          <input type="text" id="username" placeholder="Enter username" />
                          <button id="btn-submit">Submit</button>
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
        localServer.start();
        localServerPort = localServer.getAddress().getPort();
    }

    @AfterAll
    static void stopLocalServer() {
        if (localServer != null) {
            localServer.stop(0);
        }
    }

    private String getTestUrl() {
        return "http://127.0.0.1:" + localServerPort + "/page";
    }

    @Test
    @DisplayName("Captures failure screenshot and saves Playwright trace when execution fails")
    void testFailureScreenshotAndTraceCapturedWhenStepFails() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest("Stage8_Test_" + System.nanoTime(), "Evidence Project", ProjectType.WEB, null));
        createdProjectIds.add(project.getId());
        Path projectPath = Paths.get(project.getPath());

        // Object that exists
        objectRepositoryService.createObject(project.getId(), new CreateTestObjectRequest(
                "obj-btn", "Submit Button", "btn", List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#btn-submit", 1, true, false))
        ));

        // Object that exists in repo but has non-matching locator to trigger runtime failure
        TestObjectResponse missingObj = objectRepositoryService.createObject(project.getId(), new CreateTestObjectRequest(
                "obj-nonexistent", "Missing Element", "missing", List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#non-existent-button", 1, true, false))
        ));

        // Test Case: step 1 navigates, step 2 clicks missing element
        TestCaseResponse tc = testCaseService.createTestCase(project.getId(), new CreateTestCaseRequest(
                "Failing Evidence Test", "Should fail and capture artifacts", List.of("evidence"), List.of(
                new ActionNode("s-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", getTestUrl())),
                new ActionNode("s-2", "Click Non-Existent", ActionType.CLICK, missingObj.getId(), Map.of())
        )));

        ExecutionRequest request = new ExecutionRequest();
        request.setHeadless(true);
        request.setTimeoutMs(2000);
        request.setScreenshotOnFailure(true);
        request.setTraceMode(TraceRecordingMode.ON_FAILURE);

        ExecutionResponse response = executionService.startExecution(project.getId(), tc.getId(), request, true);

        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(response.getScreenshots()).isNotEmpty();

        // Verify failure screenshot artifact metadata and file on disk
        var screenshot = response.getScreenshots().get(0);
        assertThat(screenshot.getPhase()).isEqualTo(ScreenshotPhase.FAILURE);
        assertThat(screenshot.getStepIndex()).isEqualTo(2);

        Path screenshotFile = projectPath.resolve("reports/executions/" + response.getExecutionId() + "/" + screenshot.getStorageKey());
        assertThat(Files.exists(screenshotFile)).isTrue();
        assertThat(Files.size(screenshotFile)).isGreaterThan(0L);

        // Verify Playwright trace artifact metadata and file on disk
        assertThat(response.getTraceArtifact()).isNotNull();
        assertThat(response.getTraceArtifact().getStatus()).isEqualTo(TraceCaptureStatus.RECORDED);

        Path traceFile = projectPath.resolve("reports/executions/" + response.getExecutionId() + "/traces/trace.zip");
        assertThat(Files.exists(traceFile)).isTrue();
        assertThat(Files.size(traceFile)).isGreaterThan(0L);

        // Verify HTML and JSON reports persisted on disk
        Path reportYaml = projectPath.resolve("reports/executions/" + response.getExecutionId() + "/report.yaml");
        Path reportJson = projectPath.resolve("reports/executions/" + response.getExecutionId() + "/report.json");
        Path reportHtml = projectPath.resolve("reports/executions/" + response.getExecutionId() + "/report.html");

        assertThat(Files.exists(reportYaml)).isTrue();
        assertThat(Files.exists(reportJson)).isTrue();
        assertThat(Files.exists(reportHtml)).isTrue();

        byte[] diskBytes = Files.readAllBytes(screenshotFile);
        // Verify valid PNG magic header on disk
        assertThat(diskBytes.length).isGreaterThan(8);
        assertThat(diskBytes[0]).isEqualTo((byte) 0x89);
        assertThat(diskBytes[1]).isEqualTo((byte) 'P');
        assertThat(diskBytes[2]).isEqualTo((byte) 'N');
        assertThat(diskBytes[3]).isEqualTo((byte) 'G');

        // Verify retrieval via HTTP endpoint: /artifacts/screenshots/{filename}
        mockMvc.perform(get("/api/v1/projects/" + project.getId() + "/executions/" + response.getExecutionId() + "/artifacts/screenshots/" + screenshot.getFilename()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "inline; filename=\"" + screenshot.getFilename() + "\""))
                .andExpect(content().contentType(org.springframework.http.MediaType.IMAGE_PNG))
                .andExpect(content().bytes(diskBytes));

        // Verify retrieval via HTTP endpoint: /screenshots/{filename} (used by report.html relative link)
        mockMvc.perform(get("/api/v1/projects/" + project.getId() + "/executions/" + response.getExecutionId() + "/screenshots/" + screenshot.getFilename()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "inline; filename=\"" + screenshot.getFilename() + "\""))
                .andExpect(content().contentType(org.springframework.http.MediaType.IMAGE_PNG))
                .andExpect(content().bytes(diskBytes));
    }

    @Test
    @DisplayName("Discards Playwright trace when execution passes in ON_FAILURE mode")
    void testTraceDiscardedWhenExecutionPassesInOnFailureMode() {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest("Stage8_PassDiscard_" + System.nanoTime(), "Pass Discard Project", ProjectType.WEB, null));
        createdProjectIds.add(project.getId());
        Path projectPath = Paths.get(project.getPath());

        TestCaseResponse tc = testCaseService.createTestCase(project.getId(), new CreateTestCaseRequest(
                "Passing Test", "Desc", List.of(), List.of(
                new ActionNode("s-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", getTestUrl()))
        )));

        ExecutionRequest request = new ExecutionRequest();
        request.setHeadless(true);
        request.setTimeoutMs(3000);
        request.setTraceMode(TraceRecordingMode.ON_FAILURE);

        ExecutionResponse response = executionService.startExecution(project.getId(), tc.getId(), request, true);

        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(response.getTraceArtifact()).isNotNull();
        assertThat(response.getTraceArtifact().getStatus()).isEqualTo(TraceCaptureStatus.DISCARDED);

        Path traceFile = projectPath.resolve("reports/executions/" + response.getExecutionId() + "/traces/trace.zip");
        assertThat(Files.exists(traceFile)).isFalse();
    }

    @Test
    @DisplayName("Records Playwright trace when execution passes in ALL mode")
    void testTraceRecordedWhenExecutionPassesInAllMode() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest("Stage8_PassAll_" + System.nanoTime(), "Pass All Project", ProjectType.WEB, null));
        createdProjectIds.add(project.getId());
        Path projectPath = Paths.get(project.getPath());

        TestCaseResponse tc = testCaseService.createTestCase(project.getId(), new CreateTestCaseRequest(
                "Passing All Trace Test", "Desc", List.of(), List.of(
                new ActionNode("s-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", getTestUrl()))
        )));

        ExecutionRequest request = new ExecutionRequest();
        request.setHeadless(true);
        request.setTimeoutMs(3000);
        request.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse response = executionService.startExecution(project.getId(), tc.getId(), request, true);

        assertThat(response.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(response.getTraceArtifact()).isNotNull();
        assertThat(response.getTraceArtifact().getStatus()).isEqualTo(TraceCaptureStatus.RECORDED);

        Path traceFile = projectPath.resolve("reports/executions/" + response.getExecutionId() + "/traces/trace.zip");
        assertThat(Files.exists(traceFile)).isTrue();
        assertThat(Files.size(traceFile)).isGreaterThan(0L);

        byte[] traceBytes = Files.readAllBytes(traceFile);
        // ZIP magic header bytes: PK\x03\x04 (0x50, 0x4B, 0x03, 0x04)
        assertThat(traceBytes.length).isGreaterThan(4);
        assertThat(traceBytes[0]).isEqualTo((byte) 0x50);
        assertThat(traceBytes[1]).isEqualTo((byte) 0x4B);
        assertThat(traceBytes[2]).isEqualTo((byte) 0x03);
        assertThat(traceBytes[3]).isEqualTo((byte) 0x04);

        // Verify HTTP retrieval via both /artifacts/traces/ and direct /traces/
        mockMvc.perform(get("/api/v1/projects/" + project.getId() + "/executions/" + response.getExecutionId() + "/artifacts/traces/trace.zip"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"trace.zip\""))
                .andExpect(content().contentType("application/zip"))
                .andExpect(content().bytes(traceBytes));

        mockMvc.perform(get("/api/v1/projects/" + project.getId() + "/executions/" + response.getExecutionId() + "/traces/trace.zip"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"trace.zip\""))
                .andExpect(content().contentType("application/zip"))
                .andExpect(content().bytes(traceBytes));

        // Verify official trace viewer index and service worker are served
        mockMvc.perform(get("/trace-viewer/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "SAMEORIGIN"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Playwright Trace Viewer")));

        mockMvc.perform(get("/trace-viewer/sw.bundle.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "SAMEORIGIN"));
    }

    @Test
    @DisplayName("Shared session suite produces per-test-case evidence without closing browser")
    void testSharedSessionSuiteTracingPerTestCaseAndCleanup() throws Exception {
        ProjectSummaryResponse project = projectService.createProject(new CreateProjectRequest("Stage8_SharedSuite_" + System.nanoTime(), "Shared Suite Project", ProjectType.WEB, null));
        createdProjectIds.add(project.getId());
        Path projectPath = Paths.get(project.getPath());

        // TC1: Navigates to page
        TestCaseResponse tc1 = testCaseService.createTestCase(project.getId(), new CreateTestCaseRequest(
                "TC1_Open", "Navigates to test page", List.of(), List.of(
                new ActionNode("s-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", getTestUrl()))
        )));

        // TC2: Enters text on the already-opened page
        TestObjectResponse userObj = objectRepositoryService.createObject(project.getId(), new CreateTestObjectRequest(
                "obj-user", "Username Input", "input", List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#username", 1, true, false))
        ));

        TestCaseResponse tc2 = testCaseService.createTestCase(project.getId(), new CreateTestCaseRequest(
                "TC2_Fill", "Fills input on existing page", List.of(), List.of(
                new ActionNode("s-2", "Fill Input", ActionType.SET_TEXT, userObj.getId(), Map.of("text", "shared-session-user"))
        )));

        // Create Suite with SHARED_SESSION
        TestSuiteResponse suite = testSuiteService.createTestSuite(project.getId(), new CreateTestSuiteRequest(
                "Shared_Session_Evidence_Suite", "Tests Stage 8 in shared browser mode",
                List.of("integration"),
                FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.SHARED_SESSION,
                List.of(tc1.getId(), tc2.getId())
        ));

        StartSuiteExecutionRequest startReq = new StartSuiteExecutionRequest();
        startReq.setHeadless(true);
        startReq.setTimeoutMs(4000);
        startReq.setBrowserMode(SuiteBrowserMode.SHARED_SESSION);

        SuiteExecutionResponse suiteResp = suiteExecutionService.startSuiteExecution(project.getId(), suite.getId(), startReq);

        // Wait for asynchronous sequential execution to complete
        int waited = 0;
        SuiteExecutionResponse finalSuite = null;
        while (waited < 30) {
            Thread.sleep(500);
            waited++;
            finalSuite = suiteExecutionService.getExecution(project.getId(), suiteResp.getSuiteExecutionId());
            if (finalSuite.getStatus() != com.openautomate.model.suite.SuiteExecutionStatus.RUNNING
                    && finalSuite.getStatus() != com.openautomate.model.suite.SuiteExecutionStatus.QUEUED) {
                break;
            }
        }

        assertThat(finalSuite).isNotNull();
        assertThat(finalSuite.getStatus()).isEqualTo(com.openautomate.model.suite.SuiteExecutionStatus.PASSED);
        assertThat(finalSuite.getPassedCount()).isEqualTo(2);

        // Verify suite reports persisted
        Path suiteYaml = projectPath.resolve("reports/suites/" + finalSuite.getSuiteExecutionId() + ".yaml");
        Path suiteJson = projectPath.resolve("reports/suites/" + finalSuite.getSuiteExecutionId() + ".json");
        Path suiteHtml = projectPath.resolve("reports/suites/" + finalSuite.getSuiteExecutionId() + ".html");

        assertThat(Files.exists(suiteYaml)).isTrue();
        assertThat(Files.exists(suiteJson)).isTrue();
        assertThat(Files.exists(suiteHtml)).isTrue();
    }
}
