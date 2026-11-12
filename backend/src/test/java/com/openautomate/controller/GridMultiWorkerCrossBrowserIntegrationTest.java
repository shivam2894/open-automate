package com.openautomate.controller;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.grid.*;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.grid.GridExecutionRecoveryService;
import com.openautomate.service.grid.WorkerRegistryService;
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
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.grid.enabled=true",
        "openautomate.grid.bootstrap-token=owk_boot_multi_worker_cross_browser_123",
        "openautomate.grid.session-token-ttl-seconds=30",
        "openautomate.grid.heartbeat-interval-seconds=5",
        "openautomate.grid.worker-offline-threshold-seconds=3"
})
class GridMultiWorkerCrossBrowserIntegrationTest {

    private static final String BOOTSTRAP_TOKEN = "owk_boot_multi_worker_cross_browser_123";

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExecutionDispatchService dispatchService;

    @Autowired
    private WorkerRegistryService workerRegistryService;

    @Autowired
    private GridExecutionRecoveryService recoveryService;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ExecutionDispatchQueueJpaRepository queueRepository;

    @Autowired
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private WorkerCapabilityJpaRepository capabilityRepository;

    @Autowired
    private StepExecutionResultJpaRepository stepResultRepository;

    @Autowired
    private ExecutionArtifactJpaRepository artifactRepository;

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
        localWebServer.createContext("/grid-test.html", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Grid Cross-Browser Test</title></head>
                    <body>
                      <h1 id="title">Default Title</h1>
                      <input id="test-input" type="text" />
                      <button id="btn-submit" onclick="document.getElementById('title').innerText='Processed ' + document.getElementById('test-input').value">Apply</button>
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
                        "grid-cross-user-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test",
                        "$2a$12$N9qo8uLOICKgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy",
                        "Grid Multi Worker Admin");
                user = userRepository.saveAndFlush(user);

                ProjectEntity p = new ProjectEntity(
                        projectId,
                        "Cross-Browser Grid Project " + projectId,
                        "desc",
                        com.openautomate.model.ProjectType.WEB,
                        "/tmp/grid-cross-" + projectId,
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

    private String registerWorkerWithCapability(String workerId, String incarnationId,
            BrowserEngine engine, int maxConcurrency) throws Exception {
        String baseUrl = "http://localhost:" + port;
        Map<String, Object> regPayload = new HashMap<>();
        regPayload.put("workerId", workerId);
        regPayload.put("workerIncarnationId", incarnationId);
        regPayload.put("hostname", workerId + ".lan");
        regPayload.put("os", "DARWIN");
        regPayload.put("osVersion", "26.0.0");
        regPayload.put("architecture", "arm64");
        regPayload.put("cpuCores", 8);
        regPayload.put("memoryMb", 16384);
        regPayload.put("maxConcurrency", maxConcurrency);
        regPayload.put("labels", List.of("grid-test", engine.name().toLowerCase()));
        regPayload.put("capabilities", List.of(
                Map.of(
                        "browserEngine", engine.name(),
                        "browserChannel", engine.name().toLowerCase(),
                        "browserVersion", "1.0",
                        "playwrightRevision", "latest",
                        "supportsHeadless", true,
                        "supportsHeaded", false)));

        HttpRequest regRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/register"))
                .header("Authorization", "Bearer " + BOOTSTRAP_TOKEN)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(regPayload)))
                .build();

        HttpResponse<String> regResponse = httpClient.send(regRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(regResponse.statusCode()).isEqualTo(201);

        Map<String, Object> respMap = objectMapper.readValue(regResponse.body(), new TypeReference<>() {
        });
        return (String) respMap.get("sessionToken");
    }

