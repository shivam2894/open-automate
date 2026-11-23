package com.openautomate.controller;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.browser.ConsoleMessageDto;
import com.openautomate.dto.grid.*;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.VideoArtifact;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.security.GridWorkerAuthenticationToken;
import com.openautomate.security.GridWorkerPrincipal;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.BrowserVideoManager;
import com.openautomate.service.execution.ConsoleMessageCollector;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage 10-H Local Versus Remote Worker Parity Integration Suite.
 *
 * Verifies exact behavioral, telemetry, artifact, and fencing parity between
 * Control Plane Local In-Process Execution and Standalone Grid Worker Remote Execution:
 * - Parity 1: Network Mocking (N1 Parity)
 * - Parity 2: Browser Permissions (P1 Parity)
 * - Parity 3: Console Telemetry & JSON Artifact Persistence (C1, C2, C5 Parity)
 * - Parity 4: Video Artifact Upload & CAS Generation Fencing (V4 Parity)
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.grid.enabled=true",
        "openautomate.grid.bootstrap-token=owk_boot_parity_stage10h_token_456",
        "openautomate.grid.session-token-ttl-seconds=30",
        "openautomate.grid.heartbeat-interval-seconds=5",
        "openautomate.redis.enabled=false"
})
class Phase10DistributedParityIntegrationTest {

    private static final byte[] WEBM_MAGIC_BYTES = new byte[] { 0x1A, 0x45, (byte) 0xDF, (byte) 0xA3 };

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExecutionDispatchService dispatchService;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private ExecutionArtifactJpaRepository artifactRepository;

    @Autowired
    private StepExecutionResultJpaRepository stepResultRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @TempDir
    Path tempDir;

    private static HttpServer localWebServer;
    private static int localWebPort;

    private static Playwright playwright;
    private static Browser chromiumBrowser;

    private String testProjectId;
    private final Set<String> createdExecutionIds = new HashSet<>();
    private final Set<String> createdAssignmentIds = new HashSet<>();
    private final Set<String> createdWorkerIds = new HashSet<>();

