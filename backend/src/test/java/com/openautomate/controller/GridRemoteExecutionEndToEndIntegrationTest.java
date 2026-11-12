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
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.TestObjectResolver;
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
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.grid.enabled=true",
        "openautomate.grid.bootstrap-token=owk_boot_remote_exec_test_token_789",
        "openautomate.grid.session-token-ttl-seconds=30",
        "openautomate.grid.heartbeat-interval-seconds=5"
})
class GridRemoteExecutionEndToEndIntegrationTest {

    private static final String BOOTSTRAP_TOKEN = "owk_boot_remote_exec_test_token_789";

    @LocalServerPort
    private int port;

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

            StepExecutor stepExecutor = new StepExecutor(new PlaywrightLocatorResolver(), new NetworkSafetyValidator(true));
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
                StepExecutionResult result = stepExecutor.executeStep(page, projectId, step, stepIdx, 10000, objectResolver);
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
}