    @Test
    @DisplayName("VAL-D04.1: Multi-Worker Concurrent Registration & Capability Advertisement Verification")
    void testMultiWorkerRegistrationAndCapabilities() throws Exception {
        String worker1 = "worker-reg-chromium-" + UUID.randomUUID().toString().substring(0, 6);
        String worker2 = "worker-reg-firefox-" + UUID.randomUUID().toString().substring(0, 6);
        String worker3 = "worker-reg-webkit-" + UUID.randomUUID().toString().substring(0, 6);

        String token1 = registerWorkerWithCapability(worker1, UUID.randomUUID().toString(), BrowserEngine.CHROMIUM, 2);
        String token2 = registerWorkerWithCapability(worker2, UUID.randomUUID().toString(), BrowserEngine.FIREFOX, 2);
        String token3 = registerWorkerWithCapability(worker3, UUID.randomUUID().toString(), BrowserEngine.WEBKIT, 2);

        assertThat(token1).startsWith("owk_sess_");
        assertThat(token2).startsWith("owk_sess_");
        assertThat(token3).startsWith("owk_sess_");

        // Verify workers in WorkerRegistryService
        List<GridWorkerSummaryDto> activeWorkers = workerRegistryService.getActiveWorkers();
        List<String> registeredIds = activeWorkers.stream().map(GridWorkerSummaryDto::getWorkerId).toList();
        assertThat(registeredIds).contains(worker1, worker2, worker3);

        GridWorkerSummaryDto w1 = workerRegistryService.getWorker(worker1);
        assertThat(w1.getCapabilities()).anyMatch(c -> c.getBrowserEngine().equalsIgnoreCase("CHROMIUM"));

        GridWorkerSummaryDto w2 = workerRegistryService.getWorker(worker2);
        assertThat(w2.getCapabilities()).anyMatch(c -> c.getBrowserEngine().equalsIgnoreCase("FIREFOX"));

        GridWorkerSummaryDto w3 = workerRegistryService.getWorker(worker3);
        assertThat(w3.getCapabilities()).anyMatch(c -> c.getBrowserEngine().equalsIgnoreCase("WEBKIT"));
    }