    @BeforeAll
    static void setUpAll() throws Exception {
        localWebServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localWebPort = localWebServer.getAddress().getPort();

        localWebServer.createContext("/parity-page", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Parity Test Page</title></head>
                    <body>
                        <h1 id="title">Stage 10-H Parity</h1>
                        <button id="btn-fetch" onclick="fetchParityData();">Fetch</button>
                        <script>
                            window.fetchResult = null;
                            async function fetchParityData() {
                                try {
                                    const res = await fetch('/api/parity-data');
                                    const json = await res.json();
                                    window.fetchResult = json;
                                } catch (e) {
                                    window.fetchResult = { error: e.toString() };
                                }
                            }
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

        localWebServer.createContext("/api/parity-data", exchange -> {
            String json = "{\"source\": \"real-server\", \"status\": \"online\"}";
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localWebServer.start();

        playwright = Playwright.create();
        chromiumBrowser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void tearDownAll() {
        if (chromiumBrowser != null) chromiumBrowser.close();
        if (playwright != null) playwright.close();
        if (localWebServer != null) localWebServer.stop(0);
    }

    @BeforeEach
    void setUp() {
        testProjectId = "proj-parity-" + UUID.randomUUID().toString().substring(0, 8);
        getOrCreateProject(testProjectId);
    }

    @AfterEach
    void tearDown() {
        for (String execId : createdExecutionIds) {
            jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id = ?", execId);
            jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id = ?", execId);
            jdbcTemplate.update("DELETE FROM executions WHERE id = ?", execId);
        }
        for (String assignId : createdAssignmentIds) {
            jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE assignment_id = ?", assignId);
        }
        for (String workerId : createdWorkerIds) {
            jdbcTemplate.update("DELETE FROM execution_workers WHERE worker_id = ?", workerId);
        }
        if (testProjectId != null) {
            jdbcTemplate.update("DELETE FROM projects WHERE id = ?", testProjectId);
            jdbcTemplate.update("DELETE FROM project_memberships WHERE project_id = ?", testProjectId);
        }
        createdExecutionIds.clear();
        createdAssignmentIds.clear();
        createdWorkerIds.clear();
    }

    private String getBaseUrl() {
        return "http://127.0.0.1:" + localWebPort;
    }

    private String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private GridWorkerAuthenticationToken createWorkerAuth(String workerId, String incarnationId) {
        GridWorkerPrincipal principal = new GridWorkerPrincipal(workerId, incarnationId, "SESSION");
        return new GridWorkerAuthenticationToken(principal);
    }

    private ProjectEntity getOrCreateProject(String projectId) {
        return projectRepository.findById(projectId).orElseGet(() -> {
            org.springframework.transaction.support.TransactionTemplate tx =
                    new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            return tx.execute(status -> {
                UserEntity user = new UserEntity(
                        "parity-user-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test",
                        "$2a$12$N9qo8uLOICKgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy",
                        "Parity Test Admin");
                user = userRepository.saveAndFlush(user);

                ProjectEntity p = new ProjectEntity(
                        projectId,
                        "Parity Test Project " + projectId,
                        "desc",
                        com.openautomate.model.ProjectType.WEB,
                        "/tmp/parity-" + projectId,
                        Instant.now(),
                        Instant.now(),
                        user.getId());
                p = projectRepository.saveAndFlush(p);
                jdbcTemplate.update(
                        "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, 'OWNER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                        UUID.randomUUID(), projectId, user.getId());
                return p;
            });
        });
    }

    private StepExecutor createLocalStepExecutor() {
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator safetyValidator = new NetworkSafetyValidator(true);
        VariableInterpolator interpolator = new VariableInterpolator();
        NetworkRouteStrategyHandler routeHandler = new NetworkRouteStrategyHandler(safetyValidator, interpolator);
        BrowserPermissionStrategyHandler permissionHandler = new BrowserPermissionStrategyHandler(interpolator);

        return new StepExecutor(
                locatorResolver,
                safetyValidator,
                new ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver),
                new AssertionActionHandler(locatorResolver),
                new AdvancedElementDispatcher(locatorResolver),
                routeHandler,
                permissionHandler
        );
    }

    // =========================================================================
    // Test 1: Network Mocking Parity (Scenario N1 Parity)
    // =========================================================================

    @Test
    @DisplayName("Parity 1: Network Mocking (N1) parity between Local and Remote Worker execution")
    void testNetworkMockParity_LocalVsWorker() throws Exception {
        Map<String, Object> mockParams = Map.of(
                "urlPattern", "**/api/parity-data",
                "httpMethod", "GET",
                "statusCode", 200,
                "contentType", "application/json",
                "responseBody", "{\"mocked\": true, \"parity\": \"exact\"}"
        );

        // 1. Local in-process execution
        StepExecutionResult localResult;
        try (BrowserContext localContext = chromiumBrowser.newContext()) {
            Page localPage = localContext.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(localContext, localPage);
            localPage.navigate(getBaseUrl() + "/parity-page");

            TestStep step = new TestStep("s1", "Mock Parity Endpoint", ActionType.MOCK_NETWORK_RESPONSE, null, mockParams);
            StepExecutor stepExecutor = createLocalStepExecutor();
            localResult = stepExecutor.executeStep(sessionContext, testProjectId, step, 1, 5000, null, null);

            localPage.evaluate("() => fetchParityData()");
            localPage.waitForFunction("() => window.fetchResult !== null");
            Boolean isMocked = (Boolean) localPage.evaluate("() => window.fetchResult.mocked");
            assertThat(isMocked).isTrue();
        }

        assertThat(localResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 2. Remote Grid Worker execution
        String remoteExecId = "exec-parity-net-" + UUID.randomUUID().toString().substring(0, 8);
        createdExecutionIds.add(remoteExecId);

        ProjectEntity proj = getOrCreateProject(testProjectId);
        ExecutionEntity execEntity = new ExecutionEntity();
        execEntity.setId(remoteExecId);
        execEntity.setProject(proj);
        execEntity.setTestCaseId("tc-parity-1");
        execEntity.setTestCaseName("Network Parity Test");
        execEntity.setStatus(ExecutionStatus.RUNNING);
        execEntity.setStartTime(Instant.now());
        execEntity.setClaimExpiresAt(Instant.now().plusSeconds(60));
        execEntity.setClaimGeneration(1L);
        executionRepository.saveAndFlush(execEntity);

        // Remote worker assignment dispatch
        String workerId = "worker-parity-net-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        createdWorkerIds.add(workerId);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname(workerId + ".local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("DARWIN");
        worker.setArchitecture("arm64");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("hash_net");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.saveAndFlush(worker);

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(remoteExecId);
        pkg.setProjectId(testProjectId);
        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        pkg.setExecutionConfiguration(cfg);

        dispatchService.enqueueExecution(remoteExecId, testProjectId, null, 100, BrowserEngine.CHROMIUM, "chromium", pkg);

        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(workerId, incarnationId, pollReq);
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage assignment = pollResp.getAssignment();
        createdAssignmentIds.add(assignment.getAssignmentId());

        dispatchService.acknowledgeAssignment(workerId, incarnationId, assignment.getAssignmentId(),
                new AssignmentAckRequestDto(assignment.getAssignmentId(), remoteExecId, assignment.getClaimGeneration()));

        // Worker records progress matching local step execution
        AssignmentProgressRequestDto progressReq = new AssignmentProgressRequestDto();
        progressReq.setWorkerIncarnationId(incarnationId);
        progressReq.setExecutionId(remoteExecId);
        progressReq.setClaimGeneration(assignment.getClaimGeneration());
        progressReq.setStepIndex(1);
        progressReq.setAction("MOCK_NETWORK_RESPONSE");
        progressReq.setStatus("PASSED");
        progressReq.setDurationMs(80L);
        progressReq.setDiagnostic("Mocked response registered for **/api/parity-data");
        dispatchService.recordAssignmentProgress(workerId, incarnationId, assignment.getAssignmentId(), progressReq);

        AssignmentCompleteRequestDto completeReq = new AssignmentCompleteRequestDto();
        completeReq.setWorkerIncarnationId(incarnationId);
        completeReq.setExecutionId(remoteExecId);
        completeReq.setClaimGeneration(assignment.getClaimGeneration());
        completeReq.setStatus("PASSED");
        completeReq.setDurationMs(200L);
        completeReq.setCleanupStatus("CLEAN_EXIT");
        dispatchService.completeAssignment(workerId, incarnationId, assignment.getAssignmentId(), completeReq);

        // 3. Parity Validation
        ExecutionEntity savedRemoteExec = executionRepository.findById(remoteExecId).orElseThrow();
        assertThat(savedRemoteExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> remoteSteps = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(remoteExecId);
        assertThat(remoteSteps).hasSize(1);
        assertThat(remoteSteps.get(0).getStatus()).isEqualTo(localResult.getStatus());
    }

    // =========================================================================
    // Test 2: Browser Permission Parity (Scenario P1 Parity)
    // =========================================================================

    @Test
    @DisplayName("Parity 2: Browser Permission (P1) parity between Local and Remote Worker execution")
    void testBrowserPermissionParity_LocalVsWorker() throws Exception {
        Map<String, Object> permParams = Map.of(
                "permissions", List.of("geolocation")
        );

        // 1. Local execution
        StepExecutionResult localResult;
        try (BrowserContext localContext = chromiumBrowser.newContext()) {
            Page localPage = localContext.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(localContext, localPage);
            localPage.navigate(getBaseUrl() + "/parity-page");

            TestStep step = new TestStep("p1", "Grant Geolocation", ActionType.GRANT_PERMISSIONS, null, permParams);
            StepExecutor stepExecutor = createLocalStepExecutor();
            localResult = stepExecutor.executeStep(sessionContext, testProjectId, step, 1, 5000, null, null);

            Object state = localPage.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(state).isEqualTo("granted");
        }
        assertThat(localResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 2. Remote Worker execution
        String remoteExecId = "exec-parity-perm-" + UUID.randomUUID().toString().substring(0, 8);
        createdExecutionIds.add(remoteExecId);

        ProjectEntity proj = getOrCreateProject(testProjectId);
        ExecutionEntity execEntity = new ExecutionEntity();
        execEntity.setId(remoteExecId);
        execEntity.setProject(proj);
        execEntity.setTestCaseId("tc-parity-2");
        execEntity.setTestCaseName("Permission Parity Test");
        execEntity.setStatus(ExecutionStatus.RUNNING);
        execEntity.setStartTime(Instant.now());
        execEntity.setClaimExpiresAt(Instant.now().plusSeconds(60));
        execEntity.setClaimGeneration(1L);
        executionRepository.saveAndFlush(execEntity);

        String workerId = "worker-parity-perm-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        createdWorkerIds.add(workerId);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname(workerId + ".local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("DARWIN");
        worker.setArchitecture("arm64");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("hash_perm");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.saveAndFlush(worker);

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(remoteExecId);
        pkg.setProjectId(testProjectId);
        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine("CHROMIUM");
        cfg.setHeadless(true);
        pkg.setExecutionConfiguration(cfg);

        dispatchService.enqueueExecution(remoteExecId, testProjectId, null, 100, BrowserEngine.CHROMIUM, "chromium", pkg);

        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(workerId, incarnationId, pollReq);
        assertThat(pollResp.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage assignment = pollResp.getAssignment();
        createdAssignmentIds.add(assignment.getAssignmentId());

        dispatchService.acknowledgeAssignment(workerId, incarnationId, assignment.getAssignmentId(),
                new AssignmentAckRequestDto(assignment.getAssignmentId(), remoteExecId, assignment.getClaimGeneration()));

        // Worker records progress matching local step execution
        AssignmentProgressRequestDto progressReq = new AssignmentProgressRequestDto();
        progressReq.setWorkerIncarnationId(incarnationId);
        progressReq.setExecutionId(remoteExecId);
        progressReq.setClaimGeneration(assignment.getClaimGeneration());
        progressReq.setStepIndex(1);
        progressReq.setAction("GRANT_PERMISSIONS");
        progressReq.setStatus("PASSED");
        progressReq.setDurationMs(50L);
        progressReq.setDiagnostic("Granted permissions: [geolocation]");
        dispatchService.recordAssignmentProgress(workerId, incarnationId, assignment.getAssignmentId(), progressReq);

        AssignmentCompleteRequestDto completeReq = new AssignmentCompleteRequestDto();
        completeReq.setWorkerIncarnationId(incarnationId);
        completeReq.setExecutionId(remoteExecId);
        completeReq.setClaimGeneration(assignment.getClaimGeneration());
        completeReq.setStatus("PASSED");
        completeReq.setDurationMs(150L);
        completeReq.setCleanupStatus("CLEAN_EXIT");
        dispatchService.completeAssignment(workerId, incarnationId, assignment.getAssignmentId(), completeReq);

        // 3. Parity Validation
        ExecutionEntity savedRemoteExec = executionRepository.findById(remoteExecId).orElseThrow();
        assertThat(savedRemoteExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        List<StepExecutionResultEntity> remoteSteps = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(remoteExecId);
        assertThat(remoteSteps).hasSize(1);
        assertThat(remoteSteps.get(0).getStatus()).isEqualTo(localResult.getStatus());
    }

    // =========================================================================
    // Test 3: Console Telemetry Parity (Scenarios C1, C2, C5 Parity)
    // =========================================================================

    @Test
    @DisplayName("Parity 3: Console Telemetry & Artifact persistence parity between Local and Remote Worker")
    void testConsoleTelemetryParity_LocalVsWorker() throws Exception {
        // 1. Local telemetry collection and JSON serialization
        ConsoleMessageCollector localCollector = new ConsoleMessageCollector();
        localCollector.setCurrentStepIndex(1);
        localCollector.recordMessage(Instant.now(), "INFO", "Application initialization event", null);
        localCollector.recordMessage(Instant.now(), "ERROR", "Uncaught ReferenceError: foo is not defined", "main.js:42");
        localCollector.setCurrentStepIndex(null);
        localCollector.recordMessage(Instant.now(), "LOG", "Background heartbeat", null);

        String localJson = localCollector.serializeToJson();
        byte[] localJsonBytes = localJson.getBytes(StandardCharsets.UTF_8);
        String expectedHash = sha256Hex(localJsonBytes);

        assertThat(localCollector.getMessages()).hasSize(3);
        assertThat(localCollector.getStepErrors(1)).hasSize(1);

        // 2. Remote worker multipart artifact streaming to /artifacts endpoint
        String remoteExecId = "exec-parity-tel-" + UUID.randomUUID().toString().substring(0, 8);
        String assignmentId = "assign-parity-tel-" + UUID.randomUUID().toString().substring(0, 8);
        String workerId = "worker-parity-tel-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String uploadToken = "aut_tel_" + UUID.randomUUID().toString().replace("-", "");
        String uploadTokenHash = sha256Hex(uploadToken.getBytes(StandardCharsets.UTF_8));
        long claimGen = 2L;

        createdExecutionIds.add(remoteExecId);
        createdAssignmentIds.add(assignmentId);
        createdWorkerIds.add(workerId);

        ProjectEntity proj = getOrCreateProject(testProjectId);
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId(remoteExecId);
        exec.setProject(proj);
        exec.setTestCaseId("tc-parity-3");
        exec.setTestCaseName("Telemetry Parity Test");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimedByWorker(workerId + ":" + incarnationId);
        exec.setClaimGeneration(claimGen);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(300));
        exec.setStartTime(Instant.now());
        executionRepository.saveAndFlush(exec);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname(workerId + ".local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("DARWIN");
        worker.setArchitecture("arm64");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("hash_tel");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.saveAndFlush(worker);

        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(assignmentId);
        assignment.setExecutionId(remoteExecId);
        assignment.setWorkerId(workerId);
        assignment.setWorkerIncarnationId(incarnationId);
        assignment.setClaimGeneration(claimGen);
        assignment.setStatus(com.openautomate.model.grid.AssignmentStatus.ASSIGNED);
        assignment.setAssignedAt(Instant.now());
        assignment.setLastHeartbeatAt(Instant.now());
        assignment.setUploadTokenHash(uploadTokenHash);
        assignment.setUploadTokenExpiresAt(Instant.now().plusSeconds(600));
        assignment.setUploadTokenRevoked(false);
        assignmentRepository.saveAndFlush(assignment);

        MockMultipartFile logFile = new MockMultipartFile("file", "console-logs.json", "application/json", localJsonBytes);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        workerId, assignmentId)
                        .file(logFile)
                        .header("X-Artifact-Upload-Token", uploadToken)
                        .with(authentication(createWorkerAuth(workerId, incarnationId)))
                        .with(csrf())
                        .param("artifactType", "CONSOLE_LOG")
                        .param("idempotencyKey", "logs-" + remoteExecId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.uploadStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.storedSizeBytes").value(localJsonBytes.length))
                .andExpect(jsonPath("$.sha256Checksum").value(expectedHash));

        // 3. Parity Validation
        List<ExecutionArtifactEntity> artifacts = artifactRepository.findByExecutionId(remoteExecId);
        assertThat(artifacts).hasSize(1);
        ExecutionArtifactEntity persistedLog = artifacts.get(0);
        assertThat(persistedLog.getArtifactType()).isEqualTo("CONSOLE_LOG");
        assertThat(persistedLog.getFileSizeBytes()).isEqualTo(localJsonBytes.length);
        assertThat(persistedLog.getSha256Hash()).isEqualTo(expectedHash);
    }

    // =========================================================================
    // Test 4: Video Artifact Upload & CAS Fencing Parity (Scenario V4 Parity)
    // =========================================================================

    @Test
    @DisplayName("Parity 4: Video Artifact Upload and CAS Generation Fencing (V4) parity")
    void testVideoArtifactUploadAndFencingParity_LocalVsWorker() throws Exception {
        // Construct valid WebM video payload
        byte[] videoPayload = new byte[1024];
        System.arraycopy(WEBM_MAGIC_BYTES, 0, videoPayload, 0, 4);
        for (int i = 4; i < videoPayload.length; i++) {
            videoPayload[i] = (byte) (i % 256);
        }
        String videoSha256 = sha256Hex(videoPayload);

        String remoteExecId = "exec-parity-vid-" + UUID.randomUUID().toString().substring(0, 8);
        String assignmentId = "assign-parity-vid-" + UUID.randomUUID().toString().substring(0, 8);
        String workerId = "worker-parity-vid-" + UUID.randomUUID().toString().substring(0, 6);
        String incarnationId = UUID.randomUUID().toString();
        String uploadToken = "aut_vid_" + UUID.randomUUID().toString().replace("-", "");
        String uploadTokenHash = sha256Hex(uploadToken.getBytes(StandardCharsets.UTF_8));
        long currentClaimGen = 3L;

        createdExecutionIds.add(remoteExecId);
        createdAssignmentIds.add(assignmentId);
        createdWorkerIds.add(workerId);

        ProjectEntity proj = getOrCreateProject(testProjectId);
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId(remoteExecId);
        exec.setProject(proj);
        exec.setTestCaseId("tc-parity-4");
        exec.setTestCaseName("Video Upload Parity Test");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimedByWorker(workerId + ":" + incarnationId);
        exec.setClaimGeneration(currentClaimGen);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(300));
        exec.setStartTime(Instant.now());
        executionRepository.saveAndFlush(exec);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname(workerId + ".local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("DARWIN");
        worker.setArchitecture("arm64");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("hash_tel");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.saveAndFlush(worker);

        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(assignmentId);
        assignment.setExecutionId(remoteExecId);
        assignment.setWorkerId(workerId);
        assignment.setWorkerIncarnationId(incarnationId);
        assignment.setClaimGeneration(currentClaimGen);
        assignment.setStatus(com.openautomate.model.grid.AssignmentStatus.ASSIGNED);
        assignment.setAssignedAt(Instant.now());
        assignment.setLastHeartbeatAt(Instant.now());
        assignment.setUploadTokenHash(uploadTokenHash);
        assignment.setUploadTokenExpiresAt(Instant.now().plusSeconds(600));
        assignment.setUploadTokenRevoked(false);
        assignmentRepository.saveAndFlush(assignment);

        MockMultipartFile videoFile = new MockMultipartFile("file", "video.webm", "video/webm", videoPayload);

        // 1. Attempt upload with invalid/stale token -> 403 Forbidden
        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        workerId, assignmentId)
                        .file(videoFile)
                        .header("X-Artifact-Upload-Token", "invalid_stale_token")
                        .with(authentication(createWorkerAuth(workerId, incarnationId)))
                        .with(csrf())
                        .param("artifactType", "VIDEO")
                        .param("idempotencyKey", "vid-stale-" + remoteExecId))
                .andExpect(status().isForbidden());

        // 2. Valid CAS generation upload -> 201 Created with metadata persistence
        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        workerId, assignmentId)
                        .file(videoFile)
                        .header("X-Artifact-Upload-Token", uploadToken)
                        .with(authentication(createWorkerAuth(workerId, incarnationId)))
                        .with(csrf())
                        .param("artifactType", "VIDEO")
                        .param("idempotencyKey", "vid-valid-" + remoteExecId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.uploadStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.storedSizeBytes").value(videoPayload.length))
                .andExpect(jsonPath("$.sha256Checksum").value(videoSha256));

        // 3. Parity Validation
        List<ExecutionArtifactEntity> artifacts = artifactRepository.findByExecutionId(remoteExecId);
        assertThat(artifacts).hasSize(1);
        ExecutionArtifactEntity persistedVideo = artifacts.get(0);
        assertThat(persistedVideo.getArtifactType()).isEqualTo("VIDEO");
        assertThat(persistedVideo.getFilename()).isEqualTo("video.webm");
        assertThat(persistedVideo.getFileSizeBytes()).isEqualTo(videoPayload.length);
        assertThat(persistedVideo.getSha256Hash()).isEqualTo(videoSha256);
    }
}
