package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.grid.*;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.security.GridWorkerAuthenticationToken;
import com.openautomate.security.GridWorkerPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GridAtomicFencingAndIdempotencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private ExecutionDispatchQueueJpaRepository queueRepository;

    @Autowired
    private StepExecutionResultJpaRepository stepResultRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private String testExecutionId;
    private String testAssignmentId;
    private String testWorkerId;
    private String testIncarnationId;

    private GridWorkerAuthenticationToken createWorkerAuth(String workerId, String incarnationId) {
        GridWorkerPrincipal principal = new GridWorkerPrincipal(workerId, incarnationId, "SESSION");
        return new GridWorkerAuthenticationToken(principal);
    }

    @BeforeEach
    void setUp() {
        testExecutionId = "exec-" + UUID.randomUUID().toString().substring(0, 8);
        testAssignmentId = "assign-" + UUID.randomUUID().toString().substring(0, 8);
        testWorkerId = "worker-fenced-test";
        testIncarnationId = UUID.randomUUID().toString();

        ProjectEntity project = projectRepository.findById("proj-grid-test").orElseGet(() -> {
            org.springframework.transaction.support.TransactionTemplate tx =
                    new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            return tx.execute(status -> {
                UUID ownerId = jdbcTemplate.query(
                        "SELECT id FROM users ORDER BY created_at ASC LIMIT 1",
                        (rs, rn) -> UUID.fromString(rs.getString("id"))
                ).stream().findFirst().orElseGet(() -> {
                    UUID id = UUID.randomUUID();
                    jdbcTemplate.update(
                            "INSERT INTO users (id, email, full_name, password_hash, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                            id, "grid-fencing-" + id.toString().substring(0, 8) + "@openautomate.test", "Grid Fencing Owner", "hash"
                    );
                    return id;
                });
                jdbcTemplate.update(
                        "INSERT INTO projects (id, name, description, project_type, filesystem_path, owner_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                        "proj-grid-test", "Grid Test Project " + UUID.randomUUID().toString().substring(0, 8), "desc", "WEB", "/tmp/proj-grid-test", ownerId
                );
                jdbcTemplate.update(
                        "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, 'OWNER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                        UUID.randomUUID(), "proj-grid-test", ownerId
                );
                return projectRepository.findById("proj-grid-test").orElseThrow();
            });
        });

        // Setup worker with active concurrency 1
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(testWorkerId);
        worker.setWorkerIncarnationId(testIncarnationId);
        worker.setHostname("worker.local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("DARWIN");
        worker.setArchitecture("x86_64");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("dummy_hash");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.save(worker);

        // Setup Execution owned by worker at claim generation 2
        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(testExecutionId);
        execution.setProject(project);
        execution.setTestCaseId("tc-1");
        execution.setTestCaseName("Sample Test Case");
        execution.setStatus(ExecutionStatus.RUNNING);
        execution.setStartTime(Instant.now());
        execution.setClaimedByWorker(testWorkerId + ":" + testIncarnationId);
        execution.setClaimGeneration(2L);
        execution.setClaimExpiresAt(Instant.now().plusSeconds(60));
        execution.setDataIterationIndex(1);
        executionRepository.save(execution);

        // Setup Assignment
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(testAssignmentId);
        assignment.setExecutionId(testExecutionId);
        assignment.setWorkerId(testWorkerId);
        assignment.setWorkerIncarnationId(testIncarnationId);
        assignment.setClaimGeneration(2L);
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        assignment.setAssignedAt(Instant.now());
        assignment.setLastHeartbeatAt(Instant.now());
        assignmentRepository.save(assignment);

        // Setup Queue Entity
        ExecutionDispatchQueueEntity queue = new ExecutionDispatchQueueEntity();
        queue.setExecutionId(testExecutionId);
        queue.setProjectId(project.getId());
        queue.setRequiredBrowserEngine(BrowserEngine.CHROMIUM);
        queue.setRequiredBrowserChannel("chromium");
        queue.setStatus(DispatchQueueStatus.ASSIGNED);
        queue.setAssignedWorkerId(testWorkerId);
        queue.setAssignedWorkerIncarnationId(testIncarnationId);
        queue.setAttempts(1);
        queue.setPayload("{}");
        queueRepository.save(queue);
    }

    @Test
    @DisplayName("P0: Stale generation progress is rejected with 409 Conflict")
    void testProgress_StaleGenerationRejected() throws Exception {
        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId(testExecutionId);
        req.setWorkerIncarnationId(testIncarnationId);
        req.setClaimGeneration(1L); // Stale (current is 2)
        req.setStepIndex(1);
        req.setStepName("Open URL");
        req.setAction("OPEN_URL");
        req.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Worker Fenced"));
    }

    @Test
    @DisplayName("P0: Stale telemetry cannot persist after concurrent generation increment")
    void testProgress_CannotPersistAfterReassignment() throws Exception {
        // Simulate reassignment: another worker claims execution at generation 3
        ExecutionEntity exec = executionRepository.findById(testExecutionId).orElseThrow();
        exec.setClaimGeneration(3L);
        exec.setClaimedByWorker("new-worker:new-inc");
        executionRepository.save(exec);

        // Worker at generation 2 attempts to send progress
        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId(testExecutionId);
        req.setWorkerIncarnationId(testIncarnationId);
        req.setClaimGeneration(2L); // Stale generation
        req.setStepIndex(1);
        req.setStepName("Click Button");
        req.setAction("CLICK");
        req.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict());

        // Verify that NO step results were inserted for generation 2
        List<StepExecutionResultEntity> results = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(testExecutionId);
        assertThat(results).isEmpty();
    }

    @Test
    @DisplayName("P0: Telemetry retry is idempotent and does not create duplicate step rows")
    void testProgress_IdempotentRetryDoesNotDuplicate() throws Exception {
        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId(testExecutionId);
        req.setWorkerIncarnationId(testIncarnationId);
        req.setClaimGeneration(2L);
        req.setStepIndex(1);
        req.setStepName("Open URL");
        req.setAction("OPEN_URL");
        req.setStatus("PASSED");
        req.setDurationMs(250);

        // First attempt
        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true));

        // Simulate network retry of identical payload
        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true));

        // Verify exactly 1 row exists
        List<StepExecutionResultEntity> results = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(testExecutionId);
        assertThat(results).hasSize(1);
        assertThat(results.get(0).getStepIndex()).isEqualTo(1);
        assertThat(results.get(0).getStatus().name()).isEqualTo("PASSED");
    }

    @Test
    @DisplayName("P0: Duplicate telemetry with conflicting content is rejected with 409 Conflict")
    void testProgress_ConflictingDuplicateRejected() throws Exception {
        AssignmentProgressRequestDto req1 = new AssignmentProgressRequestDto();
        req1.setExecutionId(testExecutionId);
        req1.setWorkerIncarnationId(testIncarnationId);
        req1.setClaimGeneration(2L);
        req1.setStepIndex(1);
        req1.setAction("CLICK");
        req1.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req1)))
                .andExpect(status().isOk());

        // Conflicting status for same step
        AssignmentProgressRequestDto req2 = new AssignmentProgressRequestDto();
        req2.setExecutionId(testExecutionId);
        req2.setWorkerIncarnationId(testIncarnationId);
        req2.setClaimGeneration(2L);
        req2.setStepIndex(1);
        req2.setAction("CLICK");
        req2.setStatus("FAILED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("P0: Duplicate completion is idempotent and decrements worker capacity exactly once")
    void testComplete_IdempotentCompletionDoesNotDoubleDecrementCapacity() throws Exception {
        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setExecutionId(testExecutionId);
        compReq.setWorkerIncarnationId(testIncarnationId);
        compReq.setClaimGeneration(2L);
        compReq.setStatus("PASSED");
        compReq.setDurationMs(1200);

        // First completion
        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/complete")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(compReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finalized").value(true))
                .andExpect(jsonPath("$.status").value("PASSED"));

        // Capacity should have decremented from 1 to 0
        ExecutionWorkerEntity w1 = workerRepository.findByWorkerIdAndWorkerIncarnationId(testWorkerId, testIncarnationId).orElseThrow();
        assertThat(w1.getActiveConcurrency()).isEqualTo(0);

        // Duplicate completion retry
        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/complete")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(compReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finalized").value(true));

        // Capacity MUST remain 0, NOT decremented again!
        ExecutionWorkerEntity w2 = workerRepository.findByWorkerIdAndWorkerIncarnationId(testWorkerId, testIncarnationId).orElseThrow();
        assertThat(w2.getActiveConcurrency()).isEqualTo(0);
    }

    @Test
    @DisplayName("P0: Progress after lease expiration is rejected under Policy A fencing")
    void testProgress_LeaseExpiredFenced() throws Exception {
        // Expire lease
        ExecutionEntity exec = executionRepository.findById(testExecutionId).orElseThrow();
        exec.setClaimExpiresAt(Instant.now().minusSeconds(10));
        executionRepository.save(exec);

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId(testExecutionId);
        req.setWorkerIncarnationId(testIncarnationId);
        req.setClaimGeneration(2L);
        req.setStepIndex(1);
        req.setStepName("Step 1");
        req.setAction("CLICK");
        req.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Worker Fenced"));

        // Verify zero step results persisted
        List<StepExecutionResultEntity> results = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(testExecutionId);
        assertThat(results).isEmpty();
    }

    @Test
    @DisplayName("P0: Same step index across different data iterations persists with iteration index")
    void testProgress_DifferentDataIterationsSameStep() throws Exception {
        // Iteration 1, Step 1
        AssignmentProgressRequestDto req1 = new AssignmentProgressRequestDto();
        req1.setExecutionId(testExecutionId);
        req1.setWorkerIncarnationId(testIncarnationId);
        req1.setClaimGeneration(2L);
        req1.setDataIterationIndex(1);
        req1.setStepIndex(1);
        req1.setStepName("Step 1");
        req1.setAction("SET_TEXT");
        req1.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req1)))
                .andExpect(status().isOk());

        // Iteration 2, Step 1
        AssignmentProgressRequestDto req2 = new AssignmentProgressRequestDto();
        req2.setExecutionId(testExecutionId);
        req2.setWorkerIncarnationId(testIncarnationId);
        req2.setClaimGeneration(2L);
        req2.setDataIterationIndex(2);
        req2.setStepIndex(1);
        req2.setStepName("Step 1");
        req2.setAction("SET_TEXT");
        req2.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isOk());

        // Verify both are persisted
        List<StepExecutionResultEntity> results = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(testExecutionId);
        assertThat(results).hasSize(2);
        assertThat(results).extracting(StepExecutionResultEntity::getDataIterationIndex).containsExactlyInAnyOrder(1, 2);
    }

    @Test
    @DisplayName("P0: Out-of-order progress delivery is accepted and indexed correctly")
    void testProgress_OutOfOrderDelivery() throws Exception {
        // Step 2 arrives before Step 1
        AssignmentProgressRequestDto req2 = new AssignmentProgressRequestDto();
        req2.setExecutionId(testExecutionId);
        req2.setWorkerIncarnationId(testIncarnationId);
        req2.setClaimGeneration(2L);
        req2.setStepIndex(2);
        req2.setStepName("Step 2");
        req2.setAction("CLICK");
        req2.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isOk());

        // Step 1 arrives second
        AssignmentProgressRequestDto req1 = new AssignmentProgressRequestDto();
        req1.setExecutionId(testExecutionId);
        req1.setWorkerIncarnationId(testIncarnationId);
        req1.setClaimGeneration(2L);
        req1.setStepIndex(1);
        req1.setStepName("Step 1");
        req1.setAction("OPEN_URL");
        req1.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req1)))
                .andExpect(status().isOk());

        List<StepExecutionResultEntity> results = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(testExecutionId);
        assertThat(results).hasSize(2);
        assertThat(results.get(0).getStepIndex()).isEqualTo(1);
        assertThat(results.get(1).getStepIndex()).isEqualTo(2);
    }

    @Test
    @DisplayName("P0: Completion after cancellation does not overwrite CANCELLED status")
    void testComplete_AfterCancellationDoesNotOverwriteCancelledStatus() throws Exception {
        // Mark execution CANCELLED
        ExecutionEntity exec = executionRepository.findById(testExecutionId).orElseThrow();
        exec.setStatus(ExecutionStatus.CANCELLED);
        executionRepository.save(exec);

        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setExecutionId(testExecutionId);
        compReq.setWorkerIncarnationId(testIncarnationId);
        compReq.setClaimGeneration(2L);
        compReq.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/complete")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(compReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        ExecutionEntity updatedExec = executionRepository.findById(testExecutionId).orElseThrow();
        assertThat(updatedExec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
    }

    @Test
    @DisplayName("P0: Stale generation completion is rejected with 409 Conflict")
    void testComplete_StaleGenerationRejected() throws Exception {
        ExecutionEntity exec = executionRepository.findById(testExecutionId).orElseThrow();
        exec.setClaimGeneration(3L);
        executionRepository.save(exec);

        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setExecutionId(testExecutionId);
        compReq.setWorkerIncarnationId(testIncarnationId);
        compReq.setClaimGeneration(2L); // Stale
        compReq.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/complete")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(compReq)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Worker Fenced"));
    }

    @Test
    @DisplayName("Test A: First insertion of step telemetry succeeds and persists single row")
    void testProgress_FirstInsertion_SucceedsAndPersistsSingleRow() throws Exception {
        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId(testExecutionId);
        req.setWorkerIncarnationId(testIncarnationId);
        req.setClaimGeneration(2L);
        req.setStepIndex(5);
        req.setStepName("Verify Header");
        req.setAction("VERIFY_TEXT");
        req.setStatus("PASSED");
        req.setDurationMs(120);

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true));

        List<StepExecutionResultEntity> results = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(testExecutionId);
        List<StepExecutionResultEntity> step5 = results.stream().filter(r -> r.getStepIndex() == 5).toList();
        assertThat(step5).hasSize(1);
        assertThat(step5.get(0).getStepName()).isEqualTo("Verify Header");
        assertThat(step5.get(0).getAction().name()).isEqualTo("VERIFY_TEXT");
        assertThat(step5.get(0).getStatus().name()).isEqualTo("PASSED");
    }

    @Test
    @DisplayName("Test D: Concurrent duplicate delivery (10 concurrent requests, single row inserted, zero 500s)")
    void testProgress_ConcurrentDuplicateDelivery_AllSucceedSingleRow() throws Exception {
        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId(testExecutionId);
        req.setWorkerIncarnationId(testIncarnationId);
        req.setClaimGeneration(2L);
        req.setStepIndex(10);
        req.setStepName("Concurrent Step");
        req.setAction("CLICK");
        req.setStatus("PASSED");
        req.setDurationMs(150);

        int concurrency = 10;
        ExecutorService executor = Executors.newFixedThreadPool(concurrency);
        CountDownLatch readyLatch = new CountDownLatch(concurrency);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        for (int i = 0; i < concurrency; i++) {
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                startLatch.await();
                return mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                                .with(csrf())
                                .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                        .andReturn()
                        .getResponse()
                        .getStatus();
            }));
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown(); // trigger all 10 simultaneously

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : futures) {
            statuses.add(f.get(10, TimeUnit.SECONDS));
        }
        executor.shutdown();

        // All requests must succeed (HTTP 200) - zero 500 internal server errors
        assertThat(statuses).allMatch(s -> s == 200);

        // Exactly 1 row must be persisted in database for step 10
        List<StepExecutionResultEntity> results = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(testExecutionId);
        List<StepExecutionResultEntity> step10Results = results.stream()
                .filter(r -> r.getStepIndex() == 10)
                .toList();
        assertThat(step10Results).hasSize(1);
        assertThat(step10Results.get(0).getStatus().name()).isEqualTo("PASSED");
    }

    @Test
    @DisplayName("Test F: Different claim generations persist distinct rows for same step index")
    void testProgress_DifferentClaimGenerations_PersistDistinctRows() throws Exception {
        // Step 1 under Generation 2
        AssignmentProgressRequestDto reqGen2 = new AssignmentProgressRequestDto();
        reqGen2.setExecutionId(testExecutionId);
        reqGen2.setWorkerIncarnationId(testIncarnationId);
        reqGen2.setClaimGeneration(2L);
        reqGen2.setStepIndex(1);
        reqGen2.setStepName("Step 1 Gen 2");
        reqGen2.setAction("CLICK");
        reqGen2.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + testWorkerId + "/assignments/" + testAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqGen2)))
                .andExpect(status().isOk());

        // Now simulate worker failure and execution reassignment to generation 3 with new assignment
        String newWorkerId = "worker-gen3";
        String newIncarnationId = UUID.randomUUID().toString();
        String newAssignmentId = "assign-gen3-" + UUID.randomUUID().toString().substring(0, 8);

        ExecutionWorkerEntity w3 = new ExecutionWorkerEntity();
        w3.setWorkerId(newWorkerId);
        w3.setWorkerIncarnationId(newIncarnationId);
        w3.setHostname("worker3.local");
        w3.setIpAddress("127.0.0.1");
        w3.setOs("LINUX");
        w3.setArchitecture("x86_64");
        w3.setMaxConcurrency(2);
        w3.setActiveConcurrency(1);
        w3.setStatus(WorkerStatus.ONLINE);
        w3.setSessionTokenHash("dummy_hash_3");
        w3.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.save(w3);

        ExecutionEntity exec = executionRepository.findById(testExecutionId).orElseThrow();
        exec.setClaimGeneration(3L);
        exec.setClaimedByWorker(newWorkerId + ":" + newIncarnationId);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        executionRepository.save(exec);

        ExecutionWorkerAssignmentEntity assign3 = new ExecutionWorkerAssignmentEntity();
        assign3.setAssignmentId(newAssignmentId);
        assign3.setExecutionId(testExecutionId);
        assign3.setWorkerId(newWorkerId);
        assign3.setWorkerIncarnationId(newIncarnationId);
        assign3.setClaimGeneration(3L);
        assign3.setStatus(AssignmentStatus.ASSIGNED);
        assign3.setAssignedAt(Instant.now());
        assign3.setLastHeartbeatAt(Instant.now());
        assignmentRepository.save(assign3);

        // Step 1 under Generation 3
        AssignmentProgressRequestDto reqGen3 = new AssignmentProgressRequestDto();
        reqGen3.setExecutionId(testExecutionId);
        reqGen3.setWorkerIncarnationId(newIncarnationId);
        reqGen3.setClaimGeneration(3L);
        reqGen3.setStepIndex(1);
        reqGen3.setStepName("Step 1 Gen 3");
        reqGen3.setAction("CLICK");
        reqGen3.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/" + newWorkerId + "/assignments/" + newAssignmentId + "/progress")
                        .with(csrf())
                        .with(authentication(createWorkerAuth(newWorkerId, newIncarnationId)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reqGen3)))
                .andExpect(status().isOk());

        // Verify both generation rows exist for step index 1
        List<StepExecutionResultEntity> results = stepResultRepository.findByExecutionIdOrderByStepIndexAsc(testExecutionId);
        List<StepExecutionResultEntity> step1Results = results.stream().filter(r -> r.getStepIndex() == 1).toList();
        assertThat(step1Results).hasSize(2);
        assertThat(step1Results).extracting(StepExecutionResultEntity::getClaimGeneration).containsExactlyInAnyOrder(2L, 3L);
    }

    @Test
    @DisplayName("Test G: Direct database constraint enforcement throws DataIntegrityViolationException")
    void testProgress_DirectDatabaseUniqueConstraintEnforced() {
        String id1 = UUID.randomUUID().toString();
        String id2 = UUID.randomUUID().toString();

        // Direct insert 1
        jdbcTemplate.update("""
            INSERT INTO step_execution_results (invocation_id, execution_id, claim_generation, data_iteration_index, execution_seq, step_index, authored_node_id, step_name, action, status)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
                id1, testExecutionId, 2L, 1, 99, 99, "node-99", "Direct Step", "CLICK", "PASSED"
        );

        // Direct duplicate insert with different invocation_id but same (execution_id, claim_generation, data_iteration_index, execution_seq)
        org.junit.jupiter.api.Assertions.assertThrows(
                DataIntegrityViolationException.class,
                () -> jdbcTemplate.update("""
                INSERT INTO step_execution_results (invocation_id, execution_id, claim_generation, data_iteration_index, execution_seq, step_index, authored_node_id, step_name, action, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                        id2, testExecutionId, 2L, 1, 99, 99, "node-99", "Direct Step Duplicate", "CLICK", "PASSED"
                )
        );
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        stepResultRepository.deleteAll();
        assignmentRepository.deleteAll();
        queueRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = 'proj-grid-test')");
        jdbcTemplate.update("DELETE FROM executions WHERE project_id = 'proj-grid-test'");
        jdbcTemplate.update("DELETE FROM projects WHERE id = 'proj-grid-test'");
    }
}