    @Test
    @DisplayName("VAL-D04.2: Capability-Based Task Dispatch & SKIP LOCKED Exclusivity Across Workers")
    void testCapabilityBasedSchedulingAndSkipLocked() throws Exception {
        String workerChromium = "worker-sched-cr-" + UUID.randomUUID().toString().substring(0, 6);
        String workerFirefox = "worker-sched-ff-" + UUID.randomUUID().toString().substring(0, 6);
        String workerWebKit = "worker-sched-wk-" + UUID.randomUUID().toString().substring(0, 6);

        String incCr = UUID.randomUUID().toString();
        String incFf = UUID.randomUUID().toString();
        String incWk = UUID.randomUUID().toString();

        registerWorkerWithCapability(workerChromium, incCr, BrowserEngine.CHROMIUM, 2);
        registerWorkerWithCapability(workerFirefox, incFf, BrowserEngine.FIREFOX, 2);
        registerWorkerWithCapability(workerWebKit, incWk, BrowserEngine.WEBKIT, 2);

        String projectId = "proj-sched-" + UUID.randomUUID().toString().substring(0, 6);
        getOrCreateProject(projectId);

        // Enqueue three tasks requiring distinct browser engines
        String execCr = "exec-cr-" + UUID.randomUUID().toString().substring(0, 6);
        String execFf = "exec-ff-" + UUID.randomUUID().toString().substring(0, 6);
        String execWk = "exec-wk-" + UUID.randomUUID().toString().substring(0, 6);

        saveExecution(execCr, projectId);
        saveExecution(execFf, projectId);
        saveExecution(execWk, projectId);

        dispatchService.enqueueExecution(execCr, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium",
                createTestPackage(execCr, projectId, "http://localhost", BrowserEngine.CHROMIUM));
        dispatchService.enqueueExecution(execFf, projectId, null, 100, BrowserEngine.FIREFOX, "firefox",
                createTestPackage(execFf, projectId, "http://localhost", BrowserEngine.FIREFOX));
        dispatchService.enqueueExecution(execWk, projectId, null, 100, BrowserEngine.WEBKIT, "webkit",
                createTestPackage(execWk, projectId, "http://localhost", BrowserEngine.WEBKIT));

        // Firefox worker polls only for FIREFOX -> must get execFf
        WorkerAssignmentPollRequestDto pollFf = new WorkerAssignmentPollRequestDto(incFf, 1, List.of("FIREFOX"), 10);
        WorkerAssignmentPollResponseDto respFf = dispatchService.pollAndClaimAssignment(workerFirefox, incFf, pollFf);
        assertThat(respFf.isHasAssignment()).isTrue();
        assertThat(respFf.getAssignment().getExecutionId()).isEqualTo(execFf);

        // WebKit worker polls only for WEBKIT -> must get execWk
        WorkerAssignmentPollRequestDto pollWk = new WorkerAssignmentPollRequestDto(incWk, 1, List.of("WEBKIT"), 10);
        WorkerAssignmentPollResponseDto respWk = dispatchService.pollAndClaimAssignment(workerWebKit, incWk, pollWk);
        assertThat(respWk.isHasAssignment()).isTrue();
        assertThat(respWk.getAssignment().getExecutionId()).isEqualTo(execWk);

        // Chromium worker polls only for CHROMIUM -> must get execCr
        WorkerAssignmentPollRequestDto pollCr = new WorkerAssignmentPollRequestDto(incCr, 1, List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto respCr = dispatchService.pollAndClaimAssignment(workerChromium, incCr, pollCr);
        assertThat(respCr.isHasAssignment()).isTrue();
        assertThat(respCr.getAssignment().getExecutionId()).isEqualTo(execCr);

        // Verify queue items via administrative method
        List<GridQueueItemDto> queueItems = dispatchService.getQueueItems();
        assertThat(queueItems).hasSize(3);
        assertThat(queueItems).allMatch(q -> q.getStatus().equals("CLAIMED") || q.getStatus().equals("ASSIGNED"));
    }

    @Test
    @DisplayName("VAL-D04.3: Real Playwright Cross-Browser Execution (Chromium, Firefox, WebKit) via Multi-Worker Grid")
    void testMultiWorkerRealCrossBrowserExecution() throws Exception {
        String targetUrl = "http://127.0.0.1:" + localWebPort + "/grid-test.html";
        String projectId = "proj-real-browsers";
        getOrCreateProject(projectId);

        BrowserEngine[] engines = new BrowserEngine[] { BrowserEngine.CHROMIUM, BrowserEngine.FIREFOX,
                BrowserEngine.WEBKIT };

        try (Playwright playwright = Playwright.create()) {
            for (BrowserEngine engine : engines) {
                String workerId = "worker-" + engine.name().toLowerCase() + "-"
                        + UUID.randomUUID().toString().substring(0, 6);
                String incarnationId = UUID.randomUUID().toString();
                String executionId = "exec-real-" + engine.name().toLowerCase() + "-"
                        + UUID.randomUUID().toString().substring(0, 6);

                registerWorkerWithCapability(workerId, incarnationId, engine, 1);
                saveExecution(executionId, projectId);

                // Enqueue execution payload
                ExecutionAssignmentPackage pkg = createTestPackage(executionId, projectId, targetUrl, engine);
                dispatchService.enqueueExecution(executionId, projectId, null, 100, engine, engine.name().toLowerCase(),
                        pkg);

                // Worker polls and claims
                WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(incarnationId, 1,
                        List.of(engine.name()), 10);
                WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(workerId,
                        incarnationId, pollReq);
                assertThat(pollResp.isHasAssignment()).isTrue();
                ExecutionAssignmentPackage assignment = pollResp.getAssignment();
                assertThat(assignment.getExecutionId()).isEqualTo(executionId);
                long claimGen = assignment.getClaimGeneration();

                // Worker acknowledges
                dispatchService.acknowledgeAssignment(workerId, incarnationId, assignment.getAssignmentId(),
                        new AssignmentAckRequestDto(assignment.getAssignmentId(), executionId, claimGen));

                // Execute in real browser engine
                Browser browserInstance;
                if (engine == BrowserEngine.CHROMIUM) {
                    browserInstance = playwright.chromium()
                            .launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
                } else if (engine == BrowserEngine.FIREFOX) {
                    browserInstance = playwright.firefox()
                            .launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
                } else {
                    browserInstance = playwright.webkit()
                            .launch(new com.microsoft.playwright.BrowserType.LaunchOptions().setHeadless(true));
                }

                try (BrowserContext context = browserInstance.newContext();
                        Page page = context.newPage()) {

                    // Step 0: Open URL
                    page.navigate(targetUrl);
                    submitTelemetry(workerId, incarnationId, assignment, claimGen, 0, "OPEN_URL", "PASSED", targetUrl);

                    // Step 1: Set Text
                    page.fill("#test-input", "Value-" + engine.name());
                    submitTelemetry(workerId, incarnationId, assignment, claimGen, 1, "SET_TEXT", "PASSED",
                            "Value-" + engine.name());

                    // Step 2: Click
                    page.click("#btn-submit");
                    submitTelemetry(workerId, incarnationId, assignment, claimGen, 2, "CLICK", "PASSED",
                            "Button clicked");

                    // Step 3: Verify Text
                    String headingText = page.textContent("#title");
                    assertThat(headingText).isEqualTo("Processed Value-" + engine.name());
                    submitTelemetry(workerId, incarnationId, assignment, claimGen, 3, "VERIFY_TEXT", "PASSED",
                            headingText);
                } finally {
                    browserInstance.close();
                }

                // Complete assignment
                AssignmentCompleteRequestDto completeReq = new AssignmentCompleteRequestDto();
                completeReq.setWorkerIncarnationId(incarnationId);
                completeReq.setExecutionId(executionId);
                completeReq.setClaimGeneration(claimGen);
                completeReq.setStatus("PASSED");
                completeReq.setDurationMs(1200L);
                completeReq.setCleanupStatus("CLEAN_EXIT");

                AssignmentCompleteResponseDto completeResp = dispatchService.completeAssignment(workerId, incarnationId,
                        assignment.getAssignmentId(), completeReq);
                assertThat(completeResp.isFinalized()).isTrue();

                // Verify DB persistence
                ExecutionEntity entity = executionRepository.findById(executionId).orElseThrow();
                assertThat(entity.getStatus()).isEqualTo(ExecutionStatus.PASSED);
                assertThat(entity.getClaimedByWorker()).isEqualTo(workerId + ":" + incarnationId);

                List<StepExecutionResultEntity> steps = stepResultRepository
                        .findByExecutionIdOrderByStepIndexAsc(executionId);
                assertThat(steps).hasSize(4);
                assertThat(steps.get(3).getDiagnostic()).isEqualTo("Processed Value-" + engine.name());
            }
        }
    }

    @Test
    @DisplayName("VAL-D04.4: Worker Capacity Saturation Transitions Worker to BUSY and Refuses Excess Tasks")
    void testWorkerCapacitySaturation() throws Exception {
        String workerId = "worker-sat-" + UUID.randomUUID().toString().substring(0, 6);
        String incId = UUID.randomUUID().toString();
        registerWorkerWithCapability(workerId, incId, BrowserEngine.CHROMIUM, 1);

        String projectId = "proj-sat";
        getOrCreateProject(projectId);

        String exec1 = "exec-sat-1-" + UUID.randomUUID().toString().substring(0, 6);
        String exec2 = "exec-sat-2-" + UUID.randomUUID().toString().substring(0, 6);
        saveExecution(exec1, projectId);
        saveExecution(exec2, projectId);

        dispatchService.enqueueExecution(exec1, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium",
                createTestPackage(exec1, projectId, "http://localhost", BrowserEngine.CHROMIUM));
        dispatchService.enqueueExecution(exec2, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium",
                createTestPackage(exec2, projectId, "http://localhost", BrowserEngine.CHROMIUM));

        // Worker claims 1 task (capacity is 1)
        WorkerAssignmentPollRequestDto poll1 = new WorkerAssignmentPollRequestDto(incId, 1, List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto resp1 = dispatchService.pollAndClaimAssignment(workerId, incId, poll1);
        assertThat(resp1.isHasAssignment()).isTrue();

        // Worker sends heartbeat with activeConcurrency = 1 -> transitions to BUSY
        workerRegistryService.recordHeartbeat(workerId, incId, new WorkerHeartbeatRequestDto(incId, 1, Map.of()));
        GridWorkerSummaryDto workerSummary = workerRegistryService.getWorker(workerId);
        assertThat(workerSummary.getStatus()).isEqualTo("BUSY");

        // Worker attempts to poll with availableCapacity = 0
        WorkerAssignmentPollRequestDto poll2 = new WorkerAssignmentPollRequestDto(incId, 0, List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto resp2 = dispatchService.pollAndClaimAssignment(workerId, incId, poll2);
        assertThat(resp2.isHasAssignment()).isFalse();
    }

    @Test
    @DisplayName("VAL-D04.5: Administrative Draining & Resumption Lifecycle")
    void testWorkerDrainingAndResumption() throws Exception {
        String workerId = "worker-drain-" + UUID.randomUUID().toString().substring(0, 6);
        String incId = UUID.randomUUID().toString();
        registerWorkerWithCapability(workerId, incId, BrowserEngine.CHROMIUM, 2);

        // Initial status ONLINE after heartbeat
        workerRegistryService.recordHeartbeat(workerId, incId, new WorkerHeartbeatRequestDto(incId, 0, Map.of()));
        assertThat(workerRegistryService.getWorker(workerId).getStatus()).isEqualTo("ONLINE");

        // Admin drains worker
        GridWorkerSummaryDto drained = workerRegistryService.drainWorker(workerId);
        assertThat(drained.getStatus()).isEqualTo("DRAINING");

        // Heartbeat acknowledges drain request
        WorkerHeartbeatResponseDto hbResp = workerRegistryService.recordHeartbeat(
                workerId, incId, new WorkerHeartbeatRequestDto(incId, 0, Map.of()));
        assertThat(hbResp.isDrainRequested()).isTrue();

        // While draining, new assignments are rejected/ignored
        String projectId = "proj-drain";
        getOrCreateProject(projectId);
        String exec = "exec-drain-" + UUID.randomUUID().toString().substring(0, 6);
        saveExecution(exec, projectId);
        dispatchService.enqueueExecution(exec, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium",
                createTestPackage(exec, projectId, "http://localhost", BrowserEngine.CHROMIUM));

        WorkerAssignmentPollRequestDto pollWhileDrain = new WorkerAssignmentPollRequestDto(incId, 1,
                List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(workerId, incId,
                pollWhileDrain);
        assertThat(pollResp.isHasAssignment()).isFalse();

        // Admin resumes worker
        GridWorkerSummaryDto resumed = workerRegistryService.resumeWorker(workerId);
        assertThat(resumed.getStatus()).isEqualTo("ONLINE");

        // Now worker can claim again
        WorkerAssignmentPollResponseDto pollAfterResume = dispatchService.pollAndClaimAssignment(workerId, incId,
                pollWhileDrain);
        assertThat(pollAfterResume.isHasAssignment()).isTrue();
    }

    @Test
    @DisplayName("VAL-D04.6: Multi-Worker Failure Recovery & Sweeper Reassignment to Healthy Peer")
    void testMultiWorkerFailureRecoveryWithSurvivingWorker() throws Exception {
        String deadWorker = "worker-dead-" + UUID.randomUUID().toString().substring(0, 6);
        String incDead = UUID.randomUUID().toString();
        registerWorkerWithCapability(deadWorker, incDead, BrowserEngine.CHROMIUM, 2);

        String healthyWorker = "worker-healthy-" + UUID.randomUUID().toString().substring(0, 6);
        String incHealthy = UUID.randomUUID().toString();
        registerWorkerWithCapability(healthyWorker, incHealthy, BrowserEngine.CHROMIUM, 2);

        String projectId = "proj-recovery";
        getOrCreateProject(projectId);
        String executionId = "exec-recover-" + UUID.randomUUID().toString().substring(0, 6);
        saveExecution(executionId, projectId);

        dispatchService.enqueueExecution(executionId, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium",
                createTestPackage(executionId, projectId, "http://localhost", BrowserEngine.CHROMIUM));

        // Dead worker claims assignment (Initial Generation)
        WorkerAssignmentPollRequestDto pollDead = new WorkerAssignmentPollRequestDto(incDead, 1, List.of("CHROMIUM"),
                10);
        WorkerAssignmentPollResponseDto claimDead = dispatchService.pollAndClaimAssignment(deadWorker, incDead,
                pollDead);
        assertThat(claimDead.isHasAssignment()).isTrue();
        ExecutionAssignmentPackage assignment = claimDead.getAssignment();
        long deadGen = assignment.getClaimGeneration();

        // Acknowledge assignment
        dispatchService.acknowledgeAssignment(deadWorker, incDead, assignment.getAssignmentId(),
                new AssignmentAckRequestDto(assignment.getAssignmentId(), executionId, deadGen));

        // Simulate crash: set dead worker's heartbeat and claim expiration in the past
        ExecutionWorkerEntity deadWorkerEntity = workerRepository
                .findById(new ExecutionWorkerEntity.ExecutionWorkerId(deadWorker, incDead)).orElseThrow();
        deadWorkerEntity.setLastHeartbeatAt(Instant.now().minusSeconds(60));
        workerRepository.saveAndFlush(deadWorkerEntity);

        ExecutionEntity execEntity = executionRepository.findById(executionId).orElseThrow();
        execEntity.setClaimExpiresAt(Instant.now().minusSeconds(30));
        executionRepository.saveAndFlush(execEntity);

        // Run recovery sweeper
        recoveryService.sweepWorkerLiveness();
        recoveryService.recoverExpiredGridAssignments();

        // Verify task re-queued / retry pending
        ExecutionDispatchQueueEntity queueEntity = queueRepository.findByExecutionId(executionId).orElseThrow();
        assertThat(queueEntity.getStatus()).isIn(DispatchQueueStatus.QUEUED, DispatchQueueStatus.RETRY_PENDING);
        // Clear backoff delay so task is immediately visible to next eligible worker
        // poll
        queueEntity.setNextVisibleAt(Instant.now().minusSeconds(1));
        queueRepository.saveAndFlush(queueEntity);

        // Surviving worker polls and claims (Recovered Generation > deadGen)
        WorkerAssignmentPollRequestDto pollHealthy = new WorkerAssignmentPollRequestDto(incHealthy, 1,
                List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto claimHealthy = dispatchService.pollAndClaimAssignment(healthyWorker, incHealthy,
                pollHealthy);
        assertThat(claimHealthy.isHasAssignment()).isTrue();
        assertThat(claimHealthy.getAssignment().getExecutionId()).isEqualTo(executionId);
        long healthyGen = claimHealthy.getAssignment().getClaimGeneration();
        assertThat(healthyGen).isGreaterThan(deadGen);

        // If dead worker wakes up and tries to complete deadGen -> Fenced with 409
        AssignmentCompleteRequestDto lateComplete = new AssignmentCompleteRequestDto();
        lateComplete.setWorkerIncarnationId(incDead);
        lateComplete.setExecutionId(executionId);
        lateComplete.setClaimGeneration(deadGen);
        lateComplete.setStatus("PASSED");
        lateComplete.setDurationMs(1000L);
        lateComplete.setCleanupStatus("CLEAN_EXIT");

        boolean fenced = false;
        try {
            dispatchService.completeAssignment(deadWorker, incDead, assignment.getAssignmentId(), lateComplete);
        } catch (com.openautomate.exception.StaleWorkerFencedException e) {
            fenced = true;
            assertThat(e.getExecutionId()).isEqualTo(executionId);
            assertThat(e.getWorkerGeneration()).isEqualTo(deadGen);
            assertThat(e.getCurrentGeneration()).isGreaterThan(deadGen);
        } catch (org.springframework.web.server.ResponseStatusException e) {
            assertThat(e.getStatusCode().value()).isEqualTo(409);
            fenced = true;
        }
        assertThat(fenced).isTrue();

        // Healthy worker acknowledges and completes healthyGen
        dispatchService.acknowledgeAssignment(healthyWorker, incHealthy, claimHealthy.getAssignment().getAssignmentId(),
                new AssignmentAckRequestDto(claimHealthy.getAssignment().getAssignmentId(), executionId, healthyGen));

        AssignmentCompleteRequestDto healthyComplete = new AssignmentCompleteRequestDto();
        healthyComplete.setWorkerIncarnationId(incHealthy);
        healthyComplete.setExecutionId(executionId);
        healthyComplete.setClaimGeneration(healthyGen);
        healthyComplete.setStatus("PASSED");
        healthyComplete.setDurationMs(800L);
        healthyComplete.setCleanupStatus("CLEAN_EXIT");

        AssignmentCompleteResponseDto completeResp = dispatchService.completeAssignment(healthyWorker, incHealthy,
                claimHealthy.getAssignment().getAssignmentId(), healthyComplete);
        assertThat(completeResp.isFinalized()).isTrue();

        // Execution status is PASSED and claimed by healthy worker
        ExecutionEntity finalExec = executionRepository.findById(executionId).orElseThrow();
        assertThat(finalExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(finalExec.getClaimedByWorker()).isEqualTo(healthyWorker + ":" + incHealthy);
    }

    @Test
    @DisplayName("VAL-D04.7: Multi-Worker Concurrent Artifact Streaming & Fencing")
    void testMultiWorkerConcurrentArtifactStreaming() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String w1 = "worker-art-1-" + UUID.randomUUID().toString().substring(0, 6);
        String inc1 = UUID.randomUUID().toString();
        String sessionToken1 = registerWorkerWithCapability(w1, inc1, BrowserEngine.CHROMIUM, 2);

        String w2 = "worker-art-2-" + UUID.randomUUID().toString().substring(0, 6);
        String inc2 = UUID.randomUUID().toString();
        String sessionToken2 = registerWorkerWithCapability(w2, inc2, BrowserEngine.FIREFOX, 2);

        String projectId = "proj-art-" + UUID.randomUUID().toString().substring(0, 6);
        getOrCreateProject(projectId);

        String exec1 = "exec-art-1-" + UUID.randomUUID().toString().substring(0, 6);
        String exec2 = "exec-art-2-" + UUID.randomUUID().toString().substring(0, 6);
        saveExecution(exec1, projectId);
        saveExecution(exec2, projectId);

        dispatchService.enqueueExecution(exec1, projectId, null, 100, BrowserEngine.CHROMIUM, "chromium",
                createTestPackage(exec1, projectId, "http://localhost", BrowserEngine.CHROMIUM));
        dispatchService.enqueueExecution(exec2, projectId, null, 100, BrowserEngine.FIREFOX, "firefox",
                createTestPackage(exec2, projectId, "http://localhost", BrowserEngine.FIREFOX));

        WorkerAssignmentPollResponseDto claim1 = dispatchService.pollAndClaimAssignment(w1, inc1,
                new WorkerAssignmentPollRequestDto(inc1, 1, List.of("CHROMIUM"), 10));
        WorkerAssignmentPollResponseDto claim2 = dispatchService.pollAndClaimAssignment(w2, inc2,
                new WorkerAssignmentPollRequestDto(inc2, 1, List.of("FIREFOX"), 10));

        String uploadToken1 = claim1.getAssignment().getArtifactUploadToken();
        String uploadToken2 = claim2.getAssignment().getArtifactUploadToken();
        assertThat(uploadToken1).isNotNull();
        assertThat(uploadToken2).isNotNull();

        // Upload artifact for worker 1
        byte[] payload1 = "dummy trace data 1".getBytes(StandardCharsets.UTF_8);
        String boundary = "----WebKitFormBoundary" + UUID.randomUUID().toString();
        String body1 = "--" + boundary + "\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"trace.zip\"\r\n" +
                "Content-Type: application/zip\r\n\r\n" +
                new String(payload1, StandardCharsets.UTF_8) + "\r\n" +
                "--" + boundary + "--\r\n";

        HttpRequest req1 = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + w1 + "/assignments/"
                        + claim1.getAssignment().getAssignmentId() + "/artifacts?artifactType=TRACE"))
                .header("Authorization", "Bearer " + sessionToken1)
                .header("X-Worker-Id", w1)
                .header("X-Worker-Incarnation-Id", inc1)
                .header("X-Artifact-Upload-Token", uploadToken1)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(body1))
                .build();

        HttpResponse<String> resp1 = httpClient.send(req1, HttpResponse.BodyHandlers.ofString());
        assertThat(resp1.statusCode()).isEqualTo(201);

        // Upload artifact for worker 2
        byte[] payload2 = "screenshot png data 2".getBytes(StandardCharsets.UTF_8);
        String body2 = "--" + boundary + "\r\n" +
                "Content-Disposition: form-data; name=\"file\"; filename=\"step-1.png\"\r\n" +
                "Content-Type: image/png\r\n\r\n" +
                new String(payload2, StandardCharsets.UTF_8) + "\r\n" +
                "--" + boundary + "--\r\n";

        HttpRequest req2 = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + w2 + "/assignments/"
                        + claim2.getAssignment().getAssignmentId() + "/artifacts?artifactType=SCREENSHOT"))
                .header("Authorization", "Bearer " + sessionToken2)
                .header("X-Worker-Id", w2)
                .header("X-Worker-Incarnation-Id", inc2)
                .header("X-Artifact-Upload-Token", uploadToken2)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(body2))
                .build();

