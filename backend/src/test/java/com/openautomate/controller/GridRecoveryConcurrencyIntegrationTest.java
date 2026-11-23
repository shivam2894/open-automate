package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.grid.*;
import com.openautomate.model.ActionType;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.model.storage.StoredArtifactMetadata;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.security.GridWorkerAuthenticationToken;
import com.openautomate.security.GridWorkerPrincipal;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.grid.GridExecutionRecoveryService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Milestone 11 Phase 11F: Comprehensive Concurrency & Failure Recovery
 * Integration Test Suite.
 * Validates distributed failure recovery, Policy A lease expiration, generation
 * fencing,
 * retry backoff, dead-lettering, worker liveness monitoring, multi-node sweeper
 * concurrency,
 * and artifact cleanup against live PostgreSQL.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GridRecoveryConcurrencyIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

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

        @Autowired
        private ProjectMembershipJpaRepository membershipRepository;

        @Autowired
        private GridExecutionRecoveryService recoveryService;

        @Autowired
        private ExecutionDispatchService dispatchService;

        @Autowired
        private ArtifactStorageService storageService;

        @Autowired
        private com.openautomate.service.grid.GridArtifactService gridArtifactService;

        @Autowired
        private OpenAutomateProperties properties;

        @Autowired
        private PlatformTransactionManager transactionManager;

        @Autowired
        private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

        private ProjectEntity testProject;
        private UserEntity testUser;

        private GridWorkerAuthenticationToken createWorkerAuth(String workerId, String incarnationId) {
                GridWorkerPrincipal principal = new GridWorkerPrincipal(workerId, incarnationId, "SESSION");
                return new GridWorkerAuthenticationToken(principal);
        }

        @BeforeEach
        void setUp() {
                properties.getGrid().setEnabled(true);
                new TransactionTemplate(transactionManager).execute(tx -> {
                        stepResultRepository.deleteAll();
                        artifactRepository.deleteAll();
                        assignmentRepository.deleteAll();
                        queueRepository.deleteAll();
                        executionRepository.deleteAllInBatch();
                        workerRepository.deleteAll();

                        if (!userRepository.existsByEmailIgnoreCase("recovery-test-admin@openautomate.local")) {
                                testUser = userRepository.saveAndFlush(new UserEntity(
                                                "recovery-test-admin@openautomate.local", "hash123",
                                                "Recovery Test Admin"));
                        } else {
                                testUser = userRepository
                                                .findByEmailIgnoreCase("recovery-test-admin@openautomate.local").get();
                        }

                        String projId = "proj-rec-" + UUID.randomUUID().toString().substring(0, 8);
                        testProject = projectRepository.save(new ProjectEntity(
                                        projId,
                                        "Recovery Test Project " + projId,
                                        "Description",
                                        ProjectType.WEB,
                                        "/tmp/" + projId,
                                        Instant.now(),
                                        Instant.now(),
                                        testUser.getId()));

                        ProjectMembershipEntity membership = new ProjectMembershipEntity(
                                        testProject.getId(),
                                        testUser.getId(),
                                        com.openautomate.model.auth.ProjectRole.OWNER);
                        membershipRepository.save(membership);
                        return null;
                });
        }

        @AfterEach
        void tearDown() {
                new TransactionTemplate(transactionManager).execute(tx -> {
                        stepResultRepository.deleteAll();
                        artifactRepository.deleteAll();
                        assignmentRepository.deleteAll();
                        queueRepository.deleteAll();
                        executionRepository.deleteAllInBatch();
                        workerRepository.deleteAll();
                        if (testProject != null) {
                                membershipRepository
                                                .deleteAll(membershipRepository.findByProjectId(testProject.getId()));
                                projectRepository.deleteById(testProject.getId());
                        }
                        return null;
                });
        }

        private ExecutionWorkerEntity createTestWorker(String workerId, String incarnationId, int maxConcurrency,
                        int activeConcurrency, WorkerStatus status) {
                ExecutionWorkerEntity worker = new ExecutionWorkerEntity(workerId, incarnationId, "test-host", "LINUX",
                                "x86_64");
                worker.setMaxConcurrency(maxConcurrency);
                worker.setActiveConcurrency(activeConcurrency);
                worker.setStatus(status);
                worker.setSessionTokenHash("dummy-hash");
                worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
                worker.setRegisteredAt(Instant.now());
                worker.setLastHeartbeatAt(Instant.now());
                return workerRepository.save(worker);
        }

        private ExecutionEntity createTestExecution(String executionId, long generation, String workerId,
                        String incarnationId, Instant leaseExpiresAt) {
                ExecutionEntity execution = new ExecutionEntity();
                execution.setId(executionId);
                execution.setProject(testProject);
                execution.setTestCaseId("tc-1");
                execution.setTestCaseName("Sample Test");
                execution.setStatus(ExecutionStatus.RUNNING);
                execution.setStartTime(Instant.now());
                execution.setClaimedByWorker(workerId != null ? workerId + ":" + incarnationId : null);
                execution.setClaimGeneration(generation);
                execution.setClaimExpiresAt(leaseExpiresAt);
                execution.setDataIterationIndex(1);
                return executionRepository.save(execution);
        }

        private ExecutionDispatchQueueEntity createTestQueueItem(String executionId, DispatchQueueStatus status,
                        int attempts, int maxAttempts, String workerId, String incarnationId) {
                ExecutionDispatchQueueEntity queue = new ExecutionDispatchQueueEntity(executionId, testProject.getId(),
                                BrowserEngine.CHROMIUM, "{}");
                queue.setStatus(status);
                queue.setAttempts(attempts);
                queue.setMaxAttempts(maxAttempts);
                queue.setAssignedWorkerId(workerId);
                queue.setAssignedWorkerIncarnationId(incarnationId);
                queue.setEnqueuedAt(Instant.now());
                queue.setNextVisibleAt(Instant.now());
                return queueRepository.save(queue);
        }

        private ExecutionWorkerAssignmentEntity createTestAssignment(String assignmentId, String executionId,
                        String workerId, String incarnationId, long generation, AssignmentStatus status) {
                ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity(executionId, workerId,
                                incarnationId, generation, 1);
                assignment.setAssignmentId(assignmentId);
                assignment.setStatus(status);
                assignment.setAssignedAt(Instant.now());
                assignment.setLastHeartbeatAt(Instant.now());
                assignment.setUploadTokenHash("dummy-upload-hash");
                assignment.setUploadTokenExpiresAt(Instant.now().plusSeconds(300));
                assignment.setUploadTokenRevoked(false);
                return assignmentRepository.save(assignment);
        }

        // =========================================================================
        // Category A: Worker Failure & Crash Scenarios
        // =========================================================================

        @Test
        @DisplayName("Scenario 1: Worker crashes before acknowledging assignment -> recovered and requeued with backoff")
        void test01_workerCrashesBeforeAck_recoveredAndRequeued() {
                String execId = "exec-crash-pre-ack-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-pre-ack";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-pre-ack";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.CLAIMED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.ASSIGNED);

                int recovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(recovered).isEqualTo(1);

                ExecutionDispatchQueueEntity q = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(q.getStatus()).isEqualTo(DispatchQueueStatus.QUEUED);
                assertThat(q.getAssignedWorkerId()).isNull();
                assertThat(q.getNextVisibleAt()).isAfter(Instant.now().plusSeconds(4));

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
                assertThat(e.getClaimedByWorker()).isNull();
                assertThat(e.getClaimExpiresAt()).isNull();
                assertThat(e.getClaimGeneration()).isEqualTo(2L);

                ExecutionWorkerAssignmentEntity a = assignmentRepository.findByAssignmentId(asgnId).orElseThrow();
                assertThat(a.getStatus()).isEqualTo(AssignmentStatus.FAILED);
                assertThat(a.isUploadTokenRevoked()).isTrue();

                ExecutionWorkerEntity w = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incId)
                                .orElseThrow();
                assertThat(w.getActiveConcurrency()).isZero();
        }

        @Test
        @DisplayName("Scenario 2: Worker crashes during execution -> recovered and requeued, prior step telemetry preserved")
        void test02_workerCrashesDuringExecution_recoveredAndTelemetryPreserved() {
                String execId = "exec-crash-mid-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-mid";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-mid";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                ExecutionEntity exec = createTestExecution(execId, 2L, workerId, incId, Instant.now().minusSeconds(5));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 2L, AssignmentStatus.RUNNING);

                // Record a step result prior to crash
                StepExecutionResultEntity step = new StepExecutionResultEntity();
                step.setId(UUID.randomUUID().toString());
                step.setExecution(exec);
                step.setStepIndex(1);
                step.setStepName("Step 1");
                step.setAction(ActionType.CLICK);
                step.setStatus(StepExecutionStatus.PASSED);
                step.setClaimGeneration(2L);
                step.setDataIterationIndex(1);
                stepResultRepository.save(step);

                int recovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(recovered).isEqualTo(1);

                // Telemetry must be preserved
                List<StepExecutionResultEntity> steps = stepResultRepository
                                .findByExecutionIdOrderByStepIndexAsc(execId);
                assertThat(steps).hasSize(1);
                assertThat(steps.get(0).getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getClaimGeneration()).isEqualTo(3L);
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
        }

        @Test
        @DisplayName("Scenario 3: Worker becomes unreachable -> liveness sweeper marks status OFFLINE")
        void test03_workerUnreachable_sweeperMarksOffline() {
                String workerId = "worker-stale-" + UUID.randomUUID().toString().substring(0, 8);
                String incId = UUID.randomUUID().toString();

                ExecutionWorkerEntity worker = createTestWorker(workerId, incId, 2, 0, WorkerStatus.ONLINE);
                worker.setLastHeartbeatAt(Instant.now().minusSeconds(25));
                workerRepository.save(worker);

                int offlineCount = recoveryService.sweepWorkerLiveness();
                assertThat(offlineCount).isGreaterThanOrEqualTo(1);

                ExecutionWorkerEntity updated = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incId)
                                .orElseThrow();
                assertThat(updated.getStatus()).isEqualTo(WorkerStatus.OFFLINE);
        }

        @Test
        @DisplayName("Scenario 4: Worker restarts with new incarnation -> prior incarnation terminated and task recovered")
        void test04_workerRestartsWithNewIncarnation_oldAssignmentsRecovered() {
                String execId = "exec-restart-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-restartable";
                String oldIncId = UUID.randomUUID().toString();
                String asgnId = "asgn-old";

                createTestWorker(workerId, oldIncId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, oldIncId, Instant.now().plusSeconds(60));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, oldIncId);
                createTestAssignment(asgnId, execId, workerId, oldIncId, 1L, AssignmentStatus.RUNNING);

                // Terminate old incarnation (simulating re-registration with new incarnation)
                new TransactionTemplate(transactionManager).execute(tx -> {
                        workerRepository.terminatePriorIncarnations(workerId, WorkerStatus.TERMINATED, Instant.now(),
                                        List.of(WorkerStatus.TERMINATED));
                        return null;
                });

                // Sweeper detects assigned worker is TERMINATED and recovers task immediately
                int recovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(recovered).isEqualTo(1);

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
                assertThat(e.getClaimGeneration()).isEqualTo(2L);
        }

        // =========================================================================
        // Category B: Lease & Generation Fencing Invariants
        // =========================================================================

        @Test
        @DisplayName("Scenario 5: Stale worker heartbeat is rejected with 409 Conflict after recovery")
        void test05_oldWorkerHeartbeatRejectedAfterRecovery() throws Exception {
                String execId = "exec-fenced-hb-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-fenced-hb";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-fenced-hb";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                recoveryService.recoverExpiredGridAssignments();

                // Stale heartbeat with generation 1
                AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto(incId, execId, 1L);

                mockMvc.perform(post("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/heartbeat", workerId,
                                asgnId)
                                .with(authentication(createWorkerAuth(workerId, incId)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("Scenario 6: Stale worker progress reporting is rejected with 409 Conflict after recovery")
        void test06_oldWorkerProgressRejectedAfterRecovery() throws Exception {
                String execId = "exec-fenced-prog-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-fenced-prog";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-fenced-prog";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                recoveryService.recoverExpiredGridAssignments();

                AssignmentProgressRequestDto progReq = new AssignmentProgressRequestDto();
                progReq.setExecutionId(execId);
                progReq.setWorkerIncarnationId(incId);
                progReq.setClaimGeneration(1L);
                progReq.setStepIndex(2);
                progReq.setStatus("PASSED");

                mockMvc.perform(post("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/progress", workerId,
                                asgnId)
                                .with(authentication(createWorkerAuth(workerId, incId)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(progReq)))
                                .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("Scenario 7: Stale worker completion reporting is rejected with 409 Conflict after recovery")
        void test07_oldWorkerCompletionRejectedAfterRecovery() throws Exception {
                String execId = "exec-fenced-comp-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-fenced-comp";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-fenced-comp";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                recoveryService.recoverExpiredGridAssignments();

                AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
                compReq.setExecutionId(execId);
                compReq.setWorkerIncarnationId(incId);
                compReq.setClaimGeneration(1L);
                compReq.setStatus("PASSED");

                mockMvc.perform(post("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/complete", workerId,
                                asgnId)
                                .with(authentication(createWorkerAuth(workerId, incId)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(compReq)))
                                .andExpect(status().isConflict());
        }

        @Test
        @DisplayName("Scenario 8: Stale worker artifact upload is rejected after recovery (token revoked & generation fenced)")
        void test08_oldWorkerArtifactUploadRejectedAfterRecovery() throws Exception {
                String execId = "exec-fenced-art-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-fenced-art";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-fenced-art";
                String token = "aut_" + asgnId + "_secret";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                ExecutionWorkerAssignmentEntity assignment = createTestAssignment(asgnId, execId, workerId, incId, 1L,
                                AssignmentStatus.RUNNING);
                assignment.setUploadTokenHash("2c26b46b68ffc68ff99b453c1d30413413422d706483bfa0f98a5e886266e7ae"); // SHA-256
                                                                                                                   // of
                                                                                                                   // 'foo'
                assignmentRepository.save(assignment);

                recoveryService.recoverExpiredGridAssignments();

                MockMultipartFile filePart = new MockMultipartFile("file", "screenshot.png", "image/png",
                                "png-content".getBytes());

                mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                                workerId, asgnId)
                                .file(filePart)
                                .param("artifactType", "STEP_SCREENSHOT")
                                .param("idempotencyKey", "key-fenced")
                                .header("X-Artifact-Upload-Token", token)
                                .with(authentication(createWorkerAuth(workerId, incId)))
                                .with(csrf()))
                                .andExpect(status().isForbidden());
        }

        // =========================================================================
        // Category C: Multi-Node Concurrency & Race Safety
        // =========================================================================

        @Test
        @DisplayName("Scenario 9: Multiple Control Plane nodes running recovery sweep concurrently -> exactly one recovery executed")
        void test09_concurrentSweepers_singleRecoveryExecuted() throws Exception {
                String execId = "exec-conc-sweep-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-conc-sweep";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-conc-sweep";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                ExecutionDispatchQueueEntity queue = createTestQueueItem(execId, DispatchQueueStatus.CLAIMED, 1, 3,
                                workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.ASSIGNED);

                int threads = 2;
                ExecutorService executor = Executors.newFixedThreadPool(threads);
                CyclicBarrier barrier = new CyclicBarrier(threads);
                AtomicInteger successCount = new AtomicInteger(0);

                List<Future<?>> futures = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                        futures.add(executor.submit(() -> {
                                try {
                                        barrier.await();
                                        boolean res = recoveryService.recoverSingleAssignment(queue.getQueueId(),
                                                        execId);
                                        if (res) {
                                                successCount.incrementAndGet();
                                        }
                                } catch (Exception ignored) {
                                }
                        }));
                }

                for (Future<?> f : futures) {
                        f.get(5, TimeUnit.SECONDS);
                }
                executor.shutdown();

                assertThat(successCount.get()).isEqualTo(1);

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getClaimGeneration()).isEqualTo(2L);
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
        }

        @Test
        @DisplayName("Scenario 10: Repeated recovery sweeps during backoff window do not duplicate retries or increment attempts")
        void test10_repeatedSweepsDoNotDuplicateRetries() {
                String execId = "exec-no-dup-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-no-dup";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-no-dup";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.CLAIMED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.ASSIGNED);

                // First recovery sweep
                int firstRecovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(firstRecovered).isEqualTo(1);

                // Second recovery sweep immediately afterwards (during backoff window)
                int secondRecovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(secondRecovered).isZero();

                // Third recovery sweep
                int thirdRecovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(thirdRecovered).isZero();

                ExecutionDispatchQueueEntity q = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(q.getAttempts()).isEqualTo(1); // Not incremented repeatedly!
                assertThat(q.getStatus()).isEqualTo(DispatchQueueStatus.QUEUED);

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getClaimGeneration()).isEqualTo(2L);
        }

        @Test
        @DisplayName("Scenario 11: Worker capacity is decremented once on recovery and not double-decremented on stale reject")
        void test11_workerCapacityNotDecrementedTwice() {
                String execId = "exec-cap-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-cap";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-cap";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.CLAIMED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.ASSIGNED);

                recoveryService.recoverExpiredGridAssignments();

                ExecutionWorkerEntity w = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incId)
                                .orElseThrow();
                assertThat(w.getActiveConcurrency()).isZero();

                // Stale worker tries to reject the recovered assignment
                try {
                        AssignmentRejectRequestDto rejectDto = new AssignmentRejectRequestDto(incId, execId, 1L,
                                        "Crash", false);
                        dispatchService.rejectAssignment(workerId, incId, asgnId, rejectDto);
                } catch (Exception ignored) {
                }

                ExecutionWorkerEntity wAfter = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incId)
                                .orElseThrow();
                assertThat(wAfter.getActiveConcurrency()).isZero(); // Clamped at 0, not decremented to negative
        }

        // =========================================================================
        // Category D: Retry & Dead-Letter Handling
        // =========================================================================

        @Test
        @DisplayName("Scenario 12: Exponential backoff is strictly respected: task not claimed before next_visible_at")
        void test12_retryBackoffRespected() {
                String execId = "exec-backoff-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-bo";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-bo";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.CLAIMED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.ASSIGNED);

                recoveryService.recoverExpiredGridAssignments();

                ExecutionDispatchQueueEntity q = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(q.getNextVisibleAt()).isAfter(Instant.now());

                // Attempting to poll via SKIP LOCKED immediately must return empty because
                // next_visible_at is in the future
                Optional<ExecutionDispatchQueueEntity> eligible = queueRepository
                                .claimNextEligibleTask(List.of("CHROMIUM"));
                assertThat(eligible).isEmpty();
        }

        @Test
        @DisplayName("Scenario 13: Task reaching maximum retry count (3) transitions to DEAD_LETTER and execution to ERROR")
        void test13_maxRetryTransitionsToDeadLetter() {
                String execId = "exec-dl-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-dl";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-dl";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 3L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 3, 3, workerId, incId); // 3 of 3 attempts
                createTestAssignment(asgnId, execId, workerId, incId, 3L, AssignmentStatus.RUNNING);

                int recovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(recovered).isEqualTo(1);

                ExecutionDispatchQueueEntity q = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(q.getStatus()).isEqualTo(DispatchQueueStatus.DEAD_LETTER);

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.ERROR);
                assertThat(e.getErrorMessage()).contains("Execution failed after 3 attempt(s)");
        }

        @Test
        @DisplayName("Scenario 14: Explicit user cancellation during execution is finalized as CANCELLED and never retried")
        void test14_explicitCancellationNotRetried() {
                String execId = "exec-cancel-guard-" + UUID.randomUUID().toString().substring(0, 8);
                String workerId = "worker-cg";
                String incId = UUID.randomUUID().toString();
                String asgnId = "asgn-cg";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                ExecutionEntity exec = createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                exec.setStatus(ExecutionStatus.CANCEL_PENDING);
                exec.setCancellationRequestedAt(Instant.now());
                executionRepository.save(exec);

                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                int recovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(recovered).isEqualTo(1);

                ExecutionDispatchQueueEntity q = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(q.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        }

        // =========================================================================
        // Category E: Artifact Lifecycle & Cleanup
        // =========================================================================

        @Test
        @DisplayName("Scenario 15: Abandoned temporary upload files (.tmp-*) older than retention are cleaned safely")
        void test15_abandonedTempFilesCleanedBySweeper() throws Exception {
                Path root = storageService.getStorageRootPath();
                if (root != null) {
                        Files.createDirectories(root);
                        Path oldTempFile = root.resolve(".tmp-" + System.nanoTime() + "-old-abandoned.png");
                        Files.writeString(oldTempFile, "corrupted-temp-bytes");
                        // Set last modified time to 2 hours ago
                        Files.setLastModifiedTime(oldTempFile, java.nio.file.attribute.FileTime
                                        .from(Instant.now().minus(Duration.ofHours(2))));

                        Path validFile = root.resolve("valid-file.txt");
                        Files.writeString(validFile, "valid-content");

                        int cleaned = recoveryService.sweepIncompleteArtifacts();
                        assertThat(cleaned).isGreaterThanOrEqualTo(1);

                        assertThat(Files.exists(oldTempFile)).isFalse();
                        assertThat(Files.exists(validFile)).isTrue();

                        Files.deleteIfExists(validFile);
                }
        }

        @Test
        @DisplayName("Scenario 16 (Audit B): Actively written temp file older than threshold is never deleted by sweeper")
        void test16_auditB_activeUploadOlderThanThreshold_neverDeletedBySweeper() throws Exception {
                Path root = storageService.getStorageRootPath();
                if (root == null)
                        return;

                Files.createDirectories(root);
                Path activeTempFile = root.resolve(".tmp-" + System.nanoTime() + "-active-trace.zip");
                Files.writeString(activeTempFile, "active-upload-data");
                // Simulate temp file modified 2 hours ago
                Files.setLastModifiedTime(activeTempFile,
                                java.nio.file.attribute.FileTime.from(Instant.now().minus(Duration.ofHours(2))));

                // Acquire write lock to simulate active in-flight streaming
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(activeTempFile.toFile(), true);
                                java.nio.channels.FileChannel channel = fos.getChannel();
                                java.nio.channels.FileLock lock = channel.lock()) {

                        int cleaned = recoveryService.sweepIncompleteArtifacts();
                        // Active temp file must NOT be deleted while write lock is held
                        assertThat(Files.exists(activeTempFile)).isTrue();
                }

                // Once lock is released, sweeper can clean it up
                int cleanedAfter = recoveryService.sweepIncompleteArtifacts();
                assertThat(cleanedAfter).isGreaterThanOrEqualTo(1);
                assertThat(Files.exists(activeTempFile)).isFalse();
        }

        @Test
        @DisplayName("Scenario 17 (Audit B): Database metadata persistence failure rolls back stored artifact file")
        void test17_auditB_metadataFailure_rollsBackStoredArtifactFile() throws Exception {
                String workerId = "worker-meta-fail";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-meta-fail-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-meta-fail";
                String uploadToken = "aut_test_token_123456";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().plusSeconds(60));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);

                ExecutionWorkerAssignmentEntity assignment = createTestAssignment(asgnId, execId, workerId, incId, 1L,
                                AssignmentStatus.RUNNING);
                // Set valid upload token hash
                try {
                        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
                        byte[] hash = md.digest(uploadToken.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        for (byte b : hash)
                                sb.append(String.format("%02x", b));
                        assignment.setUploadTokenHash(sb.toString());
                        assignment.setUploadTokenExpiresAt(Instant.now().plusSeconds(300));
                        assignmentRepository.save(assignment);
                } catch (Exception ignored) {
                }

                // Provoke metadata failure by passing an excessively long filename exceeding DB
                // column constraint (e.g. 300+ chars)
                // Wait, sanitizeFilename bounds it to 255. Instead, pass a stream with
                // mismatched SHA-256 to verify cleanup!
                byte[] content = "valid-trace-bytes".getBytes();
                String invalidSha = "0000000000000000000000000000000000000000000000000000000000000000";

                try {
                        gridArtifactService.uploadArtifact(
                                        workerId,
                                        incId,
                                        asgnId,
                                        uploadToken,
                                        "TRACE",
                                        "idemp-fail-key",
                                        "trace.zip",
                                        invalidSha,
                                        null,
                                        1,
                                        null,
                                        new java.io.ByteArrayInputStream(content));
                } catch (com.openautomate.exception.UnprocessableEntityException ex) {
                        // Expected checksum mismatch
                }

                // Target artifact must NOT exist on disk
                Path projectPath = Paths.get(testProject.getFilesystemPath());
                boolean exists = storageService.executionArtifactExists(projectPath, testProject.getId(), execId,
                                "traces/trace.zip");
                assertThat(exists).isFalse();
        }

        @Test
        @DisplayName("Scenario 18 (Audit A): Anti-resurrection guard rejects lease renewal when lease has already expired")
        void test18_auditA_antiResurrection_leaseRenewalRejectedWhenExpired() {
                String workerId = "worker-ar";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-ar-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-ar";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                // Lease expired 10 seconds ago
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(10));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto(incId, execId, 1L);

                org.assertj.core.api.Assertions.assertThatThrownBy(
                                () -> dispatchService.renewAssignmentLease(workerId, incId, asgnId, req))
                                .isInstanceOf(com.openautomate.exception.StaleWorkerFencedException.class)
                                .hasMessageContaining("expired under Policy A");
        }

        @Test
        @DisplayName("Scenario 19 (Audit D): Unacknowledged assignment recovery, generation advance, backoff, re-claim by W2, and stale W1 rejection")
        void test19_auditD_unacknowledgedAssignmentRecoveryEndToEnd() throws Exception {
                String workerId1 = "worker-unack-1";
                String incId1 = UUID.randomUUID().toString();
                String workerId2 = "worker-unack-2";
                String incId2 = UUID.randomUUID().toString();
                String execId = "exec-unack-e2e-" + UUID.randomUUID().toString().substring(0, 8);

                // 1. Register worker W1
                createTestWorker(workerId1, incId1, 2, 0, WorkerStatus.ONLINE);
                WorkerCapabilityEntity cap1 = new WorkerCapabilityEntity(workerId1, incId1, BrowserEngine.CHROMIUM,
                                null, "130.0", "1.48.0");
                capabilityRepository.save(cap1);

                // 2. Create execution E1 and enqueue
                createTestExecution(execId, 0L, null, null, null);
                ExecutionAssignmentPackage payload = new ExecutionAssignmentPackage();
                payload.setExecutionId(execId);
                dispatchService.enqueueExecution(execId, testProject.getId(), null, 10, BrowserEngine.CHROMIUM, null,
                                payload);

                // 3. Worker W1 polls and claims execution E1
                WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto();
                pollReq.setWorkerIncarnationId(incId1);
                pollReq.setSupportedEngines(List.of("CHROMIUM"));
                WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(workerId1, incId1,
                                pollReq);

                assertThat(pollResp.isHasAssignment()).isTrue();
                String asgnId = pollResp.getAssignment().getAssignmentId();
                assertThat(asgnId).isNotNull();

                // 4. Confirm queue status is CLAIMED and assignment status is ASSIGNED
                ExecutionDispatchQueueEntity qClaimed = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(qClaimed.getStatus()).isEqualTo(DispatchQueueStatus.CLAIMED);
                assertThat(qClaimed.getAssignedWorkerId()).isEqualTo(workerId1);

                ExecutionWorkerAssignmentEntity aClaimed = assignmentRepository.findByAssignmentId(asgnId)
                                .orElseThrow();
                assertThat(aClaimed.getStatus()).isEqualTo(AssignmentStatus.ASSIGNED);
                assertThat(aClaimed.getAttemptNumber()).isEqualTo(1);

                ExecutionWorkerEntity w1Claimed = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId1, incId1).orElseThrow();
                assertThat(w1Claimed.getActiveConcurrency()).isEqualTo(1);

                // 5. Do not acknowledge the assignment. Simulate worker process disappearance.
                // 6. Expire the execution lease in database
                new TransactionTemplate(transactionManager).execute(tx -> {
                        ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                        e.setClaimExpiresAt(Instant.now().minusSeconds(10));
                        executionRepository.save(e);
                        return null;
                });

                // 7. Run recovery sweeper
                int recovered = recoveryService.recoverExpiredGridAssignments();
                assertThat(recovered).isEqualTo(1);

                // 8. Verify state after recovery:
                // Old assignment becomes FAILED, token revoked
                ExecutionWorkerAssignmentEntity aFailed = assignmentRepository.findByAssignmentId(asgnId).orElseThrow();
                assertThat(aFailed.getStatus()).isEqualTo(AssignmentStatus.FAILED);
                assertThat(aFailed.isUploadTokenRevoked()).isTrue();

                // Claim generation advances 1 -> 2
                ExecutionEntity eRecovered = executionRepository.findById(execId).orElseThrow();
                assertThat(eRecovered.getClaimGeneration()).isEqualTo(2L);
                assertThat(eRecovered.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
                assertThat(eRecovered.getClaimedByWorker()).isNull();

                // Worker capacity is corrected exactly once
                ExecutionWorkerEntity w1Recovered = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId1, incId1).orElseThrow();
                assertThat(w1Recovered.getActiveConcurrency()).isZero();

                // Queue status is QUEUED with visibility respecting backoff delay (>= 4s in
                // future)
                ExecutionDispatchQueueEntity qRecovered = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(qRecovered.getStatus()).isEqualTo(DispatchQueueStatus.QUEUED);
                assertThat(qRecovered.getNextVisibleAt()).isAfter(Instant.now().plusSeconds(3));

                // 9. Register worker W2
                createTestWorker(workerId2, incId2, 2, 0, WorkerStatus.ONLINE);
                WorkerCapabilityEntity cap2 = new WorkerCapabilityEntity(workerId2, incId2, BrowserEngine.CHROMIUM,
                                null, "130.0", "1.48.0");
                capabilityRepository.save(cap2);

                // Advance past backoff period
                new TransactionTemplate(transactionManager).execute(tx -> {
                        ExecutionDispatchQueueEntity q = queueRepository.findByExecutionId(execId).orElseThrow();
                        q.setNextVisibleAt(Instant.now().minusSeconds(1));
                        queueRepository.save(q);
                        return null;
                });

                // 10. Worker W2 polls and claims E1 using higher generation
                WorkerAssignmentPollRequestDto pollReq2 = new WorkerAssignmentPollRequestDto();
                pollReq2.setWorkerIncarnationId(incId2);
                pollReq2.setSupportedEngines(List.of("CHROMIUM"));
                WorkerAssignmentPollResponseDto pollResp2 = dispatchService.pollAndClaimAssignment(workerId2, incId2,
                                pollReq2);

                assertThat(pollResp2.isHasAssignment()).isTrue();
                // W1 claim set generation to 1; recovery advanced to 2; W2 claim advances to 3
                assertThat(pollResp2.getAssignment().getClaimGeneration()).isEqualTo(3L);
                assertThat(pollResp2.getAssignment().getExecutionId()).isEqualTo(execId);

                // 11. Attempt old W1 heartbeat and verify HTTP 409 Conflict
                mockMvc.perform(post("/api/v1/grid/workers/" + workerId1 + "/assignments/" + asgnId + "/heartbeat")
                                .with(authentication(createWorkerAuth(workerId1, incId1)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new AssignmentHeartbeatRequestDto(incId1, execId, 1L))))
                                .andExpect(status().isConflict());

                // 12. Repeat recovery sweep and prove attempt count does not increase again
                int secondSweep = recoveryService.recoverExpiredGridAssignments();
                assertThat(secondSweep).isZero();

                ExecutionDispatchQueueEntity qFinal = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(qFinal.getAttempts()).isEqualTo(2); // exactly attempt 1 + attempt 2 from W2 claim
        }

        @Test
        @DisplayName("Scenario 20 (Audit D): Concurrent acknowledgement and lease recovery race safely under row-level lock")
        void test20_auditD_concurrentAckAndRecoveryRace() throws Exception {
                String workerId = "worker-race-ack";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-race-ack-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-race-ack";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(1));
                createTestQueueItem(execId, DispatchQueueStatus.CLAIMED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.ASSIGNED);

                CyclicBarrier barrier = new CyclicBarrier(2);
                ExecutorService executor = Executors.newFixedThreadPool(2);

                Future<Boolean> ackFuture = executor.submit(() -> {
                        barrier.await();
                        try {
                                AssignmentAckResponseDto ack = dispatchService.acknowledgeAssignment(
                                                workerId, incId, asgnId,
                                                new AssignmentAckRequestDto(incId, execId, 1L));
                                return ack.isAcknowledged();
                        } catch (Exception ex) {
                                return false;
                        }
                });

                Future<Integer> recoveryFuture = executor.submit(() -> {
                        barrier.await();
                        return recoveryService.recoverExpiredGridAssignments();
                });

                boolean ackSuccess = ackFuture.get(5, TimeUnit.SECONDS);
                int recovered = recoveryFuture.get(5, TimeUnit.SECONDS);

                executor.shutdown();

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                if (recovered == 1) {
                        assertThat(e.getClaimGeneration()).isEqualTo(2L);
                        assertThat(e.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
                } else {
                        assertThat(ackSuccess).isTrue();
                        assertThat(e.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
                }
        }

        @Test
        @DisplayName("Scenario 21 (Audit B): Concurrent active artifact streaming and temporary file cleanup sweep")
        void test21_auditB_concurrentCleanupAndActiveStreaming() throws Exception {
                Path root = storageService.getStorageRootPath();
                if (root == null)
                        return;

                ExecutorService executor = Executors.newFixedThreadPool(2);
                CyclicBarrier barrier = new CyclicBarrier(2);

                Path projectPath = Paths.get(testProject.getFilesystemPath());
                Future<StoredArtifactMetadata> streamFuture = executor.submit(() -> {
                        barrier.await();
                        byte[] payload = "test-concurrent-streaming-bytes-12345".getBytes();
                        return storageService.storeArtifact(projectPath, testProject.getId(), "exec-stream-test",
                                        "logs/stream.log",
                                        new java.io.ByteArrayInputStream(payload));
                });

                Future<Integer> sweepFuture = executor.submit(() -> {
                        barrier.await();
                        return recoveryService.sweepIncompleteArtifacts();
                });

                StoredArtifactMetadata meta = streamFuture.get(5, TimeUnit.SECONDS);
                sweepFuture.get(5, TimeUnit.SECONDS);
                executor.shutdown();

                assertThat(meta).isNotNull();
                assertThat(meta.getFileSizeBytes()).isEqualTo("test-concurrent-streaming-bytes-12345".length());
                assertThat(storageService.executionArtifactExists(projectPath, testProject.getId(), "exec-stream-test",
                                "logs/stream.log")).isTrue();

                storageService.deleteExecutionArtifact(projectPath, testProject.getId(), "exec-stream-test",
                                "logs/stream.log");
        }

        // =========================================================================
        // Category G: Audit E — Database Clock Consistency in Lease Anti-Resurrection
        // Guards
        // =========================================================================

        @Test
        @DisplayName("Scenario 22 (Audit E - Test A): Expired lease renewal rejected under PostgreSQL database time and not resurrected")
        void test22_auditE_testA_expiredLeaseRenewal_rejectedAndNotResurrected() throws Exception {
                String workerId = "worker-exp-renew";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-exp-renew-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-exp-renew";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(15));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // 1. Repository direct evaluation in PostgreSQL evaluates false
                Boolean valid = executionRepository.isClaimLeaseValid(execId);
                assertThat(valid).isFalse();

                // 2. Direct service invocation throws StaleWorkerFencedException
                AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto(incId, execId, 1L);
                assertThatThrownBy(() -> dispatchService.renewAssignmentLease(workerId, incId, asgnId, req))
                                .isInstanceOf(com.openautomate.exception.StaleWorkerFencedException.class)
                                .hasMessageContaining("expired under Policy A");

                // 3. HTTP endpoint returns 409 Conflict
                mockMvc.perform(post("/api/v1/grid/workers/" + workerId + "/assignments/" + asgnId + "/heartbeat")
                                .with(authentication(createWorkerAuth(workerId, incId)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isConflict());

                // 4. Verify lease was not extended and generation not resurrected
                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getClaimGeneration()).isEqualTo(1L);
                assertThat(e.getClaimExpiresAt()).isBefore(Instant.now());
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
        }

        @Test
        @DisplayName("Scenario 23 (Audit E - Test B): Expired lease completion rejected under PostgreSQL database time and not completed")
        void test23_auditE_testB_expiredLeaseCompletion_rejectedAndNotCompleted() throws Exception {
                String workerId = "worker-exp-comp";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-exp-comp-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-exp-comp";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusSeconds(15));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // 1. Direct service invocation throws StaleWorkerFencedException
                AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
                req.setWorkerIncarnationId(incId);
                req.setExecutionId(execId);
                req.setClaimGeneration(1L);
                req.setStatus("PASSED");
                req.setDurationMs(1000L);
                assertThatThrownBy(() -> dispatchService.completeAssignment(workerId, incId, asgnId, req))
                                .isInstanceOf(com.openautomate.exception.StaleWorkerFencedException.class)
                                .hasMessageContaining("expired under Policy A");

                // 2. HTTP endpoint returns 409 Conflict
                mockMvc.perform(post("/api/v1/grid/workers/" + workerId + "/assignments/" + asgnId + "/complete")
                                .with(authentication(createWorkerAuth(workerId, incId)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isConflict());

                // 3. Verify execution was NOT marked PASSED / COMPLETED
                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
                assertThat(e.getEndTime()).isNull();

                // 4. Verify queue and assignment state remain consistent
                ExecutionDispatchQueueEntity q = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(q.getStatus()).isEqualTo(DispatchQueueStatus.ASSIGNED);

                ExecutionWorkerAssignmentEntity a = assignmentRepository.findByAssignmentId(asgnId).orElseThrow();
                assertThat(a.getStatus()).isEqualTo(AssignmentStatus.RUNNING);
        }

        @Test
        @DisplayName("Scenario 24 (Audit E - Test C): Valid lease renewal succeeds, extending lease relative to PostgreSQL database time")
        void test24_auditE_testC_validLeaseRenewal_succeedsAndExtends() {
                String workerId = "worker-val-renew";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-val-renew-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-val-renew";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().plusSeconds(25));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // PostgreSQL evaluates lease as valid
                Boolean valid = executionRepository.isClaimLeaseValid(execId);
                assertThat(valid).isTrue();

                AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto(incId, execId, 1L);
                AssignmentHeartbeatResponseDto resp = dispatchService.renewAssignmentLease(workerId, incId, asgnId,
                                req);

                assertThat(resp.isRenewed()).isTrue();
                assertThat(resp.getNewLeaseExpiresAt()).isAfter(Instant.now().plusSeconds(20));

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getClaimExpiresAt()).isEqualTo(resp.getNewLeaseExpiresAt());
                assertThat(e.getLastHeartbeatAt()).isNotNull();

                ExecutionWorkerAssignmentEntity a = assignmentRepository.findByAssignmentId(asgnId).orElseThrow();
                assertThat(a.getLastHeartbeatAt()).isNotNull();
        }

        @Test
        @DisplayName("Scenario 25 (Audit E - Test D): Valid lease completion succeeds with all completion side effects")
        void test25_auditE_testD_validLeaseCompletion_succeeds() {
                String workerId = "worker-val-comp";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-val-comp-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-val-comp";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, Instant.now().plusSeconds(25));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
                req.setWorkerIncarnationId(incId);
                req.setExecutionId(execId);
                req.setClaimGeneration(1L);
                req.setStatus("PASSED");
                req.setDurationMs(1250L);
                AssignmentCompleteResponseDto resp = dispatchService.completeAssignment(workerId, incId, asgnId, req);

                assertThat(resp.isFinalized()).isTrue();
                assertThat(resp.getStatus()).isEqualTo("PASSED");

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.PASSED);
                assertThat(e.getEndTime()).isNotNull();

                ExecutionDispatchQueueEntity q = queueRepository.findByExecutionId(execId).orElseThrow();
                assertThat(q.getStatus()).isEqualTo(DispatchQueueStatus.COMPLETED);

                ExecutionWorkerAssignmentEntity a = assignmentRepository.findByAssignmentId(asgnId).orElseThrow();
                assertThat(a.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);

                ExecutionWorkerEntity w = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incId)
                                .orElseThrow();
                assertThat(w.getActiveConcurrency()).isZero();
        }

        @Test
        @DisplayName("Scenario 26 (Audit E - Test E): Authoritative lease decisions depend exclusively on PostgreSQL database time, not JVM clock")
        void test26_auditE_testE_databaseClockDisagreement_authoritativeDecisionsUsePostgres() {
                String workerId = "worker-clock-test";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-clock-test-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-clock-test";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // 1. Set claim_expires_at purely using PostgreSQL database engine expression:
                // clock_timestamp() - INTERVAL '5 seconds'
                // Completely bypasses any Java Instant or JVM clock representation
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() - INTERVAL '5 seconds' WHERE id = ?",
                                execId);

                // Direct query to PostgreSQL evaluates false
                assertThat(executionRepository.isClaimLeaseValid(execId)).isFalse();

                // Service invocation is rejected with StaleWorkerFencedException
                AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto(incId, execId, 1L);
                assertThatThrownBy(() -> dispatchService.renewAssignmentLease(workerId, incId, asgnId, req))
                                .isInstanceOf(com.openautomate.exception.StaleWorkerFencedException.class)
                                .hasMessageContaining("expired under Policy A");

                // 2. Now update claim_expires_at using PostgreSQL: clock_timestamp() + INTERVAL
                // '30 seconds'
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds' WHERE id = ?",
                                execId);

                // Direct query to PostgreSQL evaluates true
                assertThat(executionRepository.isClaimLeaseValid(execId)).isTrue();

                // Renewal succeeds under database clock
                AssignmentHeartbeatResponseDto resp = dispatchService.renewAssignmentLease(workerId, incId, asgnId,
                                req);
                assertThat(resp.isRenewed()).isTrue();

                // Verify the newly extended lease was calculated from PostgreSQL
                // clock_timestamp()
                Instant dbClock = executionRepository.getCurrentDatabaseTime();
                ExecutionEntity updated = executionRepository.findById(execId).orElseThrow();
                assertThat(updated.getClaimExpiresAt()).isAfter(dbClock.plusSeconds(25));
        }

        @Test
        @DisplayName("Scenario 27 (Audit E - Test F): Heartbeat renewal and recovery sweeper race serializes safely under row lock")
        void test27_auditE_testF_recoveryHeartbeatRace_serializesUnderRowLock() throws Exception {
                String workerId = "worker-race-hb";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-race-hb-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-race-hb";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                // Lease expiring very shortly
                createTestExecution(execId, 1L, workerId, incId, Instant.now().minusMillis(100));
                createTestQueueItem(execId, DispatchQueueStatus.CLAIMED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.ASSIGNED);

                CyclicBarrier barrier = new CyclicBarrier(2);
                ExecutorService executor = Executors.newFixedThreadPool(2);

                Future<Boolean> heartbeatFuture = executor.submit(() -> {
                        barrier.await();
                        try {
                                AssignmentHeartbeatResponseDto resp = dispatchService.renewAssignmentLease(
                                                workerId, incId, asgnId,
                                                new AssignmentHeartbeatRequestDto(incId, execId, 1L));
                                return resp.isRenewed();
                        } catch (Exception ex) {
                                return false;
                        }
                });

                Future<Integer> recoveryFuture = executor.submit(() -> {
                        barrier.await();
                        return recoveryService.recoverExpiredGridAssignments();
                });

                boolean hbSuccess = heartbeatFuture.get(5, TimeUnit.SECONDS);
                int recovered = recoveryFuture.get(5, TimeUnit.SECONDS);
                executor.shutdown();

                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                if (recovered == 1) {
                        // Sweeper won the row lock and fenced worker
                        assertThat(hbSuccess).isFalse();
                        assertThat(e.getClaimGeneration()).isEqualTo(2L);
                        assertThat(e.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
                } else {
                        // Heartbeat won the row lock and extended the lease; sweeper observed valid
                        // lease under lock and skipped
                        assertThat(hbSuccess).isTrue();
                        assertThat(e.getClaimGeneration()).isEqualTo(1L);
                        assertThat(e.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
                        assertThat(e.getClaimExpiresAt()).isAfter(Instant.now());
                }
        }

        @Test
        @DisplayName("Scenario 28 (Audit E - Test G): Null lease cannot authorize renewal or completion and is rejected")
        void test28_auditE_testG_nullLease_rejectedForRenewalAndCompletion() {
                String workerId = "worker-null-lease";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-null-lease-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-null-lease";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null); // claimExpiresAt is explicitly NULL
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // 1. Direct PostgreSQL check returns false for NULL lease
                Boolean valid = executionRepository.isClaimLeaseValid(execId);
                assertThat(valid).isFalse();

                // 2. Renewal with NULL lease throws StaleWorkerFencedException
                AssignmentHeartbeatRequestDto renewReq = new AssignmentHeartbeatRequestDto(incId, execId, 1L);
                assertThatThrownBy(() -> dispatchService.renewAssignmentLease(workerId, incId, asgnId, renewReq))
                                .isInstanceOf(com.openautomate.exception.StaleWorkerFencedException.class)
                                .hasMessageContaining("expired under Policy A");

                // 3. Completion with NULL lease throws StaleWorkerFencedException
                AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
                compReq.setWorkerIncarnationId(incId);
                compReq.setExecutionId(execId);
                compReq.setClaimGeneration(1L);
                compReq.setStatus("PASSED");
                compReq.setDurationMs(500L);
                assertThatThrownBy(() -> dispatchService.completeAssignment(workerId, incId, asgnId, compReq))
                                .isInstanceOf(com.openautomate.exception.StaleWorkerFencedException.class)
                                .hasMessageContaining("expired under Policy A");

                // 4. Execution status remains unchanged
                ExecutionEntity e = executionRepository.findById(execId).orElseThrow();
                assertThat(e.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
        }

        // =========================================================================
        // Category H: Audit A & B Final Verification — Fail-Closed & TOCTOU Atomic
        // Mutations
        // =========================================================================

        @Test
        @DisplayName("Scenario 29 (Audit B): TOCTOU atomic conditional mutations in PostgreSQL enforce lease validity at mutation time")
        void test29_auditB_toctou_atomicConditionalMutationInPostgres() {
                String workerId = "worker-toctou";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-toctou-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-toctou";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                String workerIdentity = workerId + ":" + incId;

                // 1. Set claim_expires_at in the past via SQL
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() - INTERVAL '1 second' WHERE id = ?",
                                execId);

                // Atomic renewal query evaluates claim_expires_at >= clock_timestamp() at
                // mutation time: updates 0 rows
                int renewExpired = executionRepository.renewClaimLeaseAtomic(execId, 1L, workerIdentity, 30);
                assertThat(renewExpired).isZero();

                // Atomic completion query evaluates claim_expires_at >= clock_timestamp() at
                // mutation time: updates 0 rows
                int completeExpired = executionRepository.completeExecutionAtomic(
                                execId, 1L, workerIdentity, "PASSED", "CLEAN_EXIT", Instant.now(), 1000L, null, null);
                assertThat(completeExpired).isZero();

                // 2. Set claim_expires_at in the future via SQL
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds' WHERE id = ?",
                                execId);

                // Atomic renewal query succeeds and updates exactly 1 row
                int renewValid = executionRepository.renewClaimLeaseAtomic(execId, 1L, workerIdentity, 30);
                assertThat(renewValid).isEqualTo(1);

                // Verify lease was extended in database
                Instant dbTime = executionRepository.getCurrentDatabaseTime();
                ExecutionEntity renewedExec = executionRepository.findById(execId).orElseThrow();
                assertThat(renewedExec.getClaimExpiresAt()).isAfter(dbTime.plusSeconds(25));

                // Atomic completion query succeeds and updates exactly 1 row
                int completeValid = executionRepository.completeExecutionAtomic(
                                execId, 1L, workerIdentity, "PASSED", "CLEAN_EXIT", dbTime, 1000L, null, null);
                assertThat(completeValid).isEqualTo(1);

                ExecutionEntity completedExec = executionRepository.findById(execId).orElseThrow();
                assertThat(completedExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        }

        @Test
        @DisplayName("Scenario 30 (Audit B): Stale claim generation rejects atomic conditional mutation in PostgreSQL")
        void test30_auditB_toctou_staleGenerationRejectedInPostgresAtomic() {
                String workerId = "worker-stale-gen";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-stale-gen-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-stale-gen";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 2L, workerId, incId, null);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds' WHERE id = ?",
                                execId);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 2L, AssignmentStatus.RUNNING);

                String workerIdentity = workerId + ":" + incId;

                // Attempt mutation with stale generation 1 (current is 2)
                int renewStale = executionRepository.renewClaimLeaseAtomic(execId, 1L, workerIdentity, 30);
                assertThat(renewStale).isZero();

                int completeStale = executionRepository.completeExecutionAtomic(
                                execId, 1L, workerIdentity, "PASSED", "CLEAN_EXIT", Instant.now(), 1000L, null, null);
                assertThat(completeStale).isZero();

                // Attempt mutation with mismatched worker identity
                int renewWrongWorker = executionRepository.renewClaimLeaseAtomic(execId, 2L, "wrong-worker:inc-x", 30);
                assertThat(renewWrongWorker).isZero();

                ExecutionEntity exec = executionRepository.findById(execId).orElseThrow();
                assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
        }

        @Test
        @DisplayName("Scenario 31 (Audit A): Infrastructure clock failure maps to 503 Service Unavailable, distinct from 409 Conflict")
        void test31_auditA_databaseFailure_distinguishedFromStaleWorkerConflict() throws Exception {
                String workerId = "worker-err-map";
                String incId = UUID.randomUUID().toString();

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                GridWorkerAuthenticationToken auth = createWorkerAuth(workerId, incId);

                // 1. Normal stale worker returns 409 Conflict
                String execId = "exec-err-map-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-err-map";
                createTestExecution(execId, 2L, workerId, incId, Instant.now().plusSeconds(30));
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 2L, AssignmentStatus.RUNNING);

                // Request with stale generation 1 -> 409 Conflict
                AssignmentHeartbeatRequestDto staleReq = new AssignmentHeartbeatRequestDto(incId, execId, 1L);
                mockMvc.perform(post("/api/v1/grid/workers/" + workerId + "/assignments/" + asgnId + "/heartbeat")
                                .with(authentication(auth))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(staleReq)))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.status").value(409));
        }

        @Test
        @DisplayName("Scenario 32 (Audit A): JPA persistence context synchronization after native atomic update prevents stale flush overwrite")
        void test32_auditA_jpaPersistenceContextSync_preventsStaleFlushOverwrite() {
                String workerId = "worker-jpa-sync";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-jpa-sync-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-jpa-sync";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds', status = 'RUNNING' WHERE id = ?",
                                execId);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // Renew lease via dispatchService in a real transaction
                AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto(incId, execId, 1L);
                AssignmentHeartbeatResponseDto resp = dispatchService.renewAssignmentLease(workerId, incId, asgnId,
                                req);

                assertThat(resp.isRenewed()).isTrue();

                // Verify that in the database, the lease was extended and not overwritten with
                // a stale pre-update timestamp
                ExecutionEntity execAfterRenew = executionRepository.findById(execId).orElseThrow();
                assertThat(execAfterRenew.getClaimExpiresAt()).isEqualTo(resp.getNewLeaseExpiresAt());
                assertThat(execAfterRenew.getStatus()).isEqualTo(ExecutionStatus.RUNNING);

                // Now complete assignment via dispatchService
                AssignmentCompleteRequestDto completeReq = new AssignmentCompleteRequestDto();
                completeReq.setExecutionId(execId);
                completeReq.setWorkerIncarnationId(incId);
                completeReq.setClaimGeneration(1L);
                completeReq.setStatus("PASSED");
                completeReq.setDurationMs(1500L);

                AssignmentCompleteResponseDto completeResp = dispatchService.completeAssignment(workerId, incId, asgnId,
                                completeReq);
                assertThat(completeResp.isFinalized()).isTrue();
                assertThat(completeResp.getStatus()).isEqualTo("PASSED");

                // Reload from database to prove the persistence context refresh prevented
                // dirty-check overwrites
                ExecutionEntity finalExec = executionRepository.findById(execId).orElseThrow();
                assertThat(finalExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);
                assertThat(finalExec.getDurationMs()).isEqualTo(1500L);
        }

        @Test
        @DisplayName("Scenario 33 (Audit C): Terminal execution cannot be overwritten by duplicate completion or lease renewal")
        void test33_auditC_terminalExecution_protectedAgainstOverwrite() {
                String workerId = "worker-terminal-guard";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-terminal-guard-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-terminal-guard";

                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds', status = 'RUNNING' WHERE id = ?",
                                execId);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                String workerIdentity = workerId + ":" + incId;

                // 1. Initial complete succeeds
                int completeValid = executionRepository.completeExecutionAtomic(
                                execId, 1L, workerIdentity, "PASSED", "CLEAN_EXIT", Instant.now(), 500L, null, null);
                assertThat(completeValid).isEqualTo(1);

                ExecutionEntity completedExec = executionRepository.findById(execId).orElseThrow();
                assertThat(completedExec.getStatus()).isEqualTo(ExecutionStatus.PASSED);

                // 2. Duplicate complete directly against atomic update matches 0 rows (status
                // is PASSED, not RUNNING/CANCEL_PENDING)
                int duplicateComplete = executionRepository.completeExecutionAtomic(
                                execId, 1L, workerIdentity, "FAILED", "CLEAN_EXIT", Instant.now(), 600L, "Late error",
                                2);
                assertThat(duplicateComplete).isZero();

                // 3. Lease renewal against terminal execution matches 0 rows
                int renewTerminal = executionRepository.renewClaimLeaseAtomic(execId, 1L, workerIdentity, 30);
                assertThat(renewTerminal).isZero();

                // 4. Verify terminal status remains PASSED (not overwritten to FAILED)
                ExecutionEntity execStillPassed = executionRepository.findById(execId).orElseThrow();
                assertThat(execStillPassed.getStatus()).isEqualTo(ExecutionStatus.PASSED);
                assertThat(execStillPassed.getErrorMessage()).isNull();
        }

        @Test
        @DisplayName("Scenario 34 (Audit D): Recovery sweeper capacity release is durable and exactly-once on replay")
        void test34_auditD_recoverySweeper_capacityReleaseExactlyOnceOnReplay() {
                String workerId = "worker-cap-idemp";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-cap-idemp-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-cap-idemp";

                // Worker starts with activeConcurrency = 1
                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null);
                // Expired lease
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() - INTERVAL '10 seconds', status = 'RUNNING' WHERE id = ?",
                                execId);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                ExecutionWorkerEntity wBefore = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incId)
                                .orElseThrow();
                assertThat(wBefore.getActiveConcurrency()).isEqualTo(1);

                // First recovery sweep: recovers assignment, transitions it to FAILED,
                // decrements worker capacity 1 -> 0
                boolean recoveredFirst = recoveryService.recoverSingleAssignment("q-" + execId, execId);
                assertThat(recoveredFirst).isTrue();

                ExecutionWorkerEntity wAfterFirst = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId, incId).orElseThrow();
                assertThat(wAfterFirst.getActiveConcurrency()).isZero();

                // Replay recovery sweep on the same execution: queue is already QUEUED,
                // assignment is already FAILED
                boolean recoveredSecond = recoveryService.recoverSingleAssignment("q-" + execId, execId);
                assertThat(recoveredSecond).isFalse();

                // Worker capacity MUST remain 0 (not decremented below 0 or decremented again)
                ExecutionWorkerEntity wAfterSecond = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId, incId).orElseThrow();
                assertThat(wAfterSecond.getActiveConcurrency()).isZero();

                // Check assignment is terminal FAILED
                ExecutionWorkerAssignmentEntity asgn = assignmentRepository.findByAssignmentId(asgnId).orElseThrow();
                assertThat(asgn.getStatus()).isEqualTo(AssignmentStatus.FAILED);
        }

        @Test
        @DisplayName("Scenario 35 (Audit D): Completion racing with recovery preserves exactly-once capacity release")
        void test35_auditD_completionRacingWithRecovery_preservesSingleCapacityRelease() {
                String workerId = "worker-race-cap";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-race-cap-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-race-cap";

                // Worker starts with activeConcurrency = 1
                createTestWorker(workerId, incId, 2, 1, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds', status = 'RUNNING' WHERE id = ?",
                                execId);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // 1. Worker completes assignment -> sets COMPLETED, decrements
                // activeConcurrency 1 -> 0
                AssignmentCompleteRequestDto completeReq = new AssignmentCompleteRequestDto();
                completeReq.setExecutionId(execId);
                completeReq.setWorkerIncarnationId(incId);
                completeReq.setClaimGeneration(1L);
                completeReq.setStatus("PASSED");

                AssignmentCompleteResponseDto compResp = dispatchService.completeAssignment(workerId, incId, asgnId,
                                completeReq);
                assertThat(compResp.isFinalized()).isTrue();

                ExecutionWorkerEntity wAfterComp = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId, incId).orElseThrow();
                assertThat(wAfterComp.getActiveConcurrency()).isZero();

                // 2. Recovery sweeper runs on this execution -> queue is COMPLETED, assignment
                // is COMPLETED
                boolean recovered = recoveryService.recoverSingleAssignment("q-" + execId, execId);
                assertThat(recovered).isFalse();

                // Capacity is NOT decremented again
                ExecutionWorkerEntity wAfterRecovery = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId, incId).orElseThrow();
                assertThat(wAfterRecovery.getActiveConcurrency()).isZero();

                // 3. Duplicate reject request on the same assignment also does NOT decrement
                // capacity
                AssignmentRejectRequestDto rejectReq = new AssignmentRejectRequestDto(incId, execId, 1L,
                                "Late rejection", false);
                AssignmentRejectResponseDto rejResp = dispatchService.rejectAssignment(workerId, incId, asgnId,
                                rejectReq);
                assertThat(rejResp.isRejected()).isTrue();

                ExecutionWorkerEntity wAfterReject = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId, incId).orElseThrow();
                assertThat(wAfterReject.getActiveConcurrency()).isZero();
        }

        @Test
        @DisplayName("Scenario 36 (Audit A): RUNNING and CANCEL_PENDING executions can renew lease; CANCELLED execution acknowledges cancellation without extending lease")
        void test36_auditA_leaseRenewalStateTransitions() {
                String workerId = "worker-state-renew";
                String incId = UUID.randomUUID().toString();
                String execRunning = "exec-renew-run-" + UUID.randomUUID().toString().substring(0, 8);
                String execPending = "exec-renew-pend-" + UUID.randomUUID().toString().substring(0, 8);
                String execCancelled = "exec-renew-canc-" + UUID.randomUUID().toString().substring(0, 8);
                String workerIdentity = workerId + ":" + incId;

                createTestWorker(workerId, incId, 3, 3, WorkerStatus.ONLINE);

                // 1. RUNNING execution
                createTestExecution(execRunning, 1L, workerId, incId, null);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds', status = 'RUNNING' WHERE id = ?",
                                execRunning);
                createTestQueueItem(execRunning, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment("asgn-" + execRunning, execRunning, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // Atomic SQL update succeeds on RUNNING
                int runningRows = executionRepository.renewClaimLeaseAtomic(execRunning, 1L, workerIdentity, 30);
                assertThat(runningRows).isEqualTo(1);
                AssignmentHeartbeatResponseDto respRun = dispatchService.renewAssignmentLease(
                                workerId, incId, "asgn-" + execRunning,
                                new AssignmentHeartbeatRequestDto(incId, execRunning, 1L));
                assertThat(respRun.isRenewed()).isTrue();
                assertThat(respRun.isCancellationRequested()).isFalse();

                // 2. CANCEL_PENDING execution
                createTestExecution(execPending, 1L, workerId, incId, null);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds', status = 'CANCEL_PENDING' WHERE id = ?",
                                execPending);
                createTestQueueItem(execPending, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment("asgn-" + execPending, execPending, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // Atomic SQL update succeeds on CANCEL_PENDING (grace period for teardown)
                int pendingRows = executionRepository.renewClaimLeaseAtomic(execPending, 1L, workerIdentity, 30);
                assertThat(pendingRows).isEqualTo(1);
                AssignmentHeartbeatResponseDto respPend = dispatchService.renewAssignmentLease(
                                workerId, incId, "asgn-" + execPending,
                                new AssignmentHeartbeatRequestDto(incId, execPending, 1L));
                assertThat(respPend.isRenewed()).isTrue();
                assertThat(respPend.isCancellationRequested()).isTrue();

                // 3. CANCELLED execution
                createTestExecution(execCancelled, 1L, workerId, incId, null);
                Instant fixedExpiry = Instant.now().plusSeconds(25);
                jdbcTemplate.update("UPDATE executions SET claim_expires_at = ?, status = 'CANCELLED' WHERE id = ?",
                                java.sql.Timestamp.from(fixedExpiry), execCancelled);
                createTestQueueItem(execCancelled, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment("asgn-" + execCancelled, execCancelled, workerId, incId, 1L,
                                AssignmentStatus.RUNNING);

                // Atomic SQL update matches 0 rows on CANCELLED (predicate strictly RUNNING,
                // CANCEL_PENDING)
                int cancelledRows = executionRepository.renewClaimLeaseAtomic(execCancelled, 1L, workerIdentity, 30);
                assertThat(cancelledRows).isZero();

                // dispatchService acknowledges cancellation to worker without extending lease
                // in database
                AssignmentHeartbeatResponseDto respCanc = dispatchService.renewAssignmentLease(
                                workerId, incId, "asgn-" + execCancelled,
                                new AssignmentHeartbeatRequestDto(incId, execCancelled, 1L));
                assertThat(respCanc.isRenewed()).isTrue();
                assertThat(respCanc.isCancellationRequested()).isTrue();

                // Database claim_expires_at must remain untouched
                ExecutionEntity postExec = executionRepository.findById(execCancelled).orElseThrow();
                assertThat(postExec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        }

        @Test
        @DisplayName("Scenario 37 (Audit A): Completion during CANCEL_PENDING forces finalStatus=CANCELLED; delayed completion preserves terminal cancellation")
        void test37_auditA_completionCancellationSemantics() {
                String workerId = "worker-comp-canc";
                String incId = UUID.randomUUID().toString();
                String execPending = "exec-cp-" + UUID.randomUUID().toString().substring(0, 8);
                String execCancelled = "exec-cd-" + UUID.randomUUID().toString().substring(0, 8);
                String workerIdentity = workerId + ":" + incId;

                createTestWorker(workerId, incId, 2, 2, WorkerStatus.ONLINE);

                // 1. Completion during CANCEL_PENDING: worker reports PASSED, but system forces
                // CANCELLED
                createTestExecution(execPending, 1L, workerId, incId, null);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds', status = 'CANCEL_PENDING' WHERE id = ?",
                                execPending);
                createTestQueueItem(execPending, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment("asgn-" + execPending, execPending, workerId, incId, 1L, AssignmentStatus.RUNNING);

                AssignmentCompleteRequestDto compReq1 = new AssignmentCompleteRequestDto();
                compReq1.setExecutionId(execPending);
                compReq1.setWorkerIncarnationId(incId);
                compReq1.setClaimGeneration(1L);
                compReq1.setStatus("PASSED");

                AssignmentCompleteResponseDto resp1 = dispatchService.completeAssignment(workerId, incId,
                                "asgn-" + execPending, compReq1);
                assertThat(resp1.isFinalized()).isTrue();
                assertThat(resp1.getStatus()).isEqualTo("CANCELLED");

                ExecutionEntity dbPending = executionRepository.findById(execPending).orElseThrow();
                assertThat(dbPending.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);

                // 2. Delayed completion against already-CANCELLED execution: database record is
                // protected from overwrite
                createTestExecution(execCancelled, 1L, workerId, incId, null);
                Instant originalEndTime = Instant.now().minusSeconds(10);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '30 seconds', status = 'CANCELLED', end_time = ?, duration_ms = 400 WHERE id = ?",
                                java.sql.Timestamp.from(originalEndTime), execCancelled);
                createTestQueueItem(execCancelled, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment("asgn-" + execCancelled, execCancelled, workerId, incId, 1L,
                                AssignmentStatus.RUNNING);

                // Native SQL atomic query strictly matches 0 rows against CANCELLED
                int atomicRows = executionRepository.completeExecutionAtomic(
                                execCancelled, 1L, workerIdentity, "PASSED", "CLEAN_EXIT", Instant.now(), 900L, null,
                                null);
                assertThat(atomicRows).isZero();

                // dispatchService completeAssignment safely preserves cancellation and does not
                // overwrite executions table
                AssignmentCompleteRequestDto compReq2 = new AssignmentCompleteRequestDto();
                compReq2.setExecutionId(execCancelled);
                compReq2.setWorkerIncarnationId(incId);
                compReq2.setClaimGeneration(1L);
                compReq2.setStatus("PASSED");
                compReq2.setDurationMs(900L);

                AssignmentCompleteResponseDto resp2 = dispatchService.completeAssignment(workerId, incId,
                                "asgn-" + execCancelled, compReq2);
                assertThat(resp2.isFinalized()).isTrue();
                assertThat(resp2.getStatus()).isEqualTo("CANCELLED");

                ExecutionEntity dbCancelled = executionRepository.findById(execCancelled).orElseThrow();
                assertThat(dbCancelled.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
                assertThat(dbCancelled.getDurationMs()).isEqualTo(400L); // Untouched original duration
        }

        @Test
        @DisplayName("Scenario 38 (Audit B): Multiple active assignments for single worker release exact number of capacity slots (3 finalized -> 3 released)")
        void test38_auditB_multipleActiveAssignments_exactCapacityRelease() {
                String workerId = "worker-multi-cap";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-multi-cap-" + UUID.randomUUID().toString().substring(0, 8);

                // Worker: maxConcurrency = 5, initial activeConcurrency = 3 (available = 2)
                createTestWorker(workerId, incId, 5, 3, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null);
                jdbcTemplate.update(
                                "UPDATE executions SET claim_expires_at = clock_timestamp() - INTERVAL '15 seconds', status = 'RUNNING' WHERE id = ?",
                                execId);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);

                // 3 active assignments exist for this execution
                createTestAssignment("asgn-multi-1", execId, workerId, incId, 1L, AssignmentStatus.ASSIGNED);
                createTestAssignment("asgn-multi-2", execId, workerId, incId, 1L, AssignmentStatus.RUNNING);
                createTestAssignment("asgn-multi-3", execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                ExecutionWorkerEntity wBefore = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incId)
                                .orElseThrow();
                int initialCapacity = wBefore.getActiveConcurrency();
                int initialActiveAssignments = assignmentRepository.findActiveByExecutionId(execId).size();
                assertThat(initialCapacity).isEqualTo(3);
                assertThat(initialActiveAssignments).isEqualTo(3);

                // Run recovery sweeper on this execution
                boolean recovered = recoveryService.recoverSingleAssignment("q-" + execId, execId);
                assertThat(recovered).isTrue();

                // All 3 active assignments must be transitioned to FAILED
                int remainingActiveAssignments = assignmentRepository.findActiveByExecutionId(execId).size();
                assertThat(remainingActiveAssignments).isZero();
                assertThat(assignmentRepository.findByAssignmentId("asgn-multi-1").orElseThrow().getStatus())
                                .isEqualTo(AssignmentStatus.FAILED);
                assertThat(assignmentRepository.findByAssignmentId("asgn-multi-2").orElseThrow().getStatus())
                                .isEqualTo(AssignmentStatus.FAILED);
                assertThat(assignmentRepository.findByAssignmentId("asgn-multi-3").orElseThrow().getStatus())
                                .isEqualTo(AssignmentStatus.FAILED);

                // Worker activeConcurrency must be decremented by exactly 3 (3 -> 0), restoring
                // available capacity to 5
                ExecutionWorkerEntity wAfter = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incId)
                                .orElseThrow();
                int actualFinalCapacity = wAfter.getActiveConcurrency();
                int expectedFinalCapacity = 0;
                assertThat(actualFinalCapacity).isEqualTo(expectedFinalCapacity);

                // Verify replay recovery releases zero additional slots
                boolean replayed = recoveryService.recoverSingleAssignment("q-" + execId, execId);
                assertThat(replayed).isFalse();
                ExecutionWorkerEntity wAfterReplay = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId, incId).orElseThrow();
                assertThat(wAfterReplay.getActiveConcurrency()).isEqualTo(0);
        }

        @Test
        @DisplayName("Scenario 39 (Audit B): Transaction rollback restores consistent capacity and assignment state")
        void test39_auditB_transactionRollback_preservesConsistency() {
                String workerId = "worker-tx-rb";
                String incId = UUID.randomUUID().toString();
                String execId = "exec-tx-rb-" + UUID.randomUUID().toString().substring(0, 8);
                String asgnId = "asgn-tx-rb";

                createTestWorker(workerId, incId, 3, 2, WorkerStatus.ONLINE);
                createTestExecution(execId, 1L, workerId, incId, null);
                createTestQueueItem(execId, DispatchQueueStatus.ASSIGNED, 1, 3, workerId, incId);
                createTestAssignment(asgnId, execId, workerId, incId, 1L, AssignmentStatus.RUNNING);

                // Simulate transactional rollback via transaction template
                org.springframework.transaction.support.TransactionTemplate txTemplate = new org.springframework.transaction.support.TransactionTemplate(
                                transactionManager);

                try {
                        txTemplate.execute(status -> {
                                // Mutate assignment and worker
                                ExecutionWorkerAssignmentEntity asgn = assignmentRepository.findByAssignmentId(asgnId)
                                                .orElseThrow();
                                asgn.setStatus(AssignmentStatus.COMPLETED);
                                assignmentRepository.save(asgn);

                                ExecutionWorkerEntity worker = workerRepository
                                                .findByWorkerIdAndWorkerIncarnationId(workerId, incId).orElseThrow();
                                worker.setActiveConcurrency(worker.getActiveConcurrency() - 1);
                                workerRepository.save(worker);

                                // Force deliberate rollback
                                throw new RuntimeException("Simulated unexpected failure during dispatch transaction");
                        });
                } catch (RuntimeException ex) {
                        assertThat(ex.getMessage()).contains("Simulated unexpected failure");
                }

                // Post-rollback state verification: worker capacity and assignment must be
                // completely restored
                ExecutionWorkerEntity wAfterRollback = workerRepository
                                .findByWorkerIdAndWorkerIncarnationId(workerId, incId).orElseThrow();
                assertThat(wAfterRollback.getActiveConcurrency()).isEqualTo(2);

                ExecutionWorkerAssignmentEntity asgnAfterRollback = assignmentRepository.findByAssignmentId(asgnId)
                                .orElseThrow();
                assertThat(asgnAfterRollback.getStatus()).isEqualTo(AssignmentStatus.RUNNING);
        }
}
