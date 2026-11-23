package com.openautomate.controller;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.grid.*;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.TestStep;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.grid.enabled=true",
        "openautomate.grid.bootstrap-token=owk_boot_remote_exec_test_token_789",
        "openautomate.grid.session-token-ttl-seconds=30",
        "openautomate.grid.heartbeat-interval-seconds=5",
        "openautomate.redis.enabled=false"
})
class GridRemoteExecutionEndToEndIntegrationTest {

    private static final String BOOTSTRAP_TOKEN = "owk_boot_remote_exec_test_token_789";

    @LocalServerPort
    private int port;

    private StepExecutor createStepExecutor(PlaywrightLocatorResolver locatorResolver, NetworkSafetyValidator validator, ProjectResourcePathValidator nodeValidator) {
        return new StepExecutor(
                locatorResolver,
                validator,
                nodeValidator != null ? nodeValidator : new ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver),
                new AssertionActionHandler(locatorResolver),
                new AdvancedElementDispatcher(locatorResolver),
                new NetworkRouteStrategyHandler(validator),
                new com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler(new com.openautomate.service.data.VariableInterpolator())
        );
    }

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExecutionDispatchService dispatchService;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ExecutionDispatchQueueJpaRepository queueRepository;

    @Autowired
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private StepExecutionResultJpaRepository stepResultRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private UserJpaRepository userRepository;

    private static HttpServer localWebServer;
    private static int localWebPort;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @BeforeAll
    static void startLocalHttpServer() throws Exception {
        localWebServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localWebPort = localWebServer.getAddress().getPort();
        localWebServer.createContext("/test-page.html", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Remote Exec Grid</title></head>
                    <body>
                      <h1 id="heading">Original Title</h1>
                      <input id="input-username" type="text" />
                      <button id="btn-submit" onclick="document.getElementById('heading').innerText='Updated ' + document.getElementById('input-username').value">Submit</button>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        localWebServer.createContext("/custom-dropdown.html", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Remote Custom Dropdown Grid</title></head>
                    <body>
                      <div id="custom-trigger" aria-expanded="false" onclick="var m = document.getElementById('custom-menu'); var open = m.style.display==='block'; m.style.display = open ? 'none' : 'block'; this.setAttribute('aria-expanded', !open);">Select Country</div>
                      <div id="custom-menu" style="display:none;">
                          <div class="custom-opt" role="option" id="opt-usa" onclick="document.getElementById('custom-trigger').innerText='United States'; document.getElementById('custom-menu').style.display='none'; document.getElementById('custom-trigger').setAttribute('aria-expanded', 'false');">United States</div>
                          <div class="custom-opt" role="option" id="opt-india" onclick="document.getElementById('custom-trigger').innerText='India'; document.getElementById('custom-menu').style.display='none'; document.getElementById('custom-trigger').setAttribute('aria-expanded', 'false');">India</div>
                      </div>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        localWebServer.createContext("/form-controls.html", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Remote Form Controls Grid</title></head>
                    <body>
                      <input id="grid-username" type="text" value="Prefix" />
                      <select id="grid-country">
                        <option value="US">United States</option>
                        <option value="IN">India</option>
                        <option value="CA">Canada</option>
                      </select>
                      <select id="grid-skills" multiple>
                        <option value="java">Java</option>
                        <option value="python">Python</option>
                        <option value="ts">TypeScript</option>
                      </select>
                      <input id="grid-chk-terms" type="checkbox" />
                      <input id="grid-chk-newsletter" type="checkbox" checked />
                      <input id="grid-radio-1" type="radio" name="plan" value="free" checked />
                      <input id="grid-radio-2" type="radio" name="plan" value="pro" />
                      <input id="grid-slider" type="range" min="0" max="100" step="5" value="10" />
                      <input id="grid-color" type="color" value="#000000" />
                      <input id="grid-date" type="date" />
                      <input id="grid-time" type="time" />
                      <input id="grid-datetime" type="datetime-local" />
                      <div id="grid-cust-trigger" aria-expanded="false" onclick="var m = document.getElementById('grid-cust-menu'); var open = m.style.display==='block'; m.style.display = open ? 'none' : 'block'; this.setAttribute('aria-expanded', !open);">Select Country</div>
                      <div id="grid-cust-menu" style="display:none;">
                          <div class="custom-opt" role="option" id="grid-opt-usa" onclick="document.getElementById('grid-cust-trigger').innerText='United States'; document.getElementById('grid-cust-menu').style.display='none'; document.getElementById('grid-cust-trigger').setAttribute('aria-expanded', 'false');">United States</div>
                          <div class="custom-opt" role="option" id="grid-opt-india" onclick="document.getElementById('grid-cust-trigger').innerText='India'; document.getElementById('grid-cust-menu').style.display='none'; document.getElementById('grid-cust-trigger').setAttribute('aria-expanded', 'false');">India</div>
                      </div>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        localWebServer.createContext("/upload-controls.html", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Remote File Upload Grid</title></head>
                    <body>
                      <input id="grid-single-file" type="file" />
                      <input id="grid-multi-file" type="file" multiple />
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        localWebServer.createContext("/b3-advanced-elements.html", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Remote Stage B3 Elements Grid</title></head>
                    <body>
                      <div id="grid-contenteditable" contenteditable="true" style="border: 1px solid #ccc; min-height: 60px;">Initial Text</div>

                      <div class="control-group">
                          <div class="toolbar" role="toolbar">
                              <button type="button" id="grid-btn-bold" data-format="bold" onclick="document.getElementById('grid-toolbar-editor').innerHTML = '<b>' + document.getElementById('grid-toolbar-editor').innerText + '</b>'">B</button>
                          </div>
                          <div id="grid-toolbar-editor" contenteditable="true">Toolbar Editor Text</div>
                      </div>

                      <input id="grid-native-date" type="date" value="2026-11-20" />

                      <div style="position: relative;">
                          <input type="text" id="grid-custom-date" placeholder="YYYY-MM-DD" onclick="document.getElementById('grid-calendar-popover').style.display='block'" />
                          <button type="button" id="btn-toggle-grid-cal" onclick="document.getElementById('grid-calendar-popover').style.display='block'">📅</button>
                          <div id="grid-calendar-popover" class="calendar-popover" role="dialog" aria-modal="true" style="display:none;">
                              <div class="calendar-header">
                                  <button type="button" id="btn-prev-month">&lt;</button>
                                  <span id="calendar-header-title">November 2026</span>
                                  <button type="button" id="btn-next-month">&gt;</button>
                              </div>
                              <div class="calendar-grid" role="grid">
                                  <div class="day-cell" role="gridcell" data-date="2026-11-25" onclick="document.getElementById('grid-custom-date').value='2026-11-25'; document.getElementById('grid-calendar-popover').style.display='none';">25</div>
                                  <div class="day-cell disabled" role="gridcell" data-date="2026-11-15" aria-disabled="true">15</div>
                              </div>
                          </div>
                      </div>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        localWebServer.createContext("/b4-advanced-elements.html", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Remote Stage B4 Elements Grid</title></head>
                    <body>
                      <!-- 1. Table widget -->
                      <table id="grid-users-table">
                        <thead>
                          <tr>
                            <th>Username</th>
                            <th>Role</th>
                            <th>Status</th>
                          </tr>
                        </thead>
                        <tbody>
                          <tr data-row-key="user-1">
                            <td>alice</td>
                            <td class="role-cell">Admin</td>
                            <td>Active</td>
                          </tr>
                          <tr data-row-key="user-2">
                            <td>bob</td>
                            <td class="role-cell">Viewer</td>
                            <td>Inactive</td>
                          </tr>
                        </tbody>
                      </table>

                      <!-- 2. W3C ARIA Tree widget -->
                      <div id="grid-org-tree" role="tree" aria-label="Organization Structure">
                        <div id="tree-dept-engineering" role="treeitem" aria-expanded="false" tabindex="0" onclick="toggleTreeItem(this)">
                          <span class="tree-toggle">▶ Engineering</span>
                          <div role="group" style="display: none; padding-left: 20px;">
                            <div id="tree-team-backend" role="treeitem" aria-selected="false" tabindex="-1" onclick="this.setAttribute('aria-selected', 'true'); event.stopPropagation();">
                              Backend Platform
                            </div>
                          </div>
                        </div>
                      </div>

                      <!-- 3. Virtualized / Scrollable list widget -->
                      <div id="grid-virtual-container" style="overflow-y: scroll; height: 120px; width: 300px; border: 1px solid #ccc;">
                        <div style="height: 600px; padding: 10px;">
                          <div class="virtual-item" data-key="item-1">Item #1</div>
                          <div style="height: 400px;"></div>
                          <div class="virtual-item" data-key="item-45">Item #45</div>
                        </div>
                      </div>

                      <script>
                        function toggleTreeItem(span) {
                          const item = span.closest('[role="treeitem"]');
                          const grp = item.querySelector('[role="group"]');
                          const expanded = item.getAttribute('aria-expanded') === 'true';
                          item.setAttribute('aria-expanded', String(!expanded));
                          grp.style.display = expanded ? 'none' : 'block';
                        }
                        // Inline table cell editing
                        document.querySelectorAll('#grid-users-table td.role-cell').forEach(cell => {
                          cell.addEventListener('dblclick', function() {
                            if (cell.querySelector('input')) return;
                            const inp = document.createElement('input');
                            inp.type = 'text';
                            inp.value = cell.innerText.trim();
                            cell.innerText = '';
                            cell.appendChild(inp);
                            inp.focus();
                            inp.addEventListener('keydown', e => {
                              if (e.key === 'Enter') cell.innerText = inp.value.trim();
                            });
                          });
                        });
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
        });
        localWebServer.start();
    }

    @AfterAll
    static void stopLocalHttpServer() {
        if (localWebServer != null) {
            localWebServer.stop(0);
        }
    }

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private final Set<String> createdProjectIds = java.util.concurrent.ConcurrentHashMap.newKeySet();

    @BeforeEach
    void setUp() {
        stepResultRepository.deleteAll();
        assignmentRepository.deleteAll();
        queueRepository.deleteAll();
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        stepResultRepository.deleteAll();
        assignmentRepository.deleteAll();
        queueRepository.deleteAll();
        for (String projectId : createdProjectIds) {
            jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projectId);
            jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", projectId);
            jdbcTemplate.update("DELETE FROM projects WHERE id = ?", projectId);
        }
        createdProjectIds.clear();
    }

    private ProjectEntity getOrCreateProject(String projectId) {
        createdProjectIds.add(projectId);
        return projectRepository.findById(projectId).orElseGet(() -> {
            org.springframework.transaction.support.TransactionTemplate tx =
                    new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            return tx.execute(status -> {
                UserEntity user = new UserEntity(
                        "grid-e2e-user-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test",
                        "$2a$12$N9qo8uLOICKgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy",
                        "Grid Admin"
                );
                user = userRepository.saveAndFlush(user);

                ProjectEntity p = new ProjectEntity(
                        projectId,
                        "Remote Exec Project " + projectId,
                        "desc",
                        com.openautomate.model.ProjectType.WEB,
                        "/tmp/remote-exec-" + projectId,
                        Instant.now(),
                        Instant.now(),
                        user.getId()
                );
                p = projectRepository.saveAndFlush(p);
                jdbcTemplate.update(
                        "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, 'OWNER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                        UUID.randomUUID(), projectId, user.getId());
                return p;
            });
        });
    }

    private String registerWorker(String workerId, String incarnationId) throws Exception {
        String baseUrl = "http://localhost:" + port;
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
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(regPayload)))
                .build();

        HttpResponse<String> regResponse = httpClient.send(regRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(regResponse.statusCode()).isEqualTo(201);

        Map<String, Object> respMap = objectMapper.readValue(regResponse.body(), new TypeReference<>() {});
        return (String) respMap.get("sessionToken");
    }

    @Test
    @DisplayName("End-to-End: Full Remote Browser Execution, Step Telemetry, DB Persistence & Claim Fencing")
    void testRemoteBrowserExecutionWithTelemetryAndFencing() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-exec-e2e-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String executionId = "exec-remote-e2e-" + UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-remote-exec";
        String targetTestUrl = "http://127.0.0.1:" + localWebPort + "/test-page.html";

        // 1. Worker registers and acquires session token
        String sessionToken = registerWorker(workerId, incarnationId);
        assertThat(sessionToken).startsWith("owk_sess_");

        // Worker heartbeat tick activates worker to ONLINE
        WorkerHeartbeatRequestDto hbDto = new WorkerHeartbeatRequestDto(incarnationId, 0, Collections.emptyMap());
        HttpRequest initialHbReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbDto)))
                .build();
        HttpResponse<String> initialHbResp = httpClient.send(initialHbReq, HttpResponse.BodyHandlers.ofString());
        assertThat(initialHbResp.statusCode()).isEqualTo(200);

        // 2. Control plane creates execution entity and enqueues task
        ProjectEntity project = getOrCreateProject(projectId);
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId(executionId);
        exec.setProject(project);
        exec.setTestCaseId("tc-remote-1");
        exec.setTestCaseName("Remote Browser Execution Test");
        exec.setStatus(ExecutionStatus.QUEUED);
        exec.setStartTime(Instant.now());
        exec.setTotalSteps(3);
        exec.setClaimGeneration(1L);
        executionRepository.saveAndFlush(exec);

        // Build ExecutionAssignmentPackage payload
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(executionId);
        pkg.setProjectId(projectId);

        ExecutionAssignmentPackage.ExecutionConfigurationDto configDto = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        configDto.setBrowserEngine("CHROMIUM");
        configDto.setHeadless(true);
        configDto.setTimeoutMs(10000);
        pkg.setExecutionConfiguration(configDto);

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-nav-1");
        step1.setName("Navigate to Test Page");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl(targetTestUrl);

        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-text-2");
        step2.setName("Enter Username");
        step2.setAction("SET_TEXT");
        step2.setTargetObjectId("obj-username");
        step2.setInputText("Alice Grid");

        ExecutionAssignmentPackage.TestStepPayloadDto step3 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step3.setId("step-click-3");
        step3.setName("Click Submit Button");
        step3.setAction("CLICK");
        step3.setTargetObjectId("obj-submit");

        ExecutionAssignmentPackage.TestCasePayloadDto testCaseDto = new ExecutionAssignmentPackage.TestCasePayloadDto();
        testCaseDto.setId("tc-remote-1");
        testCaseDto.setName("Remote Browser Execution Test");
        testCaseDto.setSteps(List.of(step1, step2, step3));
        pkg.setTestCase(testCaseDto);

        // Locators payload
        ExecutionAssignmentPackage.TestObjectPayloadDto objUsername = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objUsername.setId("obj-username");
        objUsername.setName("Username Input");
        objUsername.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#input-username", 1, true, null)));

        ExecutionAssignmentPackage.TestObjectPayloadDto objSubmit = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objSubmit.setId("obj-submit");
        objSubmit.setName("Submit Button");
        objSubmit.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#btn-submit", 1, true, null)));

        pkg.setTestObjects(Map.of("obj-username", objUsername, "obj-submit", objSubmit));

        // Enqueue task into PostgreSQL dispatch queue
        dispatchService.enqueueExecution(
                executionId, projectId, null, 100,
                BrowserEngine.CHROMIUM, "chromium", pkg
        );

        // 3. Worker polls for assignment
        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(
                incarnationId, 1, List.of("CHROMIUM"), 5
        );
        HttpRequest pollHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                .build();

        HttpResponse<String> pollHttpResp = httpClient.send(pollHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(pollHttpResp.statusCode()).isEqualTo(200);

        WorkerAssignmentPollResponseDto pollResp = objectMapper.readValue(
                pollHttpResp.body(), WorkerAssignmentPollResponseDto.class
        );
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage claimed = pollResp.getAssignment();
        assertThat(claimed.getClaimGeneration()).isEqualTo(2L);
        String assignmentId = claimed.getAssignmentId();
        assertThat(assignmentId).isNotNull();

        // 4. Worker acknowledges assignment
        AssignmentAckRequestDto ackReq = new AssignmentAckRequestDto(incarnationId, executionId, 2L);
        HttpRequest ackHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(ackReq)))
                .build();

        HttpResponse<String> ackHttpResp = httpClient.send(ackHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(ackHttpResp.statusCode()).isEqualTo(200);

        // 5. Worker executes real Playwright browser steps and streams progress telemetry
        List<StepExecutionResult> recordedStepResults = new ArrayList<>();
        long execStartTime = System.currentTimeMillis();

        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
            BrowserContext browserContext = browser.newContext();
            Page page = browserContext.newPage();

            StepExecutor stepExecutor = createStepExecutor(new PlaywrightLocatorResolver(), new NetworkSafetyValidator(true), null);
            Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objectMap = claimed.getTestObjects();

            TestObjectResolver objectResolver = id -> {
                if (id == null || !objectMap.containsKey(id)) return null;
                ExecutionAssignmentPackage.TestObjectPayloadDto dto = objectMap.get(id);
                TestObject obj = new TestObject();
                obj.setId(dto.getId());
                obj.setName(dto.getName());
                List<TestObjectLocator> locs = new ArrayList<>();
                for (ExecutionAssignmentPackage.LocatorPayloadDto locDto : dto.getLocators()) {
                    locs.add(new TestObjectLocator(null, LocatorStrategy.valueOf(locDto.getStrategy()), locDto.getValue(), locDto.getPriority(), locDto.isEnabled(), locDto.getExact()));
                }
                obj.setLocators(locs);
                return obj;
            };

            List<ExecutionAssignmentPackage.TestStepPayloadDto> steps = claimed.getTestCase().getSteps();
            for (int i = 0; i < steps.size(); i++) {
                ExecutionAssignmentPackage.TestStepPayloadDto s = steps.get(i);
                int stepIdx = i + 1;
                Map<String, Object> params = new HashMap<>();
                if (s.getTargetUrl() != null) params.put("url", s.getTargetUrl());
                if (s.getInputText() != null) params.put("text", s.getInputText());

                TestStep step = new TestStep(s.getId(), s.getName(), ActionType.valueOf(s.getAction()), s.getTargetObjectId(), params);
                StepExecutionResult result = stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIdx, 10000, objectResolver, null);
                result.setClaimGeneration(2L);
                recordedStepResults.add(result);

                // Stream progress telemetry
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

                HttpResponse<String> progHttpResp = httpClient.send(progHttpReq, HttpResponse.BodyHandlers.ofString());
                assertThat(progHttpResp.statusCode()).isEqualTo(200);

                AssignmentProgressResponseDto progResp = objectMapper.readValue(
                        progHttpResp.body(), AssignmentProgressResponseDto.class
                );
                assertThat(progResp.isAccepted()).isTrue();
                assertThat(progResp.isCancellationRequested()).isFalse();
            }

            // Verify heading in the DOM was actually updated by clicking submit with entered text!
            String headingText = page.locator("#heading").innerText();
            assertThat(headingText).isEqualTo("Updated Alice Grid");

            browserContext.close();
            browser.close();
        }

        // 6. Worker submits final execution result
        long durationMs = System.currentTimeMillis() - execStartTime;
        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setExecutionId(executionId);
        compReq.setWorkerIncarnationId(incarnationId);
        compReq.setClaimGeneration(2L);
        compReq.setStatus("PASSED");
        compReq.setStartTime(Instant.ofEpochMilli(execStartTime));
        compReq.setEndTime(Instant.now());
        compReq.setDurationMs(durationMs);
        compReq.setCleanupStatus("CLEAN_EXIT");
        compReq.setStepResults(recordedStepResults);

        HttpRequest compHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(compReq)))
                .build();

        HttpResponse<String> compHttpResp = httpClient.send(compHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(compHttpResp.statusCode()).isEqualTo(200);

        AssignmentCompleteResponseDto compResp = objectMapper.readValue(
                compHttpResp.body(), AssignmentCompleteResponseDto.class
        );
        assertThat(compResp.isFinalized()).isTrue();
        assertThat(compResp.getStatus()).isEqualTo("PASSED");

        // 7. Assert database states
        ExecutionEntity execFinal = executionRepository.findById(executionId).orElseThrow();
        assertThat(execFinal.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(execFinal.getCleanupStatus()).isEqualTo("CLEAN_EXIT");
        assertThat(execFinal.getDurationMs()).isGreaterThan(0);
        assertThat(execFinal.getFailedStepIndex()).isNull();
        assertThat(execFinal.getClaimGeneration()).isEqualTo(2L);

        List<StepExecutionResultEntity> dbStepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(executionId);
        assertThat(dbStepResults).hasSize(3);
        assertThat(dbStepResults.get(0).getAction()).isEqualTo(ActionType.OPEN_URL);
        assertThat(dbStepResults.get(0).getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(dbStepResults.get(1).getAction()).isEqualTo(ActionType.SET_TEXT);
        assertThat(dbStepResults.get(1).getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(dbStepResults.get(2).getAction()).isEqualTo(ActionType.CLICK);
        assertThat(dbStepResults.get(2).getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        ExecutionWorkerAssignmentEntity dbAssignment = assignmentRepository.findByAssignmentId(assignmentId).orElseThrow();
        assertThat(dbAssignment.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);
        assertThat(dbAssignment.getCompletedAt()).isNotNull();

        ExecutionDispatchQueueEntity dbQueue = queueRepository.findByExecutionId(executionId).orElseThrow();
        assertThat(dbQueue.getStatus()).isEqualTo(DispatchQueueStatus.COMPLETED);

        ExecutionWorkerEntity dbWorker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(dbWorker.getActiveConcurrency()).isEqualTo(0);
        assertThat(dbWorker.getStatus()).isEqualTo(WorkerStatus.ONLINE);

        // 8. Fencing Validation: Stale claim generation (gen 1) returns 409 Conflict
        AssignmentProgressRequestDto staleProgReq = new AssignmentProgressRequestDto();
        staleProgReq.setExecutionId(executionId);
        staleProgReq.setWorkerIncarnationId(incarnationId);
        staleProgReq.setClaimGeneration(1L); // Stale generation
        staleProgReq.setStepIndex(1);

        HttpRequest staleProgHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/progress"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(staleProgReq)))
                .build();

        HttpResponse<String> staleProgResp = httpClient.send(staleProgHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(staleProgResp.statusCode()).isEqualTo(409);

        // Stale completion returns 409 Conflict
        compReq.setClaimGeneration(1L); // Stale generation
        HttpRequest staleCompHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(compReq)))
                .build();

        HttpResponse<String> staleCompResp = httpClient.send(staleCompHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(staleCompResp.statusCode()).isEqualTo(409);
    }

    @Test
    @DisplayName("Corrective Task C: Distributed Custom Dropdown Execution Lifecycle & Failure Scenarios")
    void testDistributedCustomDropdownLifecycleAndFailureScenarios() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-dropdown-e2e-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String executionId = "exec-dropdown-e2e-" + UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-dropdown-exec";
        String targetTestUrl = "http://127.0.0.1:" + localWebPort + "/custom-dropdown.html";

        // 1. Worker registers and acquires session token
        String sessionToken = registerWorker(workerId, incarnationId);
        assertThat(sessionToken).startsWith("owk_sess_");

        // Worker heartbeat activates worker to ONLINE
        WorkerHeartbeatRequestDto hbDto = new WorkerHeartbeatRequestDto(incarnationId, 0, Collections.emptyMap());
        HttpRequest hbHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbDto)))
                .build();
        assertThat(httpClient.send(hbHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 2. Control plane sets up Project and Execution with Custom Dropdown Steps
        ProjectEntity project = getOrCreateProject(projectId);
        ExecutionEntity executionEntity = new ExecutionEntity();
        executionEntity.setId(executionId);
        executionEntity.setProject(project);
        executionEntity.setTestCaseId("tc-dropdown-1");
        executionEntity.setTestCaseName("Distributed Custom Dropdown Test");
        executionEntity.setStatus(ExecutionStatus.QUEUED);
        executionEntity.setStartTime(Instant.now());
        executionEntity.setTotalSteps(2);
        executionEntity.setClaimGeneration(1L);
        executionRepository.saveAndFlush(executionEntity);

        // Build Assignment Package for Custom Dropdown
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(executionId);
        pkg.setProjectId(projectId);

        ExecutionAssignmentPackage.ExecutionConfigurationDto configDto = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        configDto.setBrowserEngine("CHROMIUM");
        configDto.setHeadless(true);
        configDto.setTimeoutMs(10000);
        pkg.setExecutionConfiguration(configDto);

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-nav-drop");
        step1.setName("Navigate to Dropdown Page");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl(targetTestUrl);

        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-select-custom");
        step2.setName("Select India Option");
        step2.setAction("SELECT_CUSTOM_OPTION");
        step2.setParameters(Map.of("triggerObjectId", "obj-grid-cust-trig", "optionObjectId", "obj-grid-cust-opt-india"));

        ExecutionAssignmentPackage.TestCasePayloadDto testCaseDto = new ExecutionAssignmentPackage.TestCasePayloadDto();
        testCaseDto.setId("tc-dropdown-1");
        testCaseDto.setName("Distributed Custom Dropdown Test");
        testCaseDto.setSteps(List.of(step1, step2));
        pkg.setTestCase(testCaseDto);

        // Test Objects payload containing trigger and option
        ExecutionAssignmentPackage.TestObjectPayloadDto objTrigger = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objTrigger.setId("obj-grid-cust-trig");
        objTrigger.setName("Dropdown Trigger");
        objTrigger.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#custom-trigger", 1, true, null)));

        ExecutionAssignmentPackage.TestObjectPayloadDto objOptIndia = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objOptIndia.setId("obj-grid-cust-opt-india");
        objOptIndia.setName("India Option");
        objOptIndia.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#opt-india", 1, true, null)));

        pkg.setTestObjects(Map.of("obj-grid-cust-trig", objTrigger, "obj-grid-cust-opt-india", objOptIndia));

        // Enqueue task into dispatch queue
        dispatchService.enqueueExecution(
                executionId, projectId, null, 100,
                BrowserEngine.CHROMIUM, "chromium", pkg
        );

        // 3. Worker polls for assignment
        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(
                incarnationId, 1, List.of("CHROMIUM"), 5
        );
        HttpRequest pollHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                .build();

        HttpResponse<String> pollHttpResp = httpClient.send(pollHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(pollHttpResp.statusCode()).isEqualTo(200);

        WorkerAssignmentPollResponseDto pollResp = objectMapper.readValue(
                pollHttpResp.body(), WorkerAssignmentPollResponseDto.class
        );
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage claimed = pollResp.getAssignment();
        String assignmentId = claimed.getAssignmentId();
        assertThat(assignmentId).isNotNull();

        // 4. Worker acknowledges assignment
        AssignmentAckRequestDto ackReq = new AssignmentAckRequestDto(incarnationId, executionId, 2L);
        HttpRequest ackHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(ackReq)))
                .build();
        assertThat(httpClient.send(ackHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 5. Worker executes Playwright browser steps resolving custom dropdown objects
        List<StepExecutionResult> recordedStepResults = new ArrayList<>();
        long execStartTime = System.currentTimeMillis();

        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
            BrowserContext browserContext = browser.newContext();
            Page page = browserContext.newPage();

            StepExecutor stepExecutor = createStepExecutor(new PlaywrightLocatorResolver(), new NetworkSafetyValidator(true), null);
            Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objectMap = claimed.getTestObjects();

            TestObjectResolver objectResolver = id -> {
                if (id == null || !objectMap.containsKey(id)) return null;
                ExecutionAssignmentPackage.TestObjectPayloadDto dto = objectMap.get(id);
                TestObject obj = new TestObject();
                obj.setId(dto.getId());
                obj.setName(dto.getName());
                List<TestObjectLocator> locs = new ArrayList<>();
                for (ExecutionAssignmentPackage.LocatorPayloadDto locDto : dto.getLocators()) {
                    locs.add(new TestObjectLocator(null, LocatorStrategy.valueOf(locDto.getStrategy()), locDto.getValue(), locDto.getPriority(), locDto.isEnabled(), locDto.getExact()));
                }
                obj.setLocators(locs);
                return obj;
            };

            List<ExecutionAssignmentPackage.TestStepPayloadDto> steps = claimed.getTestCase().getSteps();
            for (int i = 0; i < steps.size(); i++) {
                ExecutionAssignmentPackage.TestStepPayloadDto s = steps.get(i);
                int stepIdx = i + 1;
                Map<String, Object> params = new HashMap<>();
                if (s.getTargetUrl() != null) params.put("url", s.getTargetUrl());
                if (s.getParameters() != null) params.putAll(s.getParameters());

                TestStep step = new TestStep(s.getId(), s.getName(), ActionType.valueOf(s.getAction()), s.getTargetObjectId(), params);
                StepExecutionResult result = stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIdx, 10000, objectResolver, null);
                result.setClaimGeneration(2L);
                recordedStepResults.add(result);

                // Stream progress telemetry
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

                HttpRequest progHttpReq = HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/progress"))
                        .header("Authorization", "Bearer " + sessionToken)
                        .header("Content-Type", "application/json")
                        .header("X-Worker-Id", workerId)
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(progReq)))
                        .build();

                assertThat(httpClient.send(progHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
            }

            // Verify custom dropdown trigger innerText in the real browser DOM was updated to "India"
            assertThat(page.locator("#custom-trigger").innerText()).isEqualTo("India");

            browserContext.close();
            browser.close();
        }

        // 6. Worker completes execution
        long durationMs = System.currentTimeMillis() - execStartTime;
        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setExecutionId(executionId);
        compReq.setWorkerIncarnationId(incarnationId);
        compReq.setClaimGeneration(2L);
        compReq.setStatus("PASSED");
        compReq.setStartTime(Instant.ofEpochMilli(execStartTime));
        compReq.setEndTime(Instant.now());
        compReq.setDurationMs(durationMs);
        compReq.setCleanupStatus("CLEAN_EXIT");
        compReq.setStepResults(recordedStepResults);

        HttpRequest compHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(compReq)))
                .build();

        assertThat(httpClient.send(compHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 7. Verify Control Plane database persistence
        ExecutionEntity execFinal = executionRepository.findById(executionId).orElseThrow();
        assertThat(execFinal.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> dbStepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(executionId);
        assertThat(dbStepResults).hasSize(2);
        assertThat(dbStepResults.get(0).getAction()).isEqualTo(ActionType.OPEN_URL);
        assertThat(dbStepResults.get(0).getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(dbStepResults.get(1).getAction()).isEqualTo(ActionType.SELECT_CUSTOM_OPTION);
        assertThat(dbStepResults.get(1).getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 8. Failure scenario: executing SELECT_CUSTOM_OPTION with non-existent option
        String failExecutionId = "exec-dropdown-fail-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity failExec = new ExecutionEntity();
        failExec.setId(failExecutionId);
        failExec.setProject(project);
        failExec.setTestCaseId("tc-dropdown-fail");
        failExec.setTestCaseName("Custom Dropdown Failure Test");
        failExec.setStatus(ExecutionStatus.QUEUED);
        failExec.setStartTime(Instant.now());
        failExec.setTotalSteps(2);
        failExec.setClaimGeneration(1L);
        executionRepository.saveAndFlush(failExec);

        ExecutionAssignmentPackage failPkg = new ExecutionAssignmentPackage();
        failPkg.setExecutionId(failExecutionId);
        failPkg.setProjectId(projectId);
        failPkg.setExecutionConfiguration(configDto);

        ExecutionAssignmentPackage.TestStepPayloadDto failStep1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        failStep1.setId("step-nav-fail");
        failStep1.setName("Navigate to Dropdown Page");
        failStep1.setAction("OPEN_URL");
        failStep1.setTargetUrl(targetTestUrl);

        ExecutionAssignmentPackage.TestStepPayloadDto failStep2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        failStep2.setId("step-select-missing");
        failStep2.setName("Select Missing Option");
        failStep2.setAction("SELECT_CUSTOM_OPTION");
        failStep2.setParameters(Map.of("triggerObjectId", "obj-grid-cust-trig", "optionObjectId", "obj-missing-opt"));

        ExecutionAssignmentPackage.TestCasePayloadDto failTestCaseDto = new ExecutionAssignmentPackage.TestCasePayloadDto();
        failTestCaseDto.setId("tc-dropdown-fail");
        failTestCaseDto.setName("Custom Dropdown Failure Test");
        failTestCaseDto.setSteps(List.of(failStep1, failStep2));
        failPkg.setTestCase(failTestCaseDto);
        failPkg.setTestObjects(Map.of("obj-grid-cust-trig", objTrigger)); // obj-missing-opt is deliberately omitted

        dispatchService.enqueueExecution(failExecutionId, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium", failPkg);

        // Worker polls fail assignment
        HttpRequest failPollReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                .build();
        HttpResponse<String> failPollResp = httpClient.send(failPollReq, HttpResponse.BodyHandlers.ofString());
        WorkerAssignmentPollResponseDto failPollDto = objectMapper.readValue(failPollResp.body(), WorkerAssignmentPollResponseDto.class);
        assertThat(failPollDto.isHasAssignment()).isTrue();
        String failAssignmentId = failPollDto.getAssignment().getAssignmentId();

        // Worker executes fail scenario and reports FAILED
        StepExecutionResult failStepResult = new StepExecutionResult("step-select-missing", 2, "Select Missing Option", ActionType.SELECT_CUSTOM_OPTION);
        failStepResult.setStatus(StepExecutionStatus.FAILED);
        failStepResult.setErrorMessage("Referenced option object ID 'obj-missing-opt' does not exist");
        failStepResult.setClaimGeneration(2L);

        AssignmentCompleteRequestDto failCompReq = new AssignmentCompleteRequestDto();
        failCompReq.setExecutionId(failExecutionId);
        failCompReq.setWorkerIncarnationId(incarnationId);
        failCompReq.setClaimGeneration(2L);
        failCompReq.setStatus("FAILED");
        failCompReq.setStartTime(Instant.now());
        failCompReq.setEndTime(Instant.now());
        failCompReq.setDurationMs(200);
        failCompReq.setCleanupStatus("CLEAN_EXIT");
        failCompReq.setStepResults(List.of(failStepResult));

        HttpRequest failCompHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + failAssignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(failCompReq)))
                .build();
        assertThat(httpClient.send(failCompHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        ExecutionEntity failDbExec = executionRepository.findById(failExecutionId).orElseThrow();
        assertThat(failDbExec.getStatus()).isEqualTo(ExecutionStatus.FAILED);
    }

    @Test
    @DisplayName("Distributed Representative Execution Matrix for Phase 1 Form Controls")
    void testDistributedRepresentativeFormControlsExecution() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-form-e2e-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String executionId = "exec-form-e2e-" + UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-form-exec";
        String targetTestUrl = "http://127.0.0.1:" + localWebPort + "/form-controls.html";

        // 1. Worker registers and acquires session token
        String sessionToken = registerWorker(workerId, incarnationId);
        assertThat(sessionToken).startsWith("owk_sess_");

        // Worker heartbeat activates worker to ONLINE
        WorkerHeartbeatRequestDto hbDto = new WorkerHeartbeatRequestDto(incarnationId, 0, Collections.emptyMap());
        HttpRequest hbHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbDto)))
                .build();
        assertThat(httpClient.send(hbHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 2. Control plane sets up Project and Execution with Representative Form Control Steps
        ProjectEntity project = getOrCreateProject(projectId);
        ExecutionEntity executionEntity = new ExecutionEntity();
        executionEntity.setId(executionId);
        executionEntity.setProject(project);
        executionEntity.setTestCaseId("tc-form-grid-1");
        executionEntity.setTestCaseName("Distributed Form Controls Matrix Test");
        executionEntity.setStatus(ExecutionStatus.QUEUED);
        executionEntity.setStartTime(Instant.now());
        executionEntity.setTotalSteps(20);
        executionEntity.setClaimGeneration(1L);
        executionRepository.saveAndFlush(executionEntity);

        // Build Assignment Package covering all form control categories and ActionTypes
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(executionId);
        pkg.setProjectId(projectId);

        ExecutionAssignmentPackage.ExecutionConfigurationDto configDto = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        configDto.setBrowserEngine("CHROMIUM");
        configDto.setHeadless(true);
        configDto.setTimeoutMs(10000);
        pkg.setExecutionConfiguration(configDto);

        List<ExecutionAssignmentPackage.TestStepPayloadDto> steps = new ArrayList<>();

        // Category 0: Navigation
        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-nav");
        step1.setName("Navigate to Form Controls Page");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl(targetTestUrl);
        steps.add(step1);

        // Category 1: Text replacement mode
        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-text-replace");
        step2.setName("Set Text Replacement Mode");
        step2.setAction("SET_TEXT");
        step2.setTargetObjectId("obj-grid-user");
        step2.setParameters(Map.of("text", "GridReplaced", "append", false, "typingDelayMs", 0));
        steps.add(step2);

        // Category 1b: Text append mode with typing delay
        ExecutionAssignmentPackage.TestStepPayloadDto step3 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step3.setId("step-text-append");
        step3.setName("Set Text Append Mode with Delay");
        step3.setAction("SET_TEXT");
        step3.setTargetObjectId("obj-grid-user");
        step3.setParameters(Map.of("text", "_Appended", "append", true, "typingDelayMs", 15));
        steps.add(step3);

        // Category 2: Native single-select & multi-select
        ExecutionAssignmentPackage.TestStepPayloadDto step4 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step4.setId("step-sel-single");
        step4.setName("Native Single-Select Canada");
        step4.setAction("SELECT_OPTION");
        step4.setTargetObjectId("obj-grid-country");
        step4.setParameters(Map.of("optionLabel", "Canada"));
        steps.add(step4);

        ExecutionAssignmentPackage.TestStepPayloadDto step5 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step5.setId("step-sel-multi");
        step5.setName("Native Multi-Select Java and TS");
        step5.setAction("SELECT_OPTION");
        step5.setTargetObjectId("obj-grid-skills");
        step5.setParameters(Map.of("optionValues", List.of("java", "ts")));
        steps.add(step5);

        // Category 3: Custom Dropdown
        ExecutionAssignmentPackage.TestStepPayloadDto step6 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step6.setId("step-sel-custom");
        step6.setName("Custom Dropdown Select India");
        step6.setAction("SELECT_CUSTOM_OPTION");
        step6.setParameters(Map.of(
                "triggerObjectId", "obj-grid-cust-trigger",
                "optionObjectId", "obj-grid-cust-opt-india"
        ));
        steps.add(step6);

        // Category 4: Checkbox check & explicit set_checked
        ExecutionAssignmentPackage.TestStepPayloadDto step7 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step7.setId("step-chk");
        step7.setName("Check Terms Checkbox");
        step7.setAction("CHECK");
        step7.setTargetObjectId("obj-grid-terms");
        steps.add(step7);

        ExecutionAssignmentPackage.TestStepPayloadDto step8 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step8.setId("step-set-checked-false");
        step8.setName("Set Checked False Newsletter");
        step8.setAction("SET_CHECKED");
        step8.setTargetObjectId("obj-grid-newsletter");
        step8.setParameters(Map.of("checked", false));
        steps.add(step8);

        // Category 5: Radio button
        ExecutionAssignmentPackage.TestStepPayloadDto step9 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step9.setId("step-radio");
        step9.setName("Select Pro Radio");
        step9.setAction("SELECT_RADIO");
        step9.setTargetObjectId("obj-grid-radio-pro");
        steps.add(step9);

        // Category 6: HTML5 extended controls
        ExecutionAssignmentPackage.TestStepPayloadDto step10 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step10.setId("step-slider");
        step10.setName("Set Slider 75");
        step10.setAction("SET_RANGE_VALUE");
        step10.setTargetObjectId("obj-grid-slider");
        step10.setParameters(Map.of("value", 75));
        steps.add(step10);

        ExecutionAssignmentPackage.TestStepPayloadDto step11 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step11.setId("step-color");
        step11.setName("Set Color #10b981");
        step11.setAction("SET_COLOR");
        step11.setTargetObjectId("obj-grid-color");
        step11.setParameters(Map.of("value", "#10b981"));
        steps.add(step11);

        ExecutionAssignmentPackage.TestStepPayloadDto step12 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step12.setId("step-date");
        step12.setName("Set Date 2026-11-18");
        step12.setAction("SET_DATE_TIME");
        step12.setTargetObjectId("obj-grid-date");
        step12.setParameters(Map.of("value", "2026-11-18"));
        steps.add(step12);

        ExecutionAssignmentPackage.TestStepPayloadDto step13 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step13.setId("step-time");
        step13.setName("Set Time 14:30");
        step13.setAction("SET_DATE_TIME");
        step13.setTargetObjectId("obj-grid-time");
        step13.setParameters(Map.of("value", "14:30", "controlType", "time"));
        steps.add(step13);

        ExecutionAssignmentPackage.TestStepPayloadDto step14 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step14.setId("step-datetime");
        step14.setName("Set DateTime 2026-11-18T14:30");
        step14.setAction("SET_DATE_TIME");
        step14.setTargetObjectId("obj-grid-datetime");
        step14.setParameters(Map.of("value", "2026-11-18T14:30", "controlType", "datetime-local"));
        steps.add(step14);

        // Category 7: Assertions
        ExecutionAssignmentPackage.TestStepPayloadDto step15 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step15.setId("step-ver-chk");
        step15.setName("Verify Terms Checked");
        step15.setAction("VERIFY_CHECKED");
        step15.setTargetObjectId("obj-grid-terms");
        steps.add(step15);

        ExecutionAssignmentPackage.TestStepPayloadDto step16 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step16.setId("step-ver-not-chk");
        step16.setName("Verify Newsletter Not Checked");
        step16.setAction("VERIFY_NOT_CHECKED");
        step16.setTargetObjectId("obj-grid-newsletter");
        steps.add(step16);

        ExecutionAssignmentPackage.TestStepPayloadDto step17 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step17.setId("step-ver-radio-sel");
        step17.setName("Verify Pro Radio Selected");
        step17.setAction("VERIFY_RADIO_SELECTED");
        step17.setTargetObjectId("obj-grid-radio-pro");
        steps.add(step17);

        ExecutionAssignmentPackage.TestStepPayloadDto step18 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step18.setId("step-ver-radio-not-sel");
        step18.setName("Verify Free Radio Not Selected");
        step18.setAction("VERIFY_RADIO_NOT_SELECTED");
        step18.setTargetObjectId("obj-grid-radio-free");
        steps.add(step18);

        ExecutionAssignmentPackage.TestStepPayloadDto step19 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step19.setId("step-ver-sel-single");
        step19.setName("Verify Country Selected CA");
        step19.setAction("VERIFY_SELECTED_OPTION");
        step19.setTargetObjectId("obj-grid-country");
        step19.setParameters(Map.of("expectedValue", "CA"));
        steps.add(step19);

        ExecutionAssignmentPackage.TestStepPayloadDto step20 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step20.setId("step-ver-sel-multi");
        step20.setName("Verify Skills Selected Java and TS");
        step20.setAction("VERIFY_SELECTED_OPTION");
        step20.setTargetObjectId("obj-grid-skills");
        step20.setParameters(Map.of("expectedValues", List.of("java", "ts"), "matchExactOrder", false));
        steps.add(step20);

        ExecutionAssignmentPackage.TestCasePayloadDto testCaseDto = new ExecutionAssignmentPackage.TestCasePayloadDto();
        testCaseDto.setId("tc-form-grid-1");
        testCaseDto.setName("Distributed Form Controls Matrix Test");
        testCaseDto.setSteps(steps);
        pkg.setTestCase(testCaseDto);

        // Build Test Objects Map
        Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objectMap = new HashMap<>();

        objectMap.put("obj-grid-user", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-user", "Username Input",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-username", 1, true, null))));
        objectMap.put("obj-grid-country", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-country", "Country Select",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-country", 1, true, null))));
        objectMap.put("obj-grid-skills", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-skills", "Skills Multi-Select",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-skills", 1, true, null))));
        objectMap.put("obj-grid-cust-trigger", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-cust-trigger", "Custom Dropdown Trigger",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-cust-trigger", 1, true, null))));
        objectMap.put("obj-grid-cust-opt-india", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-cust-opt-india", "Custom Option India",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-opt-india", 1, true, null))));
        objectMap.put("obj-grid-terms", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-terms", "Terms Checkbox",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-chk-terms", 1, true, null))));
        objectMap.put("obj-grid-newsletter", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-newsletter", "Newsletter Checkbox",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-chk-newsletter", 1, true, null))));
        objectMap.put("obj-grid-radio-free", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-radio-free", "Free Radio",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-radio-1", 1, true, null))));
        objectMap.put("obj-grid-radio-pro", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-radio-pro", "Pro Radio",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-radio-2", 1, true, null))));
        objectMap.put("obj-grid-slider", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-slider", "Volume Slider",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-slider", 1, true, null))));
        objectMap.put("obj-grid-color", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-color", "Theme Color",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-color", 1, true, null))));
        objectMap.put("obj-grid-date", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-date", "Date Input",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-date", 1, true, null))));
        objectMap.put("obj-grid-time", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-time", "Time Input",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-time", 1, true, null))));
        objectMap.put("obj-grid-datetime", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-grid-datetime", "DateTime Input",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-datetime", 1, true, null))));

        pkg.setTestObjects(objectMap);

        // Enqueue task into dispatch queue
        dispatchService.enqueueExecution(
                executionId, projectId, null, 100,
                BrowserEngine.CHROMIUM, "chromium", pkg
        );

        // 3. Worker polls for assignment
        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(
                incarnationId, 1, List.of("CHROMIUM"), 5
        );
        HttpRequest pollHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                .build();

        HttpResponse<String> pollHttpResp = httpClient.send(pollHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(pollHttpResp.statusCode()).isEqualTo(200);

        WorkerAssignmentPollResponseDto pollResp = objectMapper.readValue(
                pollHttpResp.body(), WorkerAssignmentPollResponseDto.class
        );
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage claimed = pollResp.getAssignment();
        String assignmentId = claimed.getAssignmentId();
        assertThat(assignmentId).isNotNull();

        // 4. Worker acknowledges assignment
        AssignmentAckRequestDto ackReq = new AssignmentAckRequestDto(incarnationId, executionId, 2L);
        HttpRequest ackHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(ackReq)))
                .build();
        assertThat(httpClient.send(ackHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 5. Worker executes Playwright browser steps resolving form control objects
        List<StepExecutionResult> recordedStepResults = new ArrayList<>();
        long execStartTime = System.currentTimeMillis();

        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
            BrowserContext browserContext = browser.newContext();
            Page page = browserContext.newPage();

            StepExecutor stepExecutor = createStepExecutor(new PlaywrightLocatorResolver(), new NetworkSafetyValidator(true), null);
            Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> workerObjMap = claimed.getTestObjects();

            TestObjectResolver objectResolver = id -> {
                if (id == null || !workerObjMap.containsKey(id)) return null;
                ExecutionAssignmentPackage.TestObjectPayloadDto dto = workerObjMap.get(id);
                TestObject obj = new TestObject();
                obj.setId(dto.getId());
                obj.setName(dto.getName());
                List<TestObjectLocator> locs = new ArrayList<>();
                for (ExecutionAssignmentPackage.LocatorPayloadDto locDto : dto.getLocators()) {
                    locs.add(new TestObjectLocator(null, LocatorStrategy.valueOf(locDto.getStrategy()), locDto.getValue(), locDto.getPriority(), locDto.isEnabled(), locDto.getExact()));
                }
                obj.setLocators(locs);
                return obj;
            };

            List<ExecutionAssignmentPackage.TestStepPayloadDto> claimedSteps = claimed.getTestCase().getSteps();
            for (int i = 0; i < claimedSteps.size(); i++) {
                ExecutionAssignmentPackage.TestStepPayloadDto s = claimedSteps.get(i);
                int stepIdx = i + 1;
                Map<String, Object> params = new HashMap<>();
                if (s.getTargetUrl() != null) params.put("url", s.getTargetUrl());
                if (s.getParameters() != null) params.putAll(s.getParameters());

                TestStep step = new TestStep(s.getId(), s.getName(), ActionType.valueOf(s.getAction()), s.getTargetObjectId(), params);
                StepExecutionResult result = stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIdx, 10000, objectResolver, null);
                result.setClaimGeneration(2L);
                recordedStepResults.add(result);

                // Stream progress telemetry to Control Plane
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

                HttpRequest progHttpReq = HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/progress"))
                        .header("Authorization", "Bearer " + sessionToken)
                        .header("Content-Type", "application/json")
                        .header("X-Worker-Id", workerId)
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(progReq)))
                        .build();

                assertThat(httpClient.send(progHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
            }

            // Verify real browser DOM mutations
            assertThat(page.locator("#grid-username").inputValue()).isEqualTo("GridReplaced_Appended");
            assertThat(page.locator("#grid-country").inputValue()).isEqualTo("CA");
            assertThat(page.locator("#grid-cust-trigger").innerText()).isEqualTo("India");
            assertThat(page.locator("#grid-chk-terms").isChecked()).isTrue();
            assertThat(page.locator("#grid-chk-newsletter").isChecked()).isFalse();
            assertThat(page.locator("#grid-radio-1").isChecked()).isFalse();
            assertThat(page.locator("#grid-radio-2").isChecked()).isTrue();
            assertThat(page.locator("#grid-slider").inputValue()).isEqualTo("75");
            assertThat(page.locator("#grid-color").inputValue()).isEqualTo("#10b981");
            assertThat(page.locator("#grid-date").inputValue()).isEqualTo("2026-11-18");
            assertThat(page.locator("#grid-time").inputValue()).isEqualTo("14:30");
            assertThat(page.locator("#grid-datetime").inputValue()).isEqualTo("2026-11-18T14:30");

            browserContext.close();
            browser.close();
        }

        // 6. Worker completes execution
        long durationMs = System.currentTimeMillis() - execStartTime;
        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setExecutionId(executionId);
        compReq.setWorkerIncarnationId(incarnationId);
        compReq.setClaimGeneration(2L);
        compReq.setStatus("PASSED");
        compReq.setStartTime(Instant.ofEpochMilli(execStartTime));
        compReq.setEndTime(Instant.now());
        compReq.setDurationMs(durationMs);
        compReq.setCleanupStatus("CLEAN_EXIT");
        compReq.setStepResults(recordedStepResults);

        HttpRequest compHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(compReq)))
                .build();

        assertThat(httpClient.send(compHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 7. Verify Control Plane database persistence
        ExecutionEntity execFinal = executionRepository.findById(executionId).orElseThrow();
        assertThat(execFinal.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> dbStepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(executionId);
        assertThat(dbStepResults).hasSize(20);
        for (StepExecutionResultEntity res : dbStepResults) {
            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        }
        assertThat(dbStepResults.get(1).getAction()).isEqualTo(ActionType.SET_TEXT);
        assertThat(dbStepResults.get(2).getAction()).isEqualTo(ActionType.SET_TEXT);
        assertThat(dbStepResults.get(3).getAction()).isEqualTo(ActionType.SELECT_OPTION);
        assertThat(dbStepResults.get(4).getAction()).isEqualTo(ActionType.SELECT_OPTION);
        assertThat(dbStepResults.get(5).getAction()).isEqualTo(ActionType.SELECT_CUSTOM_OPTION);
        assertThat(dbStepResults.get(6).getAction()).isEqualTo(ActionType.CHECK);
        assertThat(dbStepResults.get(7).getAction()).isEqualTo(ActionType.SET_CHECKED);
        assertThat(dbStepResults.get(8).getAction()).isEqualTo(ActionType.SELECT_RADIO);
        assertThat(dbStepResults.get(9).getAction()).isEqualTo(ActionType.SET_RANGE_VALUE);
        assertThat(dbStepResults.get(10).getAction()).isEqualTo(ActionType.SET_COLOR);
        assertThat(dbStepResults.get(11).getAction()).isEqualTo(ActionType.SET_DATE_TIME);
        assertThat(dbStepResults.get(12).getAction()).isEqualTo(ActionType.SET_DATE_TIME);
        assertThat(dbStepResults.get(13).getAction()).isEqualTo(ActionType.SET_DATE_TIME);
        assertThat(dbStepResults.get(14).getAction()).isEqualTo(ActionType.VERIFY_CHECKED);
        assertThat(dbStepResults.get(15).getAction()).isEqualTo(ActionType.VERIFY_NOT_CHECKED);
        assertThat(dbStepResults.get(16).getAction()).isEqualTo(ActionType.VERIFY_RADIO_SELECTED);
        assertThat(dbStepResults.get(17).getAction()).isEqualTo(ActionType.VERIFY_RADIO_NOT_SELECTED);
        assertThat(dbStepResults.get(18).getAction()).isEqualTo(ActionType.VERIFY_SELECTED_OPTION);
        assertThat(dbStepResults.get(19).getAction()).isEqualTo(ActionType.VERIFY_SELECTED_OPTION);

        // 8. Failure scenario: executing assertion failure and reporting diagnostic back to Control Plane
        String failExecutionId = "exec-form-fail-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity failExec = new ExecutionEntity();
        failExec.setId(failExecutionId);
        failExec.setProject(project);
        failExec.setTestCaseId("tc-form-fail");
        failExec.setTestCaseName("Assertion Failure Grid Test");
        failExec.setStatus(ExecutionStatus.QUEUED);
        failExec.setStartTime(Instant.now());
        failExec.setTotalSteps(1);
        failExec.setClaimGeneration(1L);
        executionRepository.saveAndFlush(failExec);

        ExecutionAssignmentPackage failPkg = new ExecutionAssignmentPackage();
        failPkg.setExecutionId(failExecutionId);
        failPkg.setProjectId(projectId);
        failPkg.setExecutionConfiguration(configDto);

        ExecutionAssignmentPackage.TestStepPayloadDto failStep = new ExecutionAssignmentPackage.TestStepPayloadDto();
        failStep.setId("step-ver-fail");
        failStep.setName("Verify Country Mismatch");
        failStep.setAction("VERIFY_SELECTED_OPTION");
        failStep.setTargetObjectId("obj-grid-country");
        failStep.setParameters(Map.of("expectedValue", "FR")); // country is CA

        ExecutionAssignmentPackage.TestCasePayloadDto failTestCaseDto = new ExecutionAssignmentPackage.TestCasePayloadDto();
        failTestCaseDto.setId("tc-form-fail");
        failTestCaseDto.setName("Assertion Failure Grid Test");
        failTestCaseDto.setSteps(List.of(failStep));
        failPkg.setTestCase(failTestCaseDto);
        failPkg.setTestObjects(Map.of("obj-grid-country", objectMap.get("obj-grid-country")));

        dispatchService.enqueueExecution(failExecutionId, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium", failPkg);

        HttpRequest failPollReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                .build();
        HttpResponse<String> failPollResp = httpClient.send(failPollReq, HttpResponse.BodyHandlers.ofString());
        WorkerAssignmentPollResponseDto failPollDto = objectMapper.readValue(failPollResp.body(), WorkerAssignmentPollResponseDto.class);
        assertThat(failPollDto.isHasAssignment()).isTrue();
        String failAssignmentId = failPollDto.getAssignment().getAssignmentId();

        StepExecutionResult failStepResult = new StepExecutionResult("step-ver-fail", 1, "Verify Country Mismatch", ActionType.VERIFY_SELECTED_OPTION);
        failStepResult.setStatus(StepExecutionStatus.FAILED);
        failStepResult.setErrorMessage("Selected option value mismatch. Expected: FR, Actual: CA");
        com.openautomate.model.execution.StepFailureDetails details = new com.openautomate.model.execution.StepFailureDetails();
        details.setErrorCategory("ASSERTION_FAILED");
        details.setExpectedValue("FR");
        details.setActualValue("CA");
        failStepResult.setFailureDetails(details);
        failStepResult.setClaimGeneration(2L);

        AssignmentCompleteRequestDto failCompReq = new AssignmentCompleteRequestDto();
        failCompReq.setExecutionId(failExecutionId);
        failCompReq.setWorkerIncarnationId(incarnationId);
        failCompReq.setClaimGeneration(2L);
        failCompReq.setStatus("FAILED");
        failCompReq.setStartTime(Instant.now());
        failCompReq.setEndTime(Instant.now());
        failCompReq.setDurationMs(150);
        failCompReq.setCleanupStatus("CLEAN_EXIT");
        failCompReq.setStepResults(List.of(failStepResult));

        HttpRequest failCompHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + failAssignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(failCompReq)))
                .build();
        assertThat(httpClient.send(failCompHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        ExecutionEntity failDbExec = executionRepository.findById(failExecutionId).orElseThrow();
        assertThat(failDbExec.getStatus()).isEqualTo(ExecutionStatus.FAILED);

        List<StepExecutionResultEntity> failStepEntities = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(failExecutionId);
        assertThat(failStepEntities).hasSize(1);
        assertThat(failStepEntities.get(0).getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(failStepEntities.get(0).getErrorMessage()).contains("Selected option value mismatch");
    }

    @Test
    @DisplayName("End-to-End Distributed File Upload Execution, Resource Staging, Telemetry, and DB Persistence")
    void testDistributedFileUploadExecutionAndResourceStaging() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-upload-e2e-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String executionId = "exec-upload-e2e-" + UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-upload-exec-" + UUID.randomUUID().toString().substring(0, 6);
        String targetTestUrl = "http://127.0.0.1:" + localWebPort + "/upload-controls.html";

        // 1. Worker registers and acquires session token
        String sessionToken = registerWorker(workerId, incarnationId);
        assertThat(sessionToken).startsWith("owk_sess_");

        // Worker heartbeat activates worker to ONLINE
        WorkerHeartbeatRequestDto hbDto = new WorkerHeartbeatRequestDto(incarnationId, 0, Collections.emptyMap());
        HttpRequest hbHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbDto)))
                .build();
        assertThat(httpClient.send(hbHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 2. Control plane sets up Project and resources on disk
        ProjectEntity project = getOrCreateProject(projectId);
        Path projectDir = Paths.get("/tmp/remote-exec-" + projectId);
        Path projectResourceDir = projectDir.resolve("resources/documents");
        Files.createDirectories(projectResourceDir);
        Path file1 = projectResourceDir.resolve("sample-report.pdf");
        Files.writeString(file1, "PDF Report Content 12345");
        Path file2 = projectResourceDir.resolve("sample-image.png");
        Files.writeString(file2, "PNG Image Content 67890");

        // Create Execution Entity in DB
        ExecutionEntity executionEntity = new ExecutionEntity();
        executionEntity.setId(executionId);
        executionEntity.setProject(project);
        executionEntity.setTestCaseId("tc-upload-grid-1");
        executionEntity.setTestCaseName("Distributed File Upload Test");
        executionEntity.setStatus(ExecutionStatus.QUEUED);
        executionEntity.setStartTime(Instant.now());
        executionEntity.setTotalSteps(4);
        executionEntity.setClaimGeneration(1L);
        executionRepository.saveAndFlush(executionEntity);

        // Build Assignment Package
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(executionId);
        pkg.setProjectId(projectId);

        ExecutionAssignmentPackage.ExecutionConfigurationDto configDto = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        configDto.setBrowserEngine("CHROMIUM");
        configDto.setHeadless(true);
        configDto.setTimeoutMs(15000);
        pkg.setExecutionConfiguration(configDto);

        List<ExecutionAssignmentPackage.TestStepPayloadDto> steps = new ArrayList<>();

        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("s-nav");
        step1.setName("Open Upload Page");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl(targetTestUrl);
        steps.add(step1);

        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("s-up1");
        step2.setName("Single File Upload");
        step2.setAction("UPLOAD_FILE");
        step2.setTargetObjectId("obj-single-file");
        step2.setParameters(Map.of("filePath", "documents/sample-report.pdf"));
        steps.add(step2);

        ExecutionAssignmentPackage.TestStepPayloadDto step3 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step3.setId("s-up2");
        step3.setName("Clear Selection");
        step3.setAction("UPLOAD_FILE");
        step3.setTargetObjectId("obj-single-file");
        step3.setParameters(Map.of("clear", true));
        steps.add(step3);

        ExecutionAssignmentPackage.TestStepPayloadDto step4 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step4.setId("s-up3");
        step4.setName("Multi File Upload");
        step4.setAction("UPLOAD_FILE");
        step4.setTargetObjectId("obj-multi-file");
        step4.setParameters(Map.of("filePaths", List.of("documents/sample-report.pdf", "documents/sample-image.png")));
        steps.add(step4);

        ExecutionAssignmentPackage.TestCasePayloadDto testCaseDto = new ExecutionAssignmentPackage.TestCasePayloadDto();
        testCaseDto.setId("tc-upload-grid-1");
        testCaseDto.setName("Distributed File Upload Test");
        testCaseDto.setSteps(steps);
        pkg.setTestCase(testCaseDto);

        Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objectMap = new HashMap<>();
        objectMap.put("obj-single-file", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-single-file", "Single File Input",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-single-file", 1, true, null))));
        objectMap.put("obj-multi-file", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-multi-file", "Multi File Input",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-multi-file", 1, true, null))));
        pkg.setTestObjects(objectMap);

        // Enqueue execution for Grid dispatch
        dispatchService.enqueueExecution(
                executionId, projectId, null, 100,
                BrowserEngine.CHROMIUM, "chromium", pkg
        );

        // 3. Worker polls and claims assignment
        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(
                incarnationId, 1, List.of("CHROMIUM"), 5
        );
        HttpRequest pollHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                .build();

        HttpResponse<String> pollHttpResp = httpClient.send(pollHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(pollHttpResp.statusCode()).isEqualTo(200);
        WorkerAssignmentPollResponseDto pollResp = objectMapper.readValue(
                pollHttpResp.body(), WorkerAssignmentPollResponseDto.class
        );
        assertThat(pollResp.isHasAssignment()).isTrue();

        ExecutionAssignmentPackage claimed = pollResp.getAssignment();
        String assignmentId = claimed.getAssignmentId();
        assertThat(assignmentId).isNotNull();

        // 4. Worker acknowledges assignment
        AssignmentAckRequestDto ackReq = new AssignmentAckRequestDto(incarnationId, executionId, 2L);
        HttpRequest ackHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(ackReq)))
                .build();
        assertThat(httpClient.send(ackHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 5. Test Control Plane Resource Download Endpoint Security
        // 5a. Valid downloads
        HttpRequest res1Req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/resources?path=documents/sample-report.pdf"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .GET()
                .build();
        HttpResponse<String> res1Resp = httpClient.send(res1Req, HttpResponse.BodyHandlers.ofString());
        assertThat(res1Resp.statusCode()).isEqualTo(200);
        assertThat(res1Resp.body()).isEqualTo("PDF Report Content 12345");

        HttpRequest res2Req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/resources?path=documents/sample-image.png"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .GET()
                .build();
        HttpResponse<String> res2Resp = httpClient.send(res2Req, HttpResponse.BodyHandlers.ofString());
        assertThat(res2Resp.statusCode()).isEqualTo(200);
        assertThat(res2Resp.body()).isEqualTo("PNG Image Content 67890");

        // 5b. Security Traversal Attack rejection
        HttpRequest traversalReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/resources?path=../../etc/passwd"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .GET()
                .build();
        HttpResponse<String> traversalResp = httpClient.send(traversalReq, HttpResponse.BodyHandlers.ofString());
        assertThat(traversalResp.statusCode()).isEqualTo(403);

        // 5c. Missing Resource rejection
        HttpRequest missingReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/resources?path=documents/ghost.pdf"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .GET()
                .build();
        HttpResponse<String> missingResp = httpClient.send(missingReq, HttpResponse.BodyHandlers.ofString());
        assertThat(missingResp.statusCode()).isEqualTo(404);

        // 5d. Double Encoded Traversal rejection
        HttpRequest doubleEncReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/resources?path=%252e%252e%252fetc%2fpasswd"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .GET()
                .build();
        HttpResponse<String> doubleEncResp = httpClient.send(doubleEncReq, HttpResponse.BodyHandlers.ofString());
        assertThat(doubleEncResp.statusCode()).isEqualTo(403);

        // 5e. Wrong worker ID rejection
        HttpRequest wrongWorkerReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/worker-imposter/assignments/" + assignmentId + "/resources?path=documents/sample-report.pdf"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", "worker-imposter")
                .GET()
                .build();
        HttpResponse<String> wrongWorkerResp = httpClient.send(wrongWorkerReq, HttpResponse.BodyHandlers.ofString());
        assertThat(wrongWorkerResp.statusCode()).isEqualTo(401);

        // 6. Worker stages resources locally and executes steps
        Path workerStageDir = Paths.get("/tmp/worker-stage-" + assignmentId + "/resources");
        Path workerDocsDir = workerStageDir.resolve("documents");
        Files.createDirectories(workerDocsDir);
        Files.writeString(workerDocsDir.resolve("sample-report.pdf"), "PDF Report Content 12345");
        Files.writeString(workerDocsDir.resolve("sample-image.png"), "PNG Image Content 67890");

        long execStartTime = System.currentTimeMillis();
        List<StepExecutionResult> recordedStepResults = new ArrayList<>();

        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        ProjectResourcePathValidator nodeValidator = new ProjectResourcePathValidator();
        StepExecutor stepExecutor = createStepExecutor(locatorResolver, validator, nodeValidator);

        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
            BrowserContext browserContext = browser.newContext();
            Page page = browserContext.newPage();

            Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objMap = claimed.getTestObjects();
            TestObjectResolver objectResolver = (objId) -> {
                ExecutionAssignmentPackage.TestObjectPayloadDto dto = objMap.get(objId);
                if (dto == null) return null;
                TestObject obj = new TestObject(dto.getId(), dto.getName(), null);
                List<TestObjectLocator> locs = new ArrayList<>();
                for (ExecutionAssignmentPackage.LocatorPayloadDto locDto : dto.getLocators()) {
                    locs.add(new TestObjectLocator(null, LocatorStrategy.valueOf(locDto.getStrategy()), locDto.getValue(), locDto.getPriority(), locDto.isEnabled(), locDto.getExact()));
                }
                obj.setLocators(locs);
                return obj;
            };

            List<ExecutionAssignmentPackage.TestStepPayloadDto> claimedSteps = claimed.getTestCase().getSteps();
            for (int i = 0; i < claimedSteps.size(); i++) {
                ExecutionAssignmentPackage.TestStepPayloadDto s = claimedSteps.get(i);
                int stepIdx = i + 1;
                Map<String, Object> params = new HashMap<>();
                if (s.getTargetUrl() != null) params.put("url", s.getTargetUrl());
                if (s.getParameters() != null) params.putAll(s.getParameters());

                TestStep step = new TestStep(s.getId(), s.getName(), ActionType.valueOf(s.getAction()), s.getTargetObjectId(), params);
                StepExecutionResult result = stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIdx, 10000, objectResolver, workerStageDir);
                result.setClaimGeneration(2L);
                recordedStepResults.add(result);

                // Stream progress telemetry to Control Plane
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

                HttpRequest progHttpReq = HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/progress"))
                        .header("Authorization", "Bearer " + sessionToken)
                        .header("Content-Type", "application/json")
                        .header("X-Worker-Id", workerId)
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(progReq)))
                        .build();

                assertThat(httpClient.send(progHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
            }

            // Verify real browser DOM mutations
            // Step 2 uploaded sample-report.pdf, then Step 3 cleared it -> single-file input is 0 files
            assertThat((Integer) page.locator("#grid-single-file").evaluate("el => el.files.length")).isEqualTo(0);
            // Step 4 uploaded 2 files to multi-file input
            assertThat((Integer) page.locator("#grid-multi-file").evaluate("el => el.files.length")).isEqualTo(2);
            assertThat((String) page.locator("#grid-multi-file").evaluate("el => el.files[0].name")).isEqualTo("sample-report.pdf");
            assertThat((String) page.locator("#grid-multi-file").evaluate("el => el.files[0].text()")).isEqualTo("PDF Report Content 12345");
            assertThat((String) page.locator("#grid-multi-file").evaluate("el => el.files[1].name")).isEqualTo("sample-image.png");
            assertThat((String) page.locator("#grid-multi-file").evaluate("el => el.files[1].text()")).isEqualTo("PNG Image Content 67890");

            browserContext.close();
            browser.close();
        }

        // 7. Worker completes execution
        long durationMs = System.currentTimeMillis() - execStartTime;
        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setExecutionId(executionId);
        compReq.setWorkerIncarnationId(incarnationId);
        compReq.setClaimGeneration(2L);
        compReq.setStatus("PASSED");
        compReq.setStartTime(Instant.ofEpochMilli(execStartTime));
        compReq.setEndTime(Instant.now());
        compReq.setDurationMs(durationMs);
        compReq.setCleanupStatus("CLEAN_EXIT");
        compReq.setStepResults(recordedStepResults);

        HttpRequest compHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(compReq)))
                .build();

        assertThat(httpClient.send(compHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // 8. Verify Control Plane database persistence
        ExecutionEntity execFinal = executionRepository.findById(executionId).orElseThrow();
        assertThat(execFinal.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> dbStepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(executionId);
        assertThat(dbStepResults).hasSize(4);
        for (StepExecutionResultEntity res : dbStepResults) {
            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        }
        assertThat(dbStepResults.get(1).getAction()).isEqualTo(ActionType.UPLOAD_FILE);
        assertThat(dbStepResults.get(2).getAction()).isEqualTo(ActionType.UPLOAD_FILE);
        assertThat(dbStepResults.get(3).getAction()).isEqualTo(ActionType.UPLOAD_FILE);

        // 8b. Post-completion download attempt must be rejected with HTTP 409 Conflict
        HttpRequest postCompReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/resources?path=documents/sample-report.pdf"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .GET()
                .build();
        HttpResponse<String> postCompResp = httpClient.send(postCompReq, HttpResponse.BodyHandlers.ofString());
        assertThat(postCompResp.statusCode()).isEqualTo(409);

        // Clean up temporary worker staging directory
        try (var s = Files.walk(workerStageDir.getParent())) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (Exception ignored) {}
            });
        } catch (Exception ignored) {}
    }

    @Test
    @DisplayName("End-to-End Distributed Data Provider File Upload Execution with Dynamic Path Resolution")
    void testDistributedDynamicDataProviderFileUploadExecution() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-dp-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String projectId = "proj-dp-" + UUID.randomUUID().toString().substring(0, 6);
        String targetTestUrl = "http://127.0.0.1:" + localWebPort + "/upload-controls.html";

        // Register worker
        String sessionToken = registerWorker(workerId, incarnationId);
        WorkerHeartbeatRequestDto hbDto = new WorkerHeartbeatRequestDto(incarnationId, 0, Collections.emptyMap());
        HttpRequest hbHttpReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbDto)))
                .build();
        assertThat(httpClient.send(hbHttpReq, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // Control plane sets up project files
        ProjectEntity project = getOrCreateProject(projectId);
        Path projectDir = Paths.get("/tmp/remote-exec-" + projectId);
        Path projectResourceDir = projectDir.resolve("resources/documents");
        Files.createDirectories(projectResourceDir);
        Files.writeString(projectResourceDir.resolve("alpha.txt"), "Dynamic Content Alpha");
        Files.writeString(projectResourceDir.resolve("beta.txt"), "Dynamic Content Beta");

        VariableInterpolator interpolator = new VariableInterpolator();
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        ProjectResourcePathValidator nodeValidator = new ProjectResourcePathValidator();
        StepExecutor stepExecutor = createStepExecutor(locatorResolver, validator, nodeValidator);

        // --- Iteration 1 ---
        String execId1 = "exec-dp-1-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity exec1 = new ExecutionEntity();
        exec1.setId(execId1);
        exec1.setProject(project);
        exec1.setTestCaseId("tc-dp-1");
        exec1.setTestCaseName("DP File Upload Iteration 1");
        exec1.setStatus(ExecutionStatus.QUEUED);
        exec1.setStartTime(Instant.now());
        exec1.setTotalSteps(2);
        exec1.setClaimGeneration(1L);
        executionRepository.saveAndFlush(exec1);

        ExecutionAssignmentPackage pkg1 = new ExecutionAssignmentPackage();
        pkg1.setExecutionId(execId1);
        pkg1.setProjectId(projectId);
        pkg1.setDataIterationIndex(1);
        pkg1.setIterationVariables(Map.of("docPath", "documents/alpha.txt"));

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        cfg.setTimeoutMs(15000);
        pkg1.setExecutionConfiguration(cfg);

        List<ExecutionAssignmentPackage.TestStepPayloadDto> steps1 = new ArrayList<>();
        ExecutionAssignmentPackage.TestStepPayloadDto s1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        s1.setId("s-nav");
        s1.setName("Open Upload Page");
        s1.setAction("OPEN_URL");
        s1.setTargetUrl(targetTestUrl);
        steps1.add(s1);

        ExecutionAssignmentPackage.TestStepPayloadDto s2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        s2.setId("s-up");
        s2.setName("Dynamic Upload");
        s2.setAction("UPLOAD_FILE");
        s2.setTargetObjectId("obj-single-file");
        s2.setParameters(Map.of("filePath", "${docPath}"));
        steps1.add(s2);

        pkg1.setTestCase(new ExecutionAssignmentPackage.TestCasePayloadDto("tc-dp-1", "DP Test", steps1));
        pkg1.setTestObjects(Map.of("obj-single-file", new ExecutionAssignmentPackage.TestObjectPayloadDto("obj-single-file", "Single File Input",
                List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-single-file", 1, true, null)))));

        dispatchService.enqueueExecution(execId1, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium", pkg1);

        // Poll & claim
        WorkerAssignmentPollResponseDto pollResp1 = objectMapper.readValue(
                httpClient.send(HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                        .header("Authorization", "Bearer " + sessionToken)
                        .header("Content-Type", "application/json")
                        .header("X-Worker-Id", workerId)
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 5))))
                        .build(), HttpResponse.BodyHandlers.ofString()).body(), WorkerAssignmentPollResponseDto.class);

        assertThat(pollResp1.isHasAssignment()).isTrue();
        String assignId1 = pollResp1.getAssignment().getAssignmentId();
        assertThat(httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignId1 + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(new AssignmentAckRequestDto(incarnationId, execId1, 2L))))
                .build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        // Dynamic interpolation on worker: resolve ${docPath} -> "documents/alpha.txt"
        Map<String, String> rowVars1 = pollResp1.getAssignment().getIterationVariables();
        String resolvedPath1 = interpolator.interpolate("${docPath}", rowVars1, null);
        assertThat(resolvedPath1).isEqualTo("documents/alpha.txt");

        // Validate reference & download over HTTP
        nodeValidator.validateRelativeReference(resolvedPath1);
        HttpResponse<String> dlResp1 = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignId1 + "/resources?path=" + resolvedPath1))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(dlResp1.statusCode()).isEqualTo(200);
        assertThat(dlResp1.body()).isEqualTo("Dynamic Content Alpha");

        Path stageDir1 = Paths.get("/tmp/worker-dp-stage-" + assignId1 + "/resources");
        Path stagedFile1 = stageDir1.resolve(resolvedPath1);
        Files.createDirectories(stagedFile1.getParent());
        Files.writeString(stagedFile1, dlResp1.body());

        // Execute step in Playwright and assert actual browser file name and content
        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
            Page page = browser.newPage();
            page.navigate(targetTestUrl);

            TestObjectResolver objResolver = (id) -> new TestObject("obj-single-file", "Single File Input",
                    List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "#grid-single-file", 1, true, null)));
            TestStep step1 = new TestStep("s-up", "Dynamic Upload", ActionType.UPLOAD_FILE, "obj-single-file", Map.of("filePath", resolvedPath1));
            StepExecutionResult stepRes1 = stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step1, 2, 10000, objResolver, stageDir1);
            assertThat(stepRes1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // Browser-observable verification
            assertThat((String) page.locator("#grid-single-file").evaluate("el => el.files[0].name")).isEqualTo("alpha.txt");
            assertThat((String) page.locator("#grid-single-file").evaluate("el => el.files[0].text()")).isEqualTo("Dynamic Content Alpha");

            browser.close();
        }

        // Complete assignment 1
        AssignmentCompleteRequestDto comp1 = new AssignmentCompleteRequestDto();
        comp1.setExecutionId(execId1);
        comp1.setWorkerIncarnationId(incarnationId);
        comp1.setClaimGeneration(2L);
        comp1.setStatus("PASSED");
        comp1.setStartTime(Instant.now());
        comp1.setEndTime(Instant.now());
        comp1.setDurationMs(500L);
        comp1.setCleanupStatus("CLEAN_EXIT");
        httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignId1 + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(comp1)))
                .build(), HttpResponse.BodyHandlers.ofString());

        // --- Iteration 2 ---
        String execId2 = "exec-dp-2-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity exec2 = new ExecutionEntity();
        exec2.setId(execId2);
        exec2.setProject(project);
        exec2.setTestCaseId("tc-dp-2");
        exec2.setTestCaseName("DP File Upload Iteration 2");
        exec2.setStatus(ExecutionStatus.QUEUED);
        exec2.setStartTime(Instant.now());
        exec2.setTotalSteps(2);
        exec2.setClaimGeneration(1L);
        executionRepository.saveAndFlush(exec2);

        ExecutionAssignmentPackage pkg2 = new ExecutionAssignmentPackage();
        pkg2.setExecutionId(execId2);
        pkg2.setProjectId(projectId);
        pkg2.setDataIterationIndex(2);
        pkg2.setIterationVariables(Map.of("docPath", "documents/beta.txt"));
        pkg2.setExecutionConfiguration(cfg);
        pkg2.setTestCase(new ExecutionAssignmentPackage.TestCasePayloadDto("tc-dp-2", "DP Test", steps1));
        pkg2.setTestObjects(pkg1.getTestObjects());

        dispatchService.enqueueExecution(execId2, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium", pkg2);

        WorkerAssignmentPollResponseDto pollResp2 = objectMapper.readValue(
                httpClient.send(HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                        .header("Authorization", "Bearer " + sessionToken)
                        .header("Content-Type", "application/json")
                        .header("X-Worker-Id", workerId)
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 5))))
                        .build(), HttpResponse.BodyHandlers.ofString()).body(), WorkerAssignmentPollResponseDto.class);

        assertThat(pollResp2.isHasAssignment()).isTrue();
        String assignId2 = pollResp2.getAssignment().getAssignmentId();
        assertThat(httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignId2 + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(new AssignmentAckRequestDto(incarnationId, execId2, 2L))))
                .build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        Map<String, String> rowVars2 = pollResp2.getAssignment().getIterationVariables();
        String resolvedPath2 = interpolator.interpolate("${docPath}", rowVars2, null);
        assertThat(resolvedPath2).isEqualTo("documents/beta.txt");

        nodeValidator.validateRelativeReference(resolvedPath2);
        HttpResponse<String> dlResp2 = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignId2 + "/resources?path=" + resolvedPath2))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(dlResp2.statusCode()).isEqualTo(200);
        assertThat(dlResp2.body()).isEqualTo("Dynamic Content Beta");

        Path stageDir2 = Paths.get("/tmp/worker-dp-stage-" + assignId2 + "/resources");
        Path stagedFile2 = stageDir2.resolve(resolvedPath2);
        Files.createDirectories(stagedFile2.getParent());
        Files.writeString(stagedFile2, dlResp2.body());

        try (Playwright playwright = Playwright.create()) {
            Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
            Page page = browser.newPage();
            page.navigate(targetTestUrl);

            TestObjectResolver objResolver = (id) -> new TestObject("obj-single-file", "Single File Input",
                    List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "#grid-single-file", 1, true, null)));
            TestStep step2 = new TestStep("s-up", "Dynamic Upload", ActionType.UPLOAD_FILE, "obj-single-file", Map.of("filePath", resolvedPath2));
            StepExecutionResult stepRes2 = stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step2, 2, 10000, objResolver, stageDir2);
            assertThat(stepRes2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // Browser-observable verification
            assertThat((String) page.locator("#grid-single-file").evaluate("el => el.files[0].name")).isEqualTo("beta.txt");
            assertThat((String) page.locator("#grid-single-file").evaluate("el => el.files[0].text()")).isEqualTo("Dynamic Content Beta");

            browser.close();
        }

        // Complete assignment 2
        AssignmentCompleteRequestDto comp2 = new AssignmentCompleteRequestDto();
        comp2.setExecutionId(execId2);
        comp2.setWorkerIncarnationId(incarnationId);
        comp2.setClaimGeneration(2L);
        comp2.setStatus("PASSED");
        comp2.setStartTime(Instant.now());
        comp2.setEndTime(Instant.now());
        comp2.setDurationMs(500L);
        comp2.setCleanupStatus("CLEAN_EXIT");
        httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignId2 + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(comp2)))
                .build(), HttpResponse.BodyHandlers.ofString());

        // Cleanup
        try (var s = Files.walk(stageDir1.getParent())) { s.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception ignored) {} }); } catch (Exception ignored) {}
        try (var s = Files.walk(stageDir2.getParent())) { s.sorted(Comparator.reverseOrder()).forEach(p -> { try { Files.deleteIfExists(p); } catch (Exception ignored) {} }); } catch (Exception ignored) {}
    }

    @Test
    @DisplayName("B3-E2E-01: Distributed Advanced Elements Execution: Contenteditable, Rich Text, Calendar Date, Telemetry, and DB Persistence")
    void testDistributedAdvancedElementsExecutionStageB3() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-b3-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String executionId = "exec-b3-" + UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-b3-elements";
        String targetTestUrl = "http://127.0.0.1:" + localWebPort + "/b3-advanced-elements.html";

        // 1. Worker registers and acquires session token
        String sessionToken = registerWorker(workerId, incarnationId);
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
        ProjectEntity project = getOrCreateProject(projectId);
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId(executionId);
        exec.setProject(project);
        exec.setTestCaseId("tc-b3-1");
        exec.setTestCaseName("Distributed Advanced Elements B3 Test");
        exec.setStatus(ExecutionStatus.QUEUED);
        exec.setStartTime(Instant.now());
        exec.setTotalSteps(4);
        exec.setClaimGeneration(1L);
        executionRepository.saveAndFlush(exec);

        // Build execution package
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(executionId);
        pkg.setProjectId(projectId);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        cfg.setTimeoutMs(10000);
        pkg.setExecutionConfiguration(cfg);

        // Step 1: Open URL
        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-b3-1");
        step1.setName("Open Fixture URL");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl(targetTestUrl);

        // Step 2: Contenteditable text replace
        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-b3-2");
        step2.setName("Set Contenteditable Text");
        step2.setAction("SET_CONTENTEDITABLE_TEXT");
        step2.setTargetObjectId("obj-grid-ce");
        step2.setParameters(Map.of("mode", "REPLACE", "text", "Distributed Worker Content"));

        // Step 3: Format Rich Text
        ExecutionAssignmentPackage.TestStepPayloadDto step3 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step3.setId("step-b3-3");
        step3.setName("Format Bold Rich Text");
        step3.setAction("FORMAT_RICH_TEXT");
        step3.setTargetObjectId("obj-grid-tb");
        step3.setParameters(Map.of("command", "BOLD", "selectAll", true));

        // Step 4: Select Calendar Date
        ExecutionAssignmentPackage.TestStepPayloadDto step4 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step4.setId("step-b3-4");
        step4.setName("Select Calendar Date");
        step4.setAction("SELECT_CALENDAR_DATE");
        step4.setTargetObjectId("obj-grid-cal");
        step4.setParameters(Map.of("date", "2026-11-25", "interactionMode", "AUTO"));

        pkg.setTestCase(new ExecutionAssignmentPackage.TestCasePayloadDto("tc-b3-1", "B3 TestCase", List.of(step1, step2, step3, step4)));

        ExecutionAssignmentPackage.TestObjectPayloadDto objCe = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objCe.setId("obj-grid-ce");
        objCe.setName("Grid Contenteditable");
        objCe.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-contenteditable", 1, true, null)));

        ExecutionAssignmentPackage.TestObjectPayloadDto objTb = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objTb.setId("obj-grid-tb");
        objTb.setName("Grid Toolbar Editor");
        objTb.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-toolbar-editor", 1, true, null)));

        ExecutionAssignmentPackage.TestObjectPayloadDto objCal = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objCal.setId("obj-grid-cal");
        objCal.setName("Grid Calendar Input");
        objCal.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-custom-date", 1, true, null)));

        pkg.setTestObjects(Map.of("obj-grid-ce", objCe, "obj-grid-tb", objTb, "obj-grid-cal", objCal));

        // 3. Control Plane queues assignment via PostgreSQL SKIP LOCKED queue
        dispatchService.enqueueExecution(executionId, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium", pkg);

        // 4. Worker polls via HTTP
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

        // 5. Worker acks assignment
        AssignmentAckRequestDto ackDto = new AssignmentAckRequestDto(incarnationId, executionId, 2L);
        HttpResponse<String> ackResp = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(ackDto)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(ackResp.statusCode()).isEqualTo(200);

        // 6. Worker executes steps via StepExecutor and Playwright
        StepExecutor stepExecutor = createStepExecutor(new PlaywrightLocatorResolver(), new NetworkSafetyValidator(true), null);
        Map<String, TestObject> testObjectMap = Map.of(
                "obj-grid-ce", new TestObject("obj-grid-ce", "Grid Contenteditable", List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "#grid-contenteditable", 1, true, null))),
                "obj-grid-tb", new TestObject("obj-grid-tb", "Grid Toolbar Editor", List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "#grid-toolbar-editor", 1, true, null))),
                "obj-grid-cal", new TestObject("obj-grid-cal", "Grid Calendar Input", List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "#grid-custom-date", 1, true, null)))
        );
        TestObjectResolver objResolver = testObjectMap::get;

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            // Step 1: Open URL
            TestStep tStep1 = new TestStep("step-b3-1", "Open Fixture URL", ActionType.OPEN_URL, null, Map.of("url", targetTestUrl));
            StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, projectId, tStep1, 1, 10000, objResolver, null);
            assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 1, tStep1, r1);

            // Step 2: Contenteditable Text
            TestStep tStep2 = new TestStep("step-b3-2", "Set Contenteditable Text", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-grid-ce",
                    Map.of("mode", "REPLACE", "text", "Distributed Worker Content"));
            StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, projectId, tStep2, 2, 10000, objResolver, null);
            assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#grid-contenteditable").innerText().trim()).isEqualTo("Distributed Worker Content");
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 2, tStep2, r2);

            // Step 3: Format Rich Text
            TestStep tStep3 = new TestStep("step-b3-3", "Format Bold Rich Text", ActionType.FORMAT_RICH_TEXT, "obj-grid-tb",
                    Map.of("command", "BOLD", "selectAll", true));
            StepExecutionResult r3 = stepExecutor.executeStep(sessionContext, projectId, tStep3, 3, 10000, objResolver, null);
            assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#grid-toolbar-editor").innerHTML()).contains("<b>");
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 3, tStep3, r3);

            // Step 4: Select Calendar Date
            TestStep tStep4 = new TestStep("step-b3-4", "Select Calendar Date", ActionType.SELECT_CALENDAR_DATE, "obj-grid-cal",
                    Map.of("date", "2026-11-25", "interactionMode", "AUTO"));
            StepExecutionResult r4 = stepExecutor.executeStep(sessionContext, projectId, tStep4, 4, 10000, objResolver, null);
            assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#grid-custom-date").inputValue()).isEqualTo("2026-11-25");
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 4, tStep4, r4);
        }

        // 8. Worker posts completion
        AssignmentCompleteRequestDto compDto = new AssignmentCompleteRequestDto();
        compDto.setExecutionId(executionId);
        compDto.setWorkerIncarnationId(incarnationId);
        compDto.setClaimGeneration(2L);
        compDto.setStatus("PASSED");
        compDto.setStartTime(Instant.now());
        compDto.setEndTime(Instant.now());
        compDto.setDurationMs(400L);
        compDto.setCleanupStatus("CLEAN_EXIT");
        HttpResponse<String> compResp = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(compDto)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(compResp.statusCode()).isEqualTo(200);

        // 9. Verify Control Plane DB Persistence
        ExecutionEntity savedExec = executionRepository.findById(executionId).orElseThrow();
        assertThat(savedExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> stepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(executionId);
        assertThat(stepResults).hasSize(4);
        assertThat(stepResults.stream().allMatch(s -> s.getStatus() == StepExecutionStatus.PASSED)).isTrue();

        // 10. Verify Stale Heartbeat Claim Fencing
        AssignmentCompleteRequestDto staleComp = new AssignmentCompleteRequestDto();
        staleComp.setExecutionId(executionId);
        staleComp.setWorkerIncarnationId(incarnationId);
        staleComp.setClaimGeneration(1L); // Stale generation
        staleComp.setStatus("PASSED");
        HttpResponse<String> staleResp = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(staleComp)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(staleResp.statusCode()).isGreaterThanOrEqualTo(400);

        // 11. Verify Failure Propagation: Disabled Date Rejection leads to terminal failure
        String failExecId = "exec-b3-fail-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity failExec = new ExecutionEntity();
        failExec.setId(failExecId);
        failExec.setProject(project);
        failExec.setTestCaseId("tc-b3-fail");
        failExec.setTestCaseName("Disabled Date Failure Test");
        failExec.setStatus(ExecutionStatus.QUEUED);
        failExec.setStartTime(Instant.now());
        failExec.setTotalSteps(2);
        failExec.setClaimGeneration(1L);
        executionRepository.saveAndFlush(failExec);

        ExecutionAssignmentPackage failPkg = new ExecutionAssignmentPackage();
        failPkg.setExecutionId(failExecId);
        failPkg.setProjectId(projectId);
        failPkg.setExecutionConfiguration(cfg);

        ExecutionAssignmentPackage.TestStepPayloadDto failStep1 = step1;
        ExecutionAssignmentPackage.TestStepPayloadDto failStep2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        failStep2.setId("step-b3-fail-2");
        failStep2.setName("Select Disabled Date Cell");
        failStep2.setAction("SELECT_CALENDAR_DATE");
        failStep2.setTargetObjectId("obj-grid-cal");
        failStep2.setParameters(Map.of("date", "2026-11-15", "interactionMode", "AUTO")); // Disabled date!

        failPkg.setTestCase(new ExecutionAssignmentPackage.TestCasePayloadDto("tc-b3-fail", "Fail TC", List.of(failStep1, failStep2)));
        failPkg.setTestObjects(Map.of("obj-grid-cal", objCal));

        dispatchService.enqueueExecution(failExecId, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium", failPkg);

        WorkerAssignmentPollResponseDto failPoll = objectMapper.readValue(
                httpClient.send(HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                        .header("Authorization", "Bearer " + sessionToken)
                        .header("Content-Type", "application/json")
                        .header("X-Worker-Id", workerId)
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                        .build(), HttpResponse.BodyHandlers.ofString()).body(), WorkerAssignmentPollResponseDto.class);
        assertThat(failPoll.isHasAssignment()).isTrue();
        String failAssignId = failPoll.getAssignment().getAssignmentId();

        // Ack
        httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + failAssignId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(new AssignmentAckRequestDto(incarnationId, failExecId, 2L))))
                .build(), HttpResponse.BodyHandlers.ofString());

        // Execute: step 2 must fail with [DATE_DISABLED]
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestStep tStep1 = new TestStep("step-b3-1", "Open Fixture URL", ActionType.OPEN_URL, null, Map.of("url", targetTestUrl));
            StepExecutionResult step1Res = stepExecutor.executeStep(sessionContext, projectId, tStep1, 1, 10000, objResolver, null);
            sendProgress(baseUrl, workerId, sessionToken, failAssignId, failExecId, incarnationId, 1, tStep1, step1Res);

            TestStep disabledDateStep = new TestStep("step-b3-fail-2", "Select Disabled Date", ActionType.SELECT_CALENDAR_DATE, "obj-grid-cal",
                    Map.of("date", "2026-11-15", "interactionMode", "AUTO"));
            StepExecutionResult failRes = stepExecutor.executeStep(sessionContext, projectId, disabledDateStep, 2, 10000, objResolver, null);
            assertThat(failRes.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(failRes.getErrorMessage()).contains("[DATE_DISABLED]");
            sendProgress(baseUrl, workerId, sessionToken, failAssignId, failExecId, incarnationId, 2, disabledDateStep, failRes);

            AssignmentCompleteRequestDto failComp = new AssignmentCompleteRequestDto();
            failComp.setExecutionId(failExecId);
            failComp.setWorkerIncarnationId(incarnationId);
            failComp.setClaimGeneration(2L);
            failComp.setStatus("FAILED");
            failComp.setErrorMessage(failRes.getErrorMessage());
            failComp.setStartTime(Instant.now());
            failComp.setEndTime(Instant.now());
            failComp.setDurationMs(200L);
            failComp.setCleanupStatus("CLEAN_EXIT");
            httpClient.send(HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + failAssignId + "/complete"))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("X-Worker-Id", workerId)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(failComp)))
                    .build(), HttpResponse.BodyHandlers.ofString());
        }

        // Verify failure persisted in DB
        ExecutionEntity savedFailExec = executionRepository.findById(failExecId).orElseThrow();
        assertThat(savedFailExec.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(savedFailExec.getErrorMessage()).contains("[DATE_DISABLED]");
    }

    @Test
    @DisplayName("Stage B4: Distributed Worker Execution for Table, Tree, and Virtualized List")
    void testDistributedAdvancedElementsExecutionStageB4() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-b4-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String executionId = "exec-b4-" + UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-b4-elements";
        String targetTestUrl = "http://127.0.0.1:" + localWebPort + "/b4-advanced-elements.html";

        // 1. Worker registers and acquires session token
        String sessionToken = registerWorker(workerId, incarnationId);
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
        ProjectEntity project = getOrCreateProject(projectId);
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId(executionId);
        exec.setProject(project);
        exec.setTestCaseId("tc-b4-1");
        exec.setTestCaseName("Distributed Advanced Elements B4 Test");
        exec.setStatus(ExecutionStatus.QUEUED);
        exec.setStartTime(Instant.now());
        exec.setTotalSteps(5);
        exec.setClaimGeneration(1L);
        executionRepository.saveAndFlush(exec);

        // Build execution package
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(executionId);
        pkg.setProjectId(projectId);

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        cfg.setTimeoutMs(10000);
        pkg.setExecutionConfiguration(cfg);

        // Step 1: Open URL
        ExecutionAssignmentPackage.TestStepPayloadDto step1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step1.setId("step-b4-1");
        step1.setName("Open Fixture URL");
        step1.setAction("OPEN_URL");
        step1.setTargetUrl(targetTestUrl);

        // Step 2: Table Cell Inline Edit and Commit
        ExecutionAssignmentPackage.TestStepPayloadDto step2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step2.setId("step-b4-2");
        step2.setName("Edit and Commit Table Cell");
        step2.setAction("INTERACT_TABLE_CELL");
        step2.setTargetObjectId("obj-grid-tbl");
        step2.setParameters(Map.of("rowIndex", 0, "columnHeader", "Role", "operation", "SET_VALUE", "cellValue", "SuperAdmin", "commitMode", "ENTER"));

        // Step 3: Expand Tree Node
        ExecutionAssignmentPackage.TestStepPayloadDto step3 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step3.setId("step-b4-3");
        step3.setName("Expand Tree Node");
        step3.setAction("EXPAND_TREE_NODE");
        step3.setTargetObjectId("obj-grid-tree");
        step3.setParameters(Map.of("nodePath", "Engineering", "desiredState", "EXPAND"));

        // Step 4: Select Tree Node
        ExecutionAssignmentPackage.TestStepPayloadDto step4 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step4.setId("step-b4-4");
        step4.setName("Select Tree Node");
        step4.setAction("SELECT_TREE_NODE");
        step4.setTargetObjectId("obj-grid-tree");
        step4.setParameters(Map.of("nodePath", "Engineering > Backend Platform", "selectionMode", "SINGLE"));

        // Step 5: Scroll To Virtual Item
        ExecutionAssignmentPackage.TestStepPayloadDto step5 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        step5.setId("step-b4-5");
        step5.setName("Scroll To Virtual Item");
        step5.setAction("SCROLL_TO_VIRTUAL_ITEM");
        step5.setTargetObjectId("obj-grid-vlist");
        step5.setParameters(Map.of("targetText", "Item #45", "direction", "DOWN", "alignment", "CENTER"));

        pkg.setTestCase(new ExecutionAssignmentPackage.TestCasePayloadDto("tc-b4-1", "B4 TestCase", List.of(step1, step2, step3, step4, step5)));

        ExecutionAssignmentPackage.TestObjectPayloadDto objTbl = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objTbl.setId("obj-grid-tbl");
        objTbl.setName("Grid Users Table");
        objTbl.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-users-table", 1, true, null)));

        ExecutionAssignmentPackage.TestObjectPayloadDto objTree = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objTree.setId("obj-grid-tree");
        objTree.setName("Grid Org Tree");
        objTree.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-org-tree", 1, true, null)));

        ExecutionAssignmentPackage.TestObjectPayloadDto objVlist = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        objVlist.setId("obj-grid-vlist");
        objVlist.setName("Grid Virtual Container");
        objVlist.setLocators(List.of(new ExecutionAssignmentPackage.LocatorPayloadDto("CSS", "#grid-virtual-container", 1, true, null)));

        pkg.setTestObjects(Map.of("obj-grid-tbl", objTbl, "obj-grid-tree", objTree, "obj-grid-vlist", objVlist));

        // 3. Control Plane queues assignment via PostgreSQL SKIP LOCKED queue
        dispatchService.enqueueExecution(executionId, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium", pkg);

        // 4. Worker polls via HTTP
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

        // 5. Worker acks assignment
        AssignmentAckRequestDto ackDto = new AssignmentAckRequestDto(incarnationId, executionId, 2L);
        HttpResponse<String> ackResp = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(ackDto)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(ackResp.statusCode()).isEqualTo(200);

        // 6. Worker executes steps via StepExecutor and Playwright
        StepExecutor stepExecutor = createStepExecutor(new PlaywrightLocatorResolver(), new NetworkSafetyValidator(true), null);
        Map<String, TestObject> testObjectMap = Map.of(
                "obj-grid-tbl", new TestObject("obj-grid-tbl", "Grid Users Table", List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "#grid-users-table", 1, true, null))),
                "obj-grid-tree", new TestObject("obj-grid-tree", "Grid Org Tree", List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "#grid-org-tree", 1, true, null))),
                "obj-grid-vlist", new TestObject("obj-grid-vlist", "Grid Virtual Container", List.of(new TestObjectLocator(null, LocatorStrategy.CSS, "#grid-virtual-container", 1, true, null)))
        );
        TestObjectResolver objResolver = testObjectMap::get;

        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            // Step 1: Open URL
            TestStep tStep1 = new TestStep("step-b4-1", "Open Fixture URL", ActionType.OPEN_URL, null, Map.of("url", targetTestUrl));
            StepExecutionResult r1 = stepExecutor.executeStep(sessionContext, projectId, tStep1, 1, 10000, objResolver, null);
            assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 1, tStep1, r1);

            // Step 2: Table Cell Inline Edit and Commit
            TestStep tStep2 = new TestStep("step-b4-2", "Edit and Commit Table Cell", ActionType.INTERACT_TABLE_CELL, "obj-grid-tbl",
                    Map.of("rowIndex", 0, "columnHeader", "Role", "operation", "SET_VALUE", "cellValue", "SuperAdmin", "commitMode", "ENTER"));
            StepExecutionResult r2 = stepExecutor.executeStep(sessionContext, projectId, tStep2, 2, 10000, objResolver, null);
            assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#grid-users-table tbody tr").first().locator("td.role-cell").innerText().trim()).isEqualTo("SuperAdmin");
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 2, tStep2, r2);

            // Step 3: Expand Tree Node
            TestStep tStep3 = new TestStep("step-b4-3", "Expand Tree Node", ActionType.EXPAND_TREE_NODE, "obj-grid-tree",
                    Map.of("nodePath", "Engineering", "desiredState", "EXPAND"));
            StepExecutionResult r3 = stepExecutor.executeStep(sessionContext, projectId, tStep3, 3, 10000, objResolver, null);
            assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#tree-dept-engineering").getAttribute("aria-expanded")).isEqualTo("true");
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 3, tStep3, r3);

            // Step 4: Select Tree Node
            TestStep tStep4 = new TestStep("step-b4-4", "Select Tree Node", ActionType.SELECT_TREE_NODE, "obj-grid-tree",
                    Map.of("nodePath", "Engineering > Backend Platform", "selectionMode", "SINGLE"));
            StepExecutionResult r4 = stepExecutor.executeStep(sessionContext, projectId, tStep4, 4, 10000, objResolver, null);
            assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#tree-team-backend").getAttribute("aria-selected")).isEqualTo("true");
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 4, tStep4, r4);

            // Step 5: Scroll To Virtual Item
            TestStep tStep5 = new TestStep("step-b4-5", "Scroll To Virtual Item", ActionType.SCROLL_TO_VIRTUAL_ITEM, "obj-grid-vlist",
                    Map.of("targetText", "Item #45", "direction", "DOWN", "alignment", "CENTER"));
            StepExecutionResult r5 = stepExecutor.executeStep(sessionContext, projectId, tStep5, 5, 10000, objResolver, null);
            assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#grid-virtual-container").getByText("Item #45").isVisible()).isTrue();
            sendProgress(baseUrl, workerId, sessionToken, assignmentId, executionId, incarnationId, 5, tStep5, r5);
        }

        // 8. Worker posts completion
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

        // 9. Verify Control Plane DB Persistence
        ExecutionEntity savedExec = executionRepository.findById(executionId).orElseThrow();
        assertThat(savedExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> stepResults = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(executionId);
        assertThat(stepResults).hasSize(5);
        assertThat(stepResults.stream().allMatch(s -> s.getStatus() == StepExecutionStatus.PASSED)).isTrue();

        // 10. Verify Stale Heartbeat Claim Fencing
        AssignmentCompleteRequestDto staleComp = new AssignmentCompleteRequestDto();
        staleComp.setExecutionId(executionId);
        staleComp.setWorkerIncarnationId(incarnationId);
        staleComp.setClaimGeneration(1L); // Stale generation
        staleComp.setStatus("PASSED");
        HttpResponse<String> staleResp = httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + assignmentId + "/complete"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(staleComp)))
                .build(), HttpResponse.BodyHandlers.ofString());
        assertThat(staleResp.statusCode()).isGreaterThanOrEqualTo(400);

        // 11. Verify Failure Propagation: Non-existent Table Row leads to terminal failure
        String failExecId = "exec-b4-fail-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity failExec = new ExecutionEntity();
        failExec.setId(failExecId);
        failExec.setProject(project);
        failExec.setTestCaseId("tc-b4-fail");
        failExec.setTestCaseName("Non-existent Table Row Failure Test");
        failExec.setStatus(ExecutionStatus.QUEUED);
        failExec.setStartTime(Instant.now());
        failExec.setTotalSteps(2);
        failExec.setClaimGeneration(1L);
        executionRepository.saveAndFlush(failExec);

        ExecutionAssignmentPackage failPkg = new ExecutionAssignmentPackage();
        failPkg.setExecutionId(failExecId);
        failPkg.setProjectId(projectId);
        failPkg.setExecutionConfiguration(cfg);

        ExecutionAssignmentPackage.TestStepPayloadDto failStep1 = step1;
        ExecutionAssignmentPackage.TestStepPayloadDto failStep2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        failStep2.setId("step-b4-fail-2");
        failStep2.setName("Interact Nonexistent Table Row");
        failStep2.setAction("INTERACT_TABLE_CELL");
        failStep2.setTargetObjectId("obj-grid-tbl");
        failStep2.setParameters(Map.of("rowIndex", 99, "columnHeader", "Role", "operation", "CLICK"));

        failPkg.setTestCase(new ExecutionAssignmentPackage.TestCasePayloadDto("tc-b4-fail", "Fail TC", List.of(failStep1, failStep2)));
        failPkg.setTestObjects(Map.of("obj-grid-tbl", objTbl));

        dispatchService.enqueueExecution(failExecId, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium", failPkg);

        WorkerAssignmentPollResponseDto failPoll = objectMapper.readValue(
                httpClient.send(HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                        .header("Authorization", "Bearer " + sessionToken)
                        .header("Content-Type", "application/json")
                        .header("X-Worker-Id", workerId)
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                        .build(), HttpResponse.BodyHandlers.ofString()).body(), WorkerAssignmentPollResponseDto.class);
        assertThat(failPoll.isHasAssignment()).isTrue();
        String failAssignId = failPoll.getAssignment().getAssignmentId();

        // Ack
        httpClient.send(HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + failAssignId + "/ack"))
                .header("Authorization", "Bearer " + sessionToken)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(new AssignmentAckRequestDto(incarnationId, failExecId, 2L))))
                .build(), HttpResponse.BodyHandlers.ofString());

        // Execute: step 2 must fail with [TABLE_ROW_NOT_FOUND]
        try (Playwright playwright = Playwright.create();
             Browser browser = playwright.chromium().launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true))) {
            Page page = browser.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestStep tStep1 = new TestStep("step-b4-1", "Open Fixture URL", ActionType.OPEN_URL, null, Map.of("url", targetTestUrl));
            StepExecutionResult step1Res = stepExecutor.executeStep(sessionContext, projectId, tStep1, 1, 10000, objResolver, null);
            sendProgress(baseUrl, workerId, sessionToken, failAssignId, failExecId, incarnationId, 1, tStep1, step1Res);

            TestStep failStep = new TestStep("step-b4-fail-2", "Interact Table Row 99", ActionType.INTERACT_TABLE_CELL, "obj-grid-tbl",
                    Map.of("rowIndex", 99, "columnHeader", "Role", "operation", "CLICK"));
            StepExecutionResult failRes = stepExecutor.executeStep(sessionContext, projectId, failStep, 2, 10000, objResolver, null);
            assertThat(failRes.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(failRes.getErrorMessage()).contains("[TABLE_ROW_NOT_FOUND]");
            sendProgress(baseUrl, workerId, sessionToken, failAssignId, failExecId, incarnationId, 2, failStep, failRes);

            // Failure Propagation 2: Virtualized Search Item Not Found / Budget Exhausted
            TestStep failVirtStep = new TestStep("step-b4-fail-virt", "Scroll to Missing Virtual Item", ActionType.SCROLL_TO_VIRTUAL_ITEM, "obj-grid-vlist",
                    Map.of("targetText", "Item #999", "direction", "DOWN", "maxScrollIterations", 2, "scrollDelta", 100));
            StepExecutionResult failVirtRes = stepExecutor.executeStep(sessionContext, projectId, failVirtStep, 3, 5000, objResolver, null);
            assertThat(failVirtRes.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(failVirtRes.getErrorMessage()).contains("[VIRTUAL_SEARCH_BUDGET_EXHAUSTED]");

            AssignmentCompleteRequestDto failComp = new AssignmentCompleteRequestDto();
            failComp.setExecutionId(failExecId);
            failComp.setWorkerIncarnationId(incarnationId);
            failComp.setClaimGeneration(2L);
            failComp.setStatus("FAILED");
            failComp.setErrorMessage(failRes.getErrorMessage());
            failComp.setStartTime(Instant.now());
            failComp.setEndTime(Instant.now());
            failComp.setDurationMs(200L);
            failComp.setCleanupStatus("CLEAN_EXIT");
            httpClient.send(HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/" + failAssignId + "/complete"))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("X-Worker-Id", workerId)
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(failComp)))
                    .build(), HttpResponse.BodyHandlers.ofString());
        }

        // Verify failure persisted in DB
        ExecutionEntity savedFailExec = executionRepository.findById(failExecId).orElseThrow();
        assertThat(savedFailExec.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(savedFailExec.getErrorMessage()).contains("[TABLE_ROW_NOT_FOUND]");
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

        HttpResponse<String> progHttpResp = httpClient.send(progHttpReq, HttpResponse.BodyHandlers.ofString());
        assertThat(progHttpResp.statusCode()).isEqualTo(200);
    }
}
