package com.openautomate.controller;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.grid.*;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.service.grid.ExecutionDispatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
                "openautomate.grid.enabled=true",
                "openautomate.grid.bootstrap-token=owk_boot_dispatch_secret_token_123",
                "openautomate.grid.session-token-ttl-seconds=30",
                "openautomate.grid.heartbeat-interval-seconds=5"
})
class GridDispatchEndToEndIntegrationTest {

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
        private com.openautomate.repository.ProjectJpaRepository projectRepository;

        @Autowired
        private com.openautomate.repository.UserJpaRepository userRepository;

        @Autowired
        private org.springframework.transaction.PlatformTransactionManager transactionManager;

        @Autowired
        private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

        private final Set<String> createdProjectIds = ConcurrentHashMap.newKeySet();

        @BeforeEach
        void setUp() {
                assignmentRepository.deleteAll();
                queueRepository.deleteAll();
        }

        @org.junit.jupiter.api.AfterEach
        void tearDown() {
                assignmentRepository.deleteAll();
                queueRepository.deleteAll();
                for (String projectId : createdProjectIds) {
                        jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projectId);
                        jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projectId);
                        jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projectId);
                        jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", projectId);
                        jdbcTemplate.update("DELETE FROM projects WHERE id = ?", projectId);
                }
                createdProjectIds.clear();
        }

        private com.openautomate.repository.entity.ProjectEntity getOrCreateProject(String projectId) {
                createdProjectIds.add(projectId);
                return projectRepository.findById(projectId).orElseGet(() -> {
                        org.springframework.transaction.support.TransactionTemplate tx =
                                        new org.springframework.transaction.support.TransactionTemplate(transactionManager);
                        return tx.execute(status -> {
                                com.openautomate.repository.entity.UserEntity user = new com.openautomate.repository.entity.UserEntity(
                                                "grid-admin-" + UUID.randomUUID().toString().substring(0, 8)
                                                                + "@openautomate.test",
                                                "$2a$12$N9qo8uLOICKgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy",
                                                "Grid Admin");
                                user = userRepository.saveAndFlush(user);

                                com.openautomate.repository.entity.ProjectEntity p = new com.openautomate.repository.entity.ProjectEntity(
                                                projectId,
                                                "E2E Grid Project " + projectId,
                                                "desc",
                                                com.openautomate.model.ProjectType.WEB,
                                                "/tmp/grid-test-" + projectId,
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

        private ExecutionEntity createExecution(String executionId, String projectId) {
                com.openautomate.repository.entity.ProjectEntity project = getOrCreateProject(projectId);
                ExecutionEntity entity = new ExecutionEntity();
                entity.setId(executionId);
                entity.setProject(project);
                entity.setTestCaseId("tc-1");
                entity.setTestCaseName("E2E Test");
                entity.setStatus(ExecutionStatus.QUEUED);
                entity.setStartTime(Instant.now());
                entity.setTotalSteps(1);
                entity.setClaimGeneration(1L);
                return executionRepository.save(entity);
        }

        private final HttpClient httpClient = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .build();

        private static final String BOOTSTRAP_TOKEN = "owk_boot_dispatch_secret_token_123";

        private String registerWorker(String workerId, String incarnationId) throws Exception {
                String baseUrl = "http://localhost:" + port;
                Map<String, Object> regPayload = new HashMap<>();
                regPayload.put("workerId", workerId);
                regPayload.put("workerIncarnationId", incarnationId);
                regPayload.put("hostname", workerId + ".grid.local");
                regPayload.put("os", "LINUX");
                regPayload.put("osVersion", "6.6.0");
                regPayload.put("architecture", "x86_64");
                regPayload.put("cpuCores", 4);
                regPayload.put("memoryMb", 8192);
                regPayload.put("maxConcurrency", 2);
                regPayload.put("labels", List.of("e2e-dispatch"));
                regPayload.put("capabilities", List.of(
                                Map.of(
                                                "browserEngine", "CHROMIUM",
                                                "browserChannel", "chromium",
                                                "browserVersion", "130.0.6723.58",
                                                "playwrightRevision", "1140",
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
        @DisplayName("End-to-End: Full dispatch lifecycle - Enqueue -> Poll & Claim (SKIP LOCKED) -> Ack -> Lease Heartbeat -> Cancellation")
        void testFullDispatchLifecycleE2E() throws Exception {
                String baseUrl = "http://localhost:" + port;
                String workerId = "worker-dispatch-e2e-01";
                String incarnationId = UUID.randomUUID().toString();
                String executionId = "exec-dispatch-e2e-" + UUID.randomUUID().toString().substring(0, 8);
                String projectId = "proj-e2e-dispatch";

                // 1. Register worker and acquire session token
                String sessionToken = registerWorker(workerId, incarnationId);
                assertThat(sessionToken).startsWith("owk_sess_");

                // 2. Create ExecutionEntity and enqueue into dispatch queue
                createExecution(executionId, projectId);

                ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
                pkg.setExecutionId(executionId);
                pkg.setProjectId(projectId);

                ExecutionDispatchQueueEntity queueEntity = dispatchService.enqueueExecution(
                                executionId,
                                projectId,
                                null,
                                100,
                                BrowserEngine.CHROMIUM,
                                "chromium",
                                pkg);
                assertThat(queueEntity).isNotNull();
                assertThat(queueEntity.getStatus()).isEqualTo(DispatchQueueStatus.QUEUED);

                // 3. Worker polls for assignment
                WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(
                                incarnationId, 1, List.of("CHROMIUM"), 5);

                HttpRequest pollRequest = HttpRequest.newBuilder()
                                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/poll"))
                                .header("Authorization", "Bearer " + sessionToken)
                                .header("Content-Type", "application/json")
                                .header("X-Worker-Id", workerId)
                                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(pollReq)))
                                .build();

                HttpResponse<String> pollResponse = httpClient.send(pollRequest, HttpResponse.BodyHandlers.ofString());
                assertThat(pollResponse.statusCode()).isEqualTo(200);

                WorkerAssignmentPollResponseDto pollResp = objectMapper.readValue(
                                pollResponse.body(), WorkerAssignmentPollResponseDto.class);
                assertThat(pollResp.isHasAssignment()).isTrue();
                ExecutionAssignmentPackage claimedPkg = pollResp.getAssignment();
                assertThat(claimedPkg).isNotNull();
                assertThat(claimedPkg.getExecutionId()).isEqualTo(executionId);
                assertThat(claimedPkg.getClaimGeneration()).isEqualTo(2L);
                String assignmentId = claimedPkg.getAssignmentId();
                assertThat(assignmentId).isNotNull();

                // Verify database state after claim
                ExecutionEntity execAfterClaim = executionRepository.findById(executionId).orElseThrow();
                assertThat(execAfterClaim.getClaimGeneration()).isEqualTo(2L);
                assertThat(execAfterClaim.getClaimedByWorker()).isEqualTo(workerId + ":" + incarnationId);

                ExecutionDispatchQueueEntity queueAfterClaim = queueRepository.findByExecutionId(executionId)
                                .orElseThrow();
                assertThat(queueAfterClaim.getStatus()).isEqualTo(DispatchQueueStatus.CLAIMED);

                // 4. Worker acknowledges assignment
                AssignmentAckRequestDto ackReq = new AssignmentAckRequestDto(incarnationId, executionId, 2L);

                HttpRequest ackRequest = HttpRequest.newBuilder()
                                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/"
                                                + assignmentId + "/ack"))
                                .header("Authorization", "Bearer " + sessionToken)
                                .header("Content-Type", "application/json")
                                .header("X-Worker-Id", workerId)
                                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(ackReq)))
                                .build();

                HttpResponse<String> ackResponse = httpClient.send(ackRequest, HttpResponse.BodyHandlers.ofString());
                assertThat(ackResponse.statusCode()).isEqualTo(200);

                AssignmentAckResponseDto ackResp = objectMapper.readValue(ackResponse.body(),
                                AssignmentAckResponseDto.class);
                assertThat(ackResp.isAcknowledged()).isTrue();
                assertThat(ackResp.getStatus()).isEqualTo("ASSIGNED");

                // Verify DB states after acknowledgment (Phase 2 of two-way handshake)
                ExecutionEntity execAfterAck = executionRepository.findById(executionId).orElseThrow();
                assertThat(execAfterAck.getStatus()).isEqualTo(ExecutionStatus.RUNNING);

                ExecutionDispatchQueueEntity queueAfterAck = queueRepository.findByExecutionId(executionId)
                                .orElseThrow();
                assertThat(queueAfterAck.getStatus()).isEqualTo(DispatchQueueStatus.ASSIGNED);

                ExecutionWorkerAssignmentEntity assignmentEntity = assignmentRepository.findByAssignmentId(assignmentId)
                                .orElseThrow();
                assertThat(assignmentEntity.getStatus())
                                .isEqualTo(com.openautomate.model.grid.AssignmentStatus.ASSIGNED);

                // 5. Worker sends claim lease heartbeat
                AssignmentHeartbeatRequestDto hbReq = new AssignmentHeartbeatRequestDto(incarnationId, executionId, 2L);

                HttpRequest hbRequest = HttpRequest.newBuilder()
                                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/"
                                                + assignmentId + "/heartbeat"))
                                .header("Authorization", "Bearer " + sessionToken)
                                .header("Content-Type", "application/json")
                                .header("X-Worker-Id", workerId)
                                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbReq)))
                                .build();

                HttpResponse<String> hbResponse = httpClient.send(hbRequest, HttpResponse.BodyHandlers.ofString());
                assertThat(hbResponse.statusCode()).isEqualTo(200);

                AssignmentHeartbeatResponseDto hbResp = objectMapper.readValue(hbResponse.body(),
                                AssignmentHeartbeatResponseDto.class);
                assertThat(hbResp.isRenewed()).isTrue();
                assertThat(hbResp.isCancellationRequested()).isFalse();

                // 6. Fencing validation: Attempting heartbeat with stale generation (gen 1)
                // returns 409
                AssignmentHeartbeatRequestDto staleHbReq = new AssignmentHeartbeatRequestDto(incarnationId, executionId,
                                1L);

                HttpRequest staleHbRequest = HttpRequest.newBuilder()
                                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/assignments/"
                                                + assignmentId + "/heartbeat"))
                                .header("Authorization", "Bearer " + sessionToken)
                                .header("Content-Type", "application/json")
                                .header("X-Worker-Id", workerId)
                                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(staleHbReq)))
                                .build();

                HttpResponse<String> staleHbResponse = httpClient.send(staleHbRequest,
                                HttpResponse.BodyHandlers.ofString());
                assertThat(staleHbResponse.statusCode()).isEqualTo(409);

                // 7. Cancellation handling: Cancel execution in DB and verify worker heartbeat
                // detects cancellation
                execAfterAck.setStatus(ExecutionStatus.CANCELLED);
                execAfterAck.setCancellationReason("Integration test cancellation");
                executionRepository.save(execAfterAck);

                HttpResponse<String> cancelDetectHbResponse = httpClient.send(hbRequest,
                                HttpResponse.BodyHandlers.ofString());
                assertThat(cancelDetectHbResponse.statusCode()).isEqualTo(200);

                AssignmentHeartbeatResponseDto cancelDetectResp = objectMapper.readValue(
                                cancelDetectHbResponse.body(), AssignmentHeartbeatResponseDto.class);
                assertThat(cancelDetectResp.isCancellationRequested()).isTrue();
        }

        @Test
        @DisplayName("End-to-End: Concurrent polling workers claim distinct tasks without duplication (SKIP LOCKED)")
        void testConcurrentWorkerPollingExclusivity() throws Exception {
                String baseUrl = "http://localhost:" + port;
                int workerCount = 3;
                int taskCount = 2;

                List<String> workerIds = new ArrayList<>();
                List<String> incarnationIds = new ArrayList<>();
                List<String> sessionTokens = new ArrayList<>();

                for (int i = 0; i < workerCount; i++) {
                        String wId = "worker-conc-" + i + "-" + UUID.randomUUID().toString().substring(0, 6);
                        String incId = UUID.randomUUID().toString();
                        String token = registerWorker(wId, incId);
                        workerIds.add(wId);
                        incarnationIds.add(incId);
                        sessionTokens.add(token);
                }

                // Enqueue 2 tasks
                List<String> execIds = new ArrayList<>();
                for (int i = 0; i < taskCount; i++) {
                        String eId = "exec-conc-" + i + "-" + UUID.randomUUID().toString().substring(0, 6);
                        execIds.add(eId);
                        createExecution(eId, "proj-conc");

                        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
                        pkg.setExecutionId(eId);
                        pkg.setProjectId("proj-conc");

                        dispatchService.enqueueExecution(
                                        eId, "proj-conc", null, 100, BrowserEngine.CHROMIUM, "chromium", pkg);
                }

                // Concurrent polling across 3 threads
                ExecutorService pool = Executors.newFixedThreadPool(workerCount);
                CountDownLatch startLatch = new CountDownLatch(1);
                List<Future<WorkerAssignmentPollResponseDto>> futures = new ArrayList<>();

                for (int i = 0; i < workerCount; i++) {
                        final int idx = i;
                        futures.add(pool.submit(() -> {
                                startLatch.await();
                                WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto(
                                                incarnationIds.get(idx), 1, List.of("CHROMIUM"), 5);
                                HttpRequest pollRequest = HttpRequest.newBuilder()
                                                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerIds.get(idx)
                                                                + "/assignments/poll"))
                                                .header("Authorization", "Bearer " + sessionTokens.get(idx))
                                                .header("Content-Type", "application/json")
                                                .header("X-Worker-Id", workerIds.get(idx))
                                                .POST(HttpRequest.BodyPublishers
                                                                .ofString(objectMapper.writeValueAsString(req)))
                                                .build();

                                HttpResponse<String> resp = httpClient.send(pollRequest,
                                                HttpResponse.BodyHandlers.ofString());
                                return objectMapper.readValue(resp.body(), WorkerAssignmentPollResponseDto.class);
                        }));
                }

                startLatch.countDown();
                pool.shutdown();
                boolean finished = pool.awaitTermination(15, TimeUnit.SECONDS);
                assertThat(finished).isTrue();

                Set<String> claimedExecutions = new HashSet<>();
                int assignedCount = 0;
                int emptyCount = 0;

                for (Future<WorkerAssignmentPollResponseDto> f : futures) {
                        WorkerAssignmentPollResponseDto r = f.get();
                        if (r.isHasAssignment() && r.getAssignment() != null) {
                                assignedCount++;
                                boolean unique = claimedExecutions.add(r.getAssignment().getExecutionId());
                                assertThat(unique).as("Execution was claimed more than once! Duplicate claim!")
                                                .isTrue();
                        } else {
                                emptyCount++;
                        }
                }

                assertThat(assignedCount).isEqualTo(2);
                assertThat(emptyCount).isEqualTo(1);
                assertThat(claimedExecutions).containsExactlyInAnyOrderElementsOf(execIds);
        }
}
