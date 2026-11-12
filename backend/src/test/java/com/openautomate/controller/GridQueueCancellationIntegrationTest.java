package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.grid.*;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.grid.GridExecutionRecoveryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GridQueueCancellationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ExecutionDispatchService dispatchService;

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
    private ProjectJpaRepository projectRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private ProjectEntity testProject;
    private String workerId;
    private String incarnationId;

    @BeforeEach
    void setUp() {
        assignmentRepository.deleteAll();
        queueRepository.deleteAll();

        testProject = projectRepository.findById("proj-queue-cancel").orElseGet(() -> {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            return tx.execute(status -> {
                UUID ownerId = jdbcTemplate.query(
                        "SELECT id FROM users ORDER BY created_at ASC LIMIT 1",
                        (rs, rn) -> UUID.fromString(rs.getString("id"))
                ).stream().findFirst().orElseGet(() -> {
                    UUID id = UUID.randomUUID();
                    jdbcTemplate.update(
                            "INSERT INTO users (id, email, full_name, password_hash, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                            id, "queue-cancel-" + id.toString().substring(0, 8) + "@openautomate.test", "Queue Cancel Owner", "hash"
                    );
                    return id;
                });
                jdbcTemplate.update(
                        "INSERT INTO projects (id, name, description, project_type, filesystem_path, owner_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                        "proj-queue-cancel", "Queue Cancel Test Project " + UUID.randomUUID().toString().substring(0, 8), "desc", "WEB", "/tmp/proj-queue-cancel", ownerId
                );
                jdbcTemplate.update(
                        "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, 'OWNER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                        UUID.randomUUID(), "proj-queue-cancel", ownerId
                );
                return projectRepository.findById("proj-queue-cancel").orElseThrow();
            });
        });

        workerId = "worker-cancel-" + UUID.randomUUID().toString().substring(0, 6);
        incarnationId = UUID.randomUUID().toString();

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname("worker.local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("LINUX");
        worker.setArchitecture("x86_64");
        worker.setMaxConcurrency(4);
        worker.setActiveConcurrency(0);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("test_hash");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.save(worker);
    }

    private ExecutionEntity createExecution(String executionId, ExecutionStatus status, Long generation) {
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId(executionId);
        exec.setProject(testProject);
        exec.setTestCaseId("tc-cancel");
        exec.setTestCaseName("Cancellation Test Case");
        exec.setStatus(status);
        exec.setStartTime(Instant.now());
        exec.setClaimGeneration(generation != null ? generation : 1L);
        return executionRepository.saveAndFlush(exec);
    }

    private ExecutionDispatchQueueEntity createQueueItem(String executionId, DispatchQueueStatus status, Instant nextVisibleAt) {
        ExecutionDispatchQueueEntity queue = new ExecutionDispatchQueueEntity();
        queue.setQueueId("q-" + UUID.randomUUID().toString().substring(0, 8));
        queue.setExecutionId(executionId);
        queue.setProjectId(testProject.getId());
        queue.setStatus(status);
        queue.setPriority(100);
        queue.setRequiredBrowserEngine(BrowserEngine.CHROMIUM);
        queue.setPayload("{\"testCaseId\":\"tc-cancel\"}");
        queue.setEnqueuedAt(Instant.now());
        queue.setNextVisibleAt(nextVisibleAt != null ? nextVisibleAt : Instant.now());
        queue.setAttempts(status == DispatchQueueStatus.RETRY_PENDING ? 1 : 0);
        queue.setMaxAttempts(3);
        return queueRepository.saveAndFlush(queue);
    }

    @Test
    @DisplayName("Scenario A: Administratively cancelling QUEUED execution updates both queue and parent execution atomically")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testCancelQueuedExecutionSynchronizesStatus() throws Exception {
        String execId = "exec-queue-a-" + UUID.randomUUID().toString().substring(0, 6);
        createExecution(execId, ExecutionStatus.QUEUED, 1L);
        createQueueItem(execId, DispatchQueueStatus.QUEUED, Instant.now());

        mockMvc.perform(delete("/api/v1/admin/grid/queue/" + execId).with(csrf()))
                .andExpect(status().isNoContent());

        ExecutionEntity updatedExec = executionRepository.findById(execId).orElseThrow();
        ExecutionDispatchQueueEntity updatedQueue = queueRepository.findByExecutionId(execId).orElseThrow();

        assertThat(updatedQueue.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);
        assertThat(updatedExec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(updatedExec.getEndTime()).isNotNull();
        assertThat(updatedExec.getClaimGeneration()).isEqualTo(2L);
        assertThat(updatedExec.getCancellationRequestedAt()).isNotNull();
        assertThat(updatedExec.getCancellationReason()).contains("cancelled from dispatch queue");

        // Verify task cannot be claimed by worker poll
        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(workerId, incarnationId, pollReq);
        assertThat(pollResp.isHasAssignment()).isFalse();
    }

    @Test
    @DisplayName("Scenario B: Administratively cancelling RETRY_PENDING execution prevents retry and sets terminal CANCELLED")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testCancelRetryPendingExecution() throws Exception {
        String execId = "exec-queue-b-" + UUID.randomUUID().toString().substring(0, 6);
        createExecution(execId, ExecutionStatus.QUEUED, 2L);
        // Backoff delay placed 30 seconds into the future
        createQueueItem(execId, DispatchQueueStatus.RETRY_PENDING, Instant.now().plusSeconds(30));

        int affected = dispatchService.cancelQueuedExecution(execId);
        assertThat(affected).isEqualTo(1);

        ExecutionEntity updatedExec = executionRepository.findById(execId).orElseThrow();
        ExecutionDispatchQueueEntity updatedQueue = queueRepository.findByExecutionId(execId).orElseThrow();

        assertThat(updatedQueue.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);
        assertThat(updatedExec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(updatedExec.getEndTime()).isNotNull();
        assertThat(updatedExec.getClaimGeneration()).isEqualTo(3L);

        // Fast forward visibility to past; worker poll must still not claim cancelled retry task
        updatedQueue.setNextVisibleAt(Instant.now().minusSeconds(1));
        queueRepository.saveAndFlush(updatedQueue);

        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 10);
        WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(workerId, incarnationId, pollReq);
        assertThat(pollResp.isHasAssignment()).isFalse();
    }

    @Test
    @DisplayName("Scenario C & D: Administratively cancelling RUNNING/ASSIGNED execution transitions to CANCEL_PENDING and notifies worker via heartbeat")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testCancelRunningExecutionNotifiesWorker() throws Exception {
        String execId = "exec-queue-cd-" + UUID.randomUUID().toString().substring(0, 6);
        ExecutionEntity exec = createExecution(execId, ExecutionStatus.RUNNING, 2L);
        exec.setClaimedByWorker(workerId + ":" + incarnationId);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        executionRepository.saveAndFlush(exec);

        ExecutionDispatchQueueEntity queue = createQueueItem(execId, DispatchQueueStatus.ASSIGNED, Instant.now());
        queue.setAssignedWorkerId(workerId);
        queue.setAssignedWorkerIncarnationId(incarnationId);
        queueRepository.saveAndFlush(queue);

        String assignmentId = "asgn-cancel-" + UUID.randomUUID().toString().substring(0, 6);
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(assignmentId);
        assignment.setExecutionId(execId);
        assignment.setWorkerId(workerId);
        assignment.setWorkerIncarnationId(incarnationId);
        assignment.setClaimGeneration(2L);
        assignment.setStatus(AssignmentStatus.RUNNING);
        assignment.setAssignedAt(Instant.now());
        assignment.setStartedAt(Instant.now());
        assignmentRepository.saveAndFlush(assignment);

        // Administrator cancels via API
        mockMvc.perform(delete("/api/v1/admin/grid/queue/" + execId).with(csrf()))
                .andExpect(status().isNoContent());

        ExecutionEntity runningExec = executionRepository.findById(execId).orElseThrow();
        ExecutionDispatchQueueEntity runningQueue = queueRepository.findByExecutionId(execId).orElseThrow();

        assertThat(runningExec.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);
        assertThat(runningExec.getCancellationRequestedAt()).isNotNull();
        assertThat(runningQueue.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);

        // Worker sends heartbeat renewal -> must be informed of cancellation
        AssignmentHeartbeatRequestDto hbReq = new AssignmentHeartbeatRequestDto(incarnationId, execId, 2L);
        AssignmentHeartbeatResponseDto hbResp = dispatchService.renewAssignmentLease(workerId, incarnationId, assignmentId, hbReq);

        assertThat(hbResp.isRenewed()).isTrue();
        assertThat(hbResp.isCancellationRequested()).isTrue();

        // Worker finalizes execution as CANCELLED
        AssignmentCompleteRequestDto completeReq = new AssignmentCompleteRequestDto();
        completeReq.setWorkerIncarnationId(incarnationId);
        completeReq.setExecutionId(execId);
        completeReq.setClaimGeneration(2L);
        completeReq.setStatus("CANCELLED");
        completeReq.setDurationMs(1500L);
        completeReq.setCleanupStatus("CLEAN_EXIT");

        AssignmentCompleteResponseDto completeResp = dispatchService.completeAssignment(workerId, incarnationId, assignmentId, completeReq);
        assertThat(completeResp.isFinalized()).isTrue();
        assertThat(completeResp.getStatus()).isEqualTo("CANCELLED");

        ExecutionEntity finalExec = executionRepository.findById(execId).orElseThrow();
        assertThat(finalExec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
    }

    @Test
    @DisplayName("Scenario E: Terminal executions (PASSED, FAILED, ERROR, CANCELLED) cannot be overwritten; cancellation is idempotent")
    void testTerminalExecutionsPreservedIdempotently() {
        for (ExecutionStatus terminalStatus : List.of(ExecutionStatus.PASSED, ExecutionStatus.FAILED, ExecutionStatus.ERROR, ExecutionStatus.CANCELLED)) {
            String execId = "exec-term-" + terminalStatus.name().toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 4);
            ExecutionEntity exec = createExecution(execId, terminalStatus, 1L);
            Instant origEndTime = Instant.now().minusSeconds(60).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            exec.setEndTime(origEndTime);
            executionRepository.saveAndFlush(exec);

            createQueueItem(execId, DispatchQueueStatus.COMPLETED, Instant.now());

            int affected = dispatchService.cancelQueuedExecution(execId);
            assertThat(affected).isEqualTo(0);

            ExecutionEntity preserved = executionRepository.findById(execId).orElseThrow();
            assertThat(preserved.getStatus()).isEqualTo(terminalStatus);
            assertThat(preserved.getEndTime()).isEqualTo(origEndTime);
        }
    }

    @Test
    @DisplayName("Scenario F: Concurrent race between worker claim and queue cancellation produces consistent terminal state")
    void testConcurrentWorkerClaimAndQueueCancellation() throws Exception {
        String execId = "exec-race-" + UUID.randomUUID().toString().substring(0, 6);
        createExecution(execId, ExecutionStatus.QUEUED, 1L);
        createQueueItem(execId, DispatchQueueStatus.QUEUED, Instant.now());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CyclicBarrier barrier = new CyclicBarrier(2);
        CountDownLatch latch = new CountDownLatch(2);

        AtomicBoolean workerClaimed = new AtomicBoolean(false);
        AtomicInteger cancelAffected = new AtomicInteger(-1);

        // Thread 1: Worker polling & claiming
        pool.submit(() -> {
            try {
                barrier.await();
                WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto(incarnationId, 1, List.of("CHROMIUM"), 10);
                WorkerAssignmentPollResponseDto pollResp = dispatchService.pollAndClaimAssignment(workerId, incarnationId, pollReq);
                if (pollResp.isHasAssignment() && execId.equals(pollResp.getAssignment().getExecutionId())) {
                    workerClaimed.set(true);
                }
            } catch (Exception e) {
                // Expected if contention occurs
            } finally {
                latch.countDown();
            }
        });

        // Thread 2: Admin cancelling queue
        pool.submit(() -> {
            try {
                barrier.await();
                int res = dispatchService.cancelQueuedExecution(execId);
                cancelAffected.set(res);
            } catch (Exception e) {
                // Expected if contention occurs
            } finally {
                latch.countDown();
            }
        });

        assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();

        ExecutionEntity finalExec = executionRepository.findById(execId).orElseThrow();
        ExecutionDispatchQueueEntity finalQueue = queueRepository.findByExecutionId(execId).orElseThrow();

        assertThat(finalQueue.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);
        // Either worker claimed before cancel -> CANCEL_PENDING, or cancel won race -> CANCELLED
        if (workerClaimed.get()) {
            assertThat(finalExec.getStatus()).isIn(ExecutionStatus.CANCEL_PENDING, ExecutionStatus.CANCELLED);
        } else {
            assertThat(finalExec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        }
        assertThat(finalExec.getCancellationRequestedAt()).isNotNull();
    }

    @Test
    @DisplayName("Scenario F2: Recovery sweeper cannot resurrect a cancelled execution")
    void testRecoverySweeperCannotResurrectCancelledExecution() {
        String execId = "exec-sweep-cancel-" + UUID.randomUUID().toString().substring(0, 6);
        ExecutionEntity exec = createExecution(execId, ExecutionStatus.QUEUED, 1L);
        ExecutionDispatchQueueEntity queue = createQueueItem(execId, DispatchQueueStatus.QUEUED, Instant.now());

        // Cancel execution
        dispatchService.cancelQueuedExecution(execId);

        ExecutionEntity cancelledExec = executionRepository.findById(execId).orElseThrow();
        assertThat(cancelledExec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);

        // Run recovery sweeper
        recoveryService.recoverExpiredGridAssignments();

        // Verify status remains CANCELLED and generation fenced
        ExecutionEntity postSweepExec = executionRepository.findById(execId).orElseThrow();
        ExecutionDispatchQueueEntity postSweepQueue = queueRepository.findByExecutionId(execId).orElseThrow();

        assertThat(postSweepExec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(postSweepQueue.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);
    }

    @Test
    @DisplayName("Scenario G: Transaction rollback preserves consistency across queue and execution records")
    void testTransactionRollbackGuaranteesConsistency() {
        String execId = "exec-rollback-" + UUID.randomUUID().toString().substring(0, 6);
        createExecution(execId, ExecutionStatus.QUEUED, 1L);
        createQueueItem(execId, DispatchQueueStatus.QUEUED, Instant.now());

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        try {
            tx.execute(status -> {
                dispatchService.cancelQueuedExecution(execId);
                // Force an unexpected exception to trigger database rollback
                throw new RuntimeException("Simulated unexpected failure in transaction");
            });
        } catch (RuntimeException expected) {
            assertThat(expected.getMessage()).contains("Simulated unexpected failure");
        }

        // Verify rollback: both queue and execution must retain original QUEUED status
        ExecutionEntity rolledBackExec = executionRepository.findById(execId).orElseThrow();
        ExecutionDispatchQueueEntity rolledBackQueue = queueRepository.findByExecutionId(execId).orElseThrow();

        assertThat(rolledBackExec.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
        assertThat(rolledBackExec.getEndTime()).isNull();
        assertThat(rolledBackQueue.getStatus()).isEqualTo(DispatchQueueStatus.QUEUED);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = 'proj-queue-cancel')");
        jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = 'proj-queue-cancel')");
        jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE execution_id IN (SELECT id FROM executions WHERE project_id = 'proj-queue-cancel')");
        jdbcTemplate.update("DELETE FROM execution_dispatch_queue WHERE project_id = 'proj-queue-cancel'");
        jdbcTemplate.update("DELETE FROM executions WHERE project_id = 'proj-queue-cancel'");
        jdbcTemplate.update("DELETE FROM projects WHERE id = 'proj-queue-cancel'");
    }
}
