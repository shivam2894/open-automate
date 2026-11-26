package com.openautomate.service.execution;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.CreateTestSuiteRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.TestCaseExecutionSummaryStatus;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@org.springframework.test.context.ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true",
        "openautomate.grid.enabled=false"
})
class PlaywrightBrowserMatrixIntegrationTest {

    private static HttpServer localServer;
    private static int localServerPort;

    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private TestSuiteService testSuiteService;

    @Autowired
    private SuiteExecutionService suiteExecutionService;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    private com.openautomate.repository.entity.UserEntity executionUser;

    @org.junit.jupiter.api.BeforeEach
    void setUpSecurityContext() {
        if (!userRepository.existsByEmailIgnoreCase("matrix@integration.test")) {
            executionUser = new com.openautomate.repository.entity.UserEntity("matrix@integration.test", "hash", "Matrix User");
            executionUser = userRepository.saveAndFlush(executionUser);
        } else {
            executionUser = userRepository.findByEmailIgnoreCase("matrix@integration.test").get();
        }

        ensureAuthContext();
    }

    private void ensureAuthContext() {
        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        executionUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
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
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @BeforeAll
    static void startLocalServer() throws IOException {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localServer.createContext("/matrix-test", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String html = """
                        <!DOCTYPE html>
                        <html>
                        <head><title>Browser Matrix Test Page</title></head>
                        <body>
                          <h1 id="title">Engine Matrix Verification</h1>
                          <input type="text" id="engine-input" data-testid="engine-input" placeholder="Enter browser..." />
                          <button id="btn-submit" data-testid="submit-btn" onclick="submitEngine()">Confirm</button>
                          <div id="status">Waiting</div>
                          <script>
                            function submitEngine() {
                              const val = document.getElementById('engine-input').value;
                              document.getElementById('status').innerText = 'Verified: ' + val;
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
        localServer.start();
        localServerPort = localServer.getAddress().getPort();
    }

    @AfterAll
    static void stopLocalServer() {
        if (localServer != null) {
            localServer.stop(0);
        }
    }

    private String setupMatrixProjectAndTestCase(String testName) {
        var project = projectService.createProject(new CreateProjectRequest(
                "MatrixProj_" + System.currentTimeMillis() + "_" + testName,
                "Testing real multi-browser execution",
                ProjectType.WEB,
                null
        ));
        String projectId = project.getId();
        createdProjectIds.add(projectId);

        var objInput = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_input",
                "Engine Input Box",
                "INPUT",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#engine-input", 1, true, false))
        ));

        var objBtn = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_btn",
                "Confirm Button",
                "BUTTON",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#btn-submit", 1, true, false))
        ));

        var objStatus = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "obj_status",
                "Status Div",
                "LABEL",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#status", 1, true, false))
        ));

        projectObjects.put(projectId, new MatrixObjects(objInput.getId(), objBtn.getId(), objStatus.getId()));
        return projectId;
    }

    record MatrixObjects(String inputId, String btnId, String statusId) {}
    private final Map<String, MatrixObjects> projectObjects = new java.util.concurrent.ConcurrentHashMap<>();

    private String createStandardTestCase(String projectId, String tcName, String engineName) {
        MatrixObjects objs = projectObjects.get(projectId);
        String testUrl = "http://127.0.0.1:" + localServerPort + "/matrix-test";
        var tc = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                tcName,
                "Multi-browser test case for " + engineName,
                List.of("matrix", engineName.toLowerCase()),
                List.of(
                        new ActionNode("s1", "Open matrix page", ActionType.OPEN_URL, null, Map.of("url", testUrl)),
                        new ActionNode("s2", "Type engine name", ActionType.SET_TEXT, objs.inputId(), Map.of("text", engineName)),
                        new ActionNode("s3", "Click confirm", ActionType.CLICK, objs.btnId(), Map.of()),
                        new ActionNode("s4", "Verify status updated", ActionType.VERIFY_TEXT, objs.statusId(), Map.of("expectedText", "Verified: " + engineName))
                )
        ));
        return tc.getId();
    }

    @Test
    void executesTestCaseInFirefoxCleanly() {
        String projectId = setupMatrixProjectAndTestCase("Firefox");
        String tcId = createStandardTestCase(projectId, "tc_firefox", "Firefox");

        ExecutionRequest request = new ExecutionRequest();
        request.setHeadless(true);
        request.setBrowser(BrowserEngine.FIREFOX);

        ExecutionResponse response = executionService.startExecution(projectId, tcId, request, true);
        assertNotNull(response);
        assertEquals(BrowserEngine.FIREFOX, response.getBrowser());
        assertEquals(ExecutionStatus.PASSED, response.getStatus(), "Firefox execution should pass: " + response.getErrorMessage());
        assertEquals(4, response.getStepResults().size());

        for (var stepRes : response.getStepResults()) {
            assertEquals(StepExecutionStatus.PASSED, stepRes.getStatus());
        }
    }

    @Test
    void executesTestCaseInWebKitCleanly() {
        String projectId = setupMatrixProjectAndTestCase("WebKit");
        String tcId = createStandardTestCase(projectId, "tc_webkit", "WebKit");

        ExecutionRequest request = new ExecutionRequest();
        request.setHeadless(true);
        request.setBrowser(BrowserEngine.WEBKIT);

        ExecutionResponse response = executionService.startExecution(projectId, tcId, request, true);
        assertNotNull(response);
        assertEquals(BrowserEngine.WEBKIT, response.getBrowser());
        assertEquals(ExecutionStatus.PASSED, response.getStatus(), "WebKit execution should pass: " + response.getErrorMessage());
        assertEquals(4, response.getStepResults().size());

        for (var stepRes : response.getStepResults()) {
            assertEquals(StepExecutionStatus.PASSED, stepRes.getStatus());
        }
    }

    @Test
    void executesSequentialSuiteInFirefox() {
        String projectId = setupMatrixProjectAndTestCase("FirefoxSuite");
        String tc1 = createStandardTestCase(projectId, "tc_ff_1", "Firefox_1");
        String tc2 = createStandardTestCase(projectId, "tc_ff_2", "Firefox_2");

        var suite = testSuiteService.createTestSuite(projectId, new CreateTestSuiteRequest(
                "Firefox Sequential Suite",
                "Testing sequential suite execution in Firefox",
                List.of("firefox", "suite"),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                BrowserEngine.FIREFOX,
                1,
                List.of(tc1, tc2)
        ));

        StartSuiteExecutionRequest execReq = new StartSuiteExecutionRequest();
        execReq.setHeadless(true);
        execReq.setBrowser(BrowserEngine.FIREFOX);

        SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suite.getId(), execReq);
        assertNotNull(initialResp);
        assertEquals(BrowserEngine.FIREFOX, initialResp.getBrowser());

        await().atMost(30, TimeUnit.SECONDS).untilAsserted(() -> {
            ensureAuthContext();
            SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
            assertThat(res.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
            assertThat(res.getBrowser()).isEqualTo(BrowserEngine.FIREFOX);
            assertThat(res.getPassedCount()).isEqualTo(2);
            assertThat(res.getFailedCount()).isEqualTo(0);
        });
    }

    @Test
    void executesParallelSuiteInWebKit() {
        String projectId = setupMatrixProjectAndTestCase("WebKitParallelSuite");
        String tc1 = createStandardTestCase(projectId, "tc_wk_1", "WebKit_1");
        String tc2 = createStandardTestCase(projectId, "tc_wk_2", "WebKit_2");

        var suite = testSuiteService.createTestSuite(projectId, new CreateTestSuiteRequest(
                "WebKit Parallel Suite",
                "Testing parallel suite execution in WebKit",
                List.of("webkit", "parallel"),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                BrowserEngine.WEBKIT,
                2,
                List.of(tc1, tc2)
        ));

        StartSuiteExecutionRequest execReq = new StartSuiteExecutionRequest();
        execReq.setHeadless(true);
        execReq.setBrowser(BrowserEngine.WEBKIT);
        execReq.setParallelWorkers(2);

        SuiteExecutionResponse initialResp = suiteExecutionService.startSuiteExecution(projectId, suite.getId(), execReq);
        assertNotNull(initialResp);
        assertEquals(BrowserEngine.WEBKIT, initialResp.getBrowser());
        assertEquals(2, initialResp.getParallelWorkers());

        await().atMost(30, TimeUnit.SECONDS).untilAsserted(() -> {
            ensureAuthContext();
            SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, initialResp.getSuiteExecutionId());
            assertThat(res.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
            assertThat(res.getBrowser()).isEqualTo(BrowserEngine.WEBKIT);
            assertThat(res.getPassedCount()).isEqualTo(2);
            assertThat(res.getFailedCount()).isEqualTo(0);
            assertThat(res.getTestCaseResults()).hasSize(2);
            assertThat(res.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
            assertThat(res.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
        });
    }

    @Test
    void handlesBrowserEngineEnumResolutionAndAliases() {
        assertEquals(BrowserEngine.CHROMIUM, BrowserEngine.fromString("CHROMIUM"));
        assertEquals(BrowserEngine.CHROMIUM, BrowserEngine.fromString("chromium"));
        assertEquals(BrowserEngine.FIREFOX, BrowserEngine.fromString("FIREFOX"));
        assertEquals(BrowserEngine.FIREFOX, BrowserEngine.fromString("firefox"));
        assertEquals(BrowserEngine.WEBKIT, BrowserEngine.fromString("WEBKIT"));
        assertEquals(BrowserEngine.WEBKIT, BrowserEngine.fromString("webkit"));
        assertEquals(BrowserEngine.CHROMIUM, BrowserEngine.fromString(null));

        assertThrows(IllegalArgumentException.class, () -> BrowserEngine.fromString("OPERA"));
        assertThrows(IllegalArgumentException.class, () -> BrowserEngine.fromString("EDGE_REMOTE"));
    }
}