        HttpResponse<String> resp2 = httpClient.send(req2, HttpResponse.BodyHandlers.ofString());
        assertThat(resp2.statusCode()).isEqualTo(201);

        // Verify both artifacts are recorded in database
        List<ExecutionArtifactEntity> arts1 = artifactRepository.findByExecutionId(exec1);
        List<ExecutionArtifactEntity> arts2 = artifactRepository.findByExecutionId(exec2);
        assertThat(arts1).hasSize(1);
        assertThat(arts2).hasSize(1);
        assertThat(arts1.get(0).getArtifactType()).isEqualTo("TRACE");
        assertThat(arts2.get(0).getArtifactType()).isEqualTo("SCREENSHOT");
    }

    private void submitTelemetry(String workerId, String incarnationId, ExecutionAssignmentPackage assignment,
            long claimGen, int stepIndex, String action, String status, String value) {
        AssignmentProgressRequestDto progressReq = new AssignmentProgressRequestDto();
        progressReq.setWorkerIncarnationId(incarnationId);
        progressReq.setExecutionId(assignment.getExecutionId());
        progressReq.setClaimGeneration(claimGen);
        progressReq.setStepIndex(stepIndex);
        progressReq.setAction(action);
        progressReq.setStatus(status);
        progressReq.setDurationMs(100L);
        progressReq.setDiagnostic(value);

        dispatchService.recordAssignmentProgress(workerId, incarnationId, assignment.getAssignmentId(), progressReq);
    }

    private void saveExecution(String executionId, String projectId) {
        ProjectEntity p = getOrCreateProject(projectId);
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setProject(p);
        entity.setTestCaseId("tc-" + executionId);
        entity.setTestCaseName("Test " + executionId);
        entity.setStatus(ExecutionStatus.RUNNING);
        entity.setStartTime(Instant.now());
        entity.setClaimExpiresAt(Instant.now().plusSeconds(60));
        entity.setClaimGeneration(1L);
        executionRepository.saveAndFlush(entity);
    }

    private ExecutionAssignmentPackage createTestPackage(String executionId, String projectId, String targetUrl,
            BrowserEngine engine) {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId(executionId);
        pkg.setProjectId(projectId);

        ExecutionAssignmentPackage.ExecutionConfigurationDto config = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        config.setBrowserEngine(engine.name());
        config.setBrowserChannel(engine.name().toLowerCase());
        config.setHeadless(true);
        config.setTimeoutMs(30000);
        pkg.setExecutionConfiguration(config);

        List<ExecutionAssignmentPackage.TestStepPayloadDto> steps = new ArrayList<>();

        ExecutionAssignmentPackage.TestStepPayloadDto s0 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        s0.setStepIndex(0);
        s0.setAction("OPEN_URL");
        s0.setTargetUrl(targetUrl);
        steps.add(s0);

        ExecutionAssignmentPackage.TestStepPayloadDto s1 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        s1.setStepIndex(1);
        s1.setAction("SET_TEXT");
        s1.setInputText("Value-" + engine.name());
        s1.setTargetObjectId("obj-input");
        steps.add(s1);

        ExecutionAssignmentPackage.TestStepPayloadDto s2 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        s2.setStepIndex(2);
        s2.setAction("CLICK");
        s2.setTargetObjectId("obj-button");
        steps.add(s2);

        ExecutionAssignmentPackage.TestStepPayloadDto s3 = new ExecutionAssignmentPackage.TestStepPayloadDto();
        s3.setStepIndex(3);
        s3.setAction("VERIFY_TEXT");
        s3.setInputText("Processed Value-" + engine.name());
        s3.setTargetObjectId("obj-title");
        steps.add(s3);

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto("tc-1",
                "Cross Browser Test", steps);
        pkg.setTestCase(tc);
        return pkg;
    }
}