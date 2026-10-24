package com.openautomate.persistence;

import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ExecutionFencingIntegrationTest {

    @Autowired
    private ExecutionJpaRepository executionJpaRepository;

    @Autowired
    private ProjectJpaRepository projectJpaRepository;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private com.openautomate.repository.ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private ExecutionReportFilesystemService executionReportFilesystemService;

    private ProjectEntity testProject;
    private com.openautomate.repository.entity.UserEntity testUser;

    @BeforeEach
    void setUp() {
        if (!userRepository.existsByEmailIgnoreCase("fencing-test@openautomate.local")) {
            testUser = userRepository.saveAndFlush(new com.openautomate.repository.entity.UserEntity("fencing-test@openautomate.local", "hash", "Fencing User"));
        } else {
            testUser = userRepository.findByEmailIgnoreCase("fencing-test@openautomate.local").get();
        }

        String projId = "fencing-test-proj-" + UUID.randomUUID().toString().substring(0, 8);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            testProject = projectJpaRepository.save(new ProjectEntity(
                    projId,
                    "Fencing Test Project " + projId,
                    "Fencing test description",
                    com.openautomate.model.ProjectType.WEB,
                    "/tmp/" + projId,
                    Instant.now(),
                    Instant.now(),
                    testUser.getId()
            ));
            membershipRepository.save(new com.openautomate.repository.entity.ProjectMembershipEntity(
                    projId,
                    testUser.getId(),
                    com.openautomate.model.auth.ProjectRole.OWNER
            ));
            return null;
        });
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        if (testProject != null) {
            String projId = testProject.getId();
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
                jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projId);
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projId);
                jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", projId);
                jdbcTemplate.update("DELETE FROM project_memberships WHERE project_id = ?", projId);
                jdbcTemplate.update("DELETE FROM projects WHERE id = ?", projId);
                return null;
            });
        }
    }

    @Test
    @Transactional
    @DisplayName("Should successfully update heartbeat for current valid generation and reject stale generation")
    void testHeartbeatGenerationValidation() {
        String executionId = "exec-hb-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setProject(testProject);
        entity.setTestCaseId("tc-1");
        entity.setTestCaseName("Heartbeat Test");
        entity.setStatus(ExecutionStatus.RUNNING);
        entity.setStartTime(Instant.now());
        entity.setClaimGeneration(1L);
        entity.setClaimedByWorker("worker-1");
        entity.setClaimExpiresAt(Instant.now().plusSeconds(300));
        executionJpaRepository.saveAndFlush(entity);

        Instant now = Instant.now();
        Instant newExpiry = now.plusSeconds(300);

        // 1. Heartbeat with generation 1 (current) succeeds
        int updated = executionJpaRepository.updateHeartbeat(
                executionId, 1L, now, newExpiry, ExecutionStatus.RUNNING
        );
        assertThat(updated).isEqualTo(1);

        // 2. Heartbeat with generation 0 (stale) must return 0 rows
        int staleUpdated = executionJpaRepository.updateHeartbeat(
                executionId, 0L, now, newExpiry, ExecutionStatus.RUNNING
        );
        assertThat(staleUpdated).isEqualTo(0);
    }

    @Test
    @Transactional
    @DisplayName("Should recover expired lease, bump generation, and fence out stale worker writes")
    void testLeaseExpirationAndStaleWorkerFencing() {
        String executionId = "exec-fence-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setProject(testProject);
        entity.setTestCaseId("tc-fence");
        entity.setTestCaseName("Fencing Test");
        entity.setStatus(ExecutionStatus.RUNNING);
        entity.setStartTime(Instant.now().minusSeconds(400));
        entity.setClaimGeneration(1L);
        entity.setClaimedByWorker("worker-stale");
        // Lease expired 100 seconds ago
        entity.setClaimExpiresAt(Instant.now().minusSeconds(100));
        executionJpaRepository.saveAndFlush(entity);

        // Step 1: Recovery sweeper detects expired execution
        Instant now = Instant.now();
        List<ExecutionEntity> expired = executionJpaRepository.findExpiredExecutions(
                List.of(ExecutionStatus.RUNNING, ExecutionStatus.CANCEL_PENDING), now
        );
        assertThat(expired).extracting(ExecutionEntity::getId).contains(executionId);

        // Step 2: Recovery commits generation 2 and transitions to ERROR (UNCONFIRMED_TIMEOUT)
        int recovered = executionJpaRepository.recoverExpiredExecution(
                executionId,
                List.of(ExecutionStatus.RUNNING, ExecutionStatus.CANCEL_PENDING),
                now,
                ExecutionStatus.ERROR,
                "UNCONFIRMED_TIMEOUT",
                now,
                "Execution lease expired"
        );
        assertThat(recovered).isEqualTo(1);

        // Verify row has claim_generation = 2 and status = ERROR
        ExecutionEntity recoveredEntity = executionJpaRepository.findById(executionId).orElseThrow();
        assertThat(recoveredEntity.getClaimGeneration()).isEqualTo(2L);
        assertThat(recoveredEntity.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(recoveredEntity.getCleanupStatus()).isEqualTo("UNCONFIRMED_TIMEOUT");

        // Step 3: Stale worker (holding generation 1) wakes up and attempts to commit step result via saveExecutionReport
        ExecutionResult staleWorkerResult = new ExecutionResult(executionId, testProject.getId(), "tc-fence", "Fencing Test");
        staleWorkerResult.setClaimGeneration(1L); // Stale generation 1!
        staleWorkerResult.setStatus(ExecutionStatus.PASSED);
        StepExecutionResult step = new StepExecutionResult("step-1", 1, "Click button", ActionType.CLICK);
        step.setStatus(com.openautomate.model.execution.StepExecutionStatus.PASSED);
        step.setClaimGeneration(1L);
        staleWorkerResult.getStepResults().add(step);

        assertThatThrownBy(() -> executionReportFilesystemService.saveExecutionReport(null, staleWorkerResult))
                .isInstanceOf(StaleWorkerFencedException.class)
                .hasMessageContaining("Worker with generation 1 is fenced out");

        // Step 4: Stale worker completion update via finalizeExecutionFenced must match 0 rows
        int completionUpdated = executionJpaRepository.finalizeExecutionFenced(
                executionId,
                1L, // stale generation 1
                ExecutionStatus.RUNNING,
                ExecutionStatus.PASSED,
                "CLEAN_EXIT",
                Instant.now(),
                1000L,
                null,
                null
        );
        assertThat(completionUpdated).isEqualTo(0);

        // Database row remains intact with ERROR from recovery
        ExecutionEntity finalEntity = executionJpaRepository.findById(executionId).orElseThrow();
        assertThat(finalEntity.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(finalEntity.getClaimGeneration()).isEqualTo(2L);
    }

    @Test
    @Transactional
    @DisplayName("Valid current-generation worker can persist results and artifacts")
    void testValidCurrentGenerationWorkerCanPersistResult() {
        String executionId = "exec-valid-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setProject(testProject);
        entity.setTestCaseId("tc-valid");
        entity.setTestCaseName("Valid Fencing Test");
        entity.setStatus(ExecutionStatus.RUNNING);
        entity.setStartTime(Instant.now());
        entity.setClaimGeneration(1L);
        entity.setClaimedByWorker("worker-valid");
        entity.setClaimExpiresAt(Instant.now().plusSeconds(300));
        executionJpaRepository.saveAndFlush(entity);

        ExecutionResult validResult = new ExecutionResult(executionId, testProject.getId(), "tc-valid", "Valid Fencing Test");
        validResult.setClaimGeneration(1L);
        validResult.setStatus(ExecutionStatus.PASSED);
        StepExecutionResult step = new StepExecutionResult("step-valid-1", 1, "Click submit", ActionType.CLICK);
        step.setStatus(com.openautomate.model.execution.StepExecutionStatus.PASSED);
        step.setClaimGeneration(1L);
        validResult.getStepResults().add(step);

        executionReportFilesystemService.saveExecutionReport(null, validResult);

        ExecutionEntity persisted = executionJpaRepository.findById(executionId).orElseThrow();
        assertThat(persisted.getClaimGeneration()).isEqualTo(1L);
        assertThat(persisted.getStepResults()).hasSize(1);
        assertThat(persisted.getStepResults().get(0).getClaimGeneration()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Concurrent recovery attempts race on the same expired candidate: exactly one wins and generation bumps once")
    void testConcurrentRecoveryAttemptsRaceOnlyOneWins() throws Exception {
        String executionId = "exec-race-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setProject(testProject);
        entity.setTestCaseId("tc-race");
        entity.setTestCaseName("Race Test");
        entity.setStatus(ExecutionStatus.RUNNING);
        entity.setStartTime(Instant.now().minusSeconds(500));
        entity.setClaimGeneration(1L);
        entity.setClaimedByWorker("worker-race");
        entity.setClaimExpiresAt(Instant.now().minusSeconds(200));
        executionJpaRepository.saveAndFlush(entity);

        int concurrency = 2;
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(concurrency);
        java.util.concurrent.CyclicBarrier barrier = new java.util.concurrent.CyclicBarrier(concurrency);
        java.util.concurrent.atomic.AtomicInteger totalWins = new java.util.concurrent.atomic.AtomicInteger(0);

        java.util.List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>();
        Instant now = Instant.now();

        for (int i = 0; i < concurrency; i++) {
            futures.add(pool.submit(() -> {
                try {
                    barrier.await();
                    Integer updated = new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                            .execute(status -> executionJpaRepository.recoverExpiredExecution(
                                    executionId,
                                    List.of(ExecutionStatus.RUNNING, ExecutionStatus.CANCEL_PENDING),
                                    now,
                                    ExecutionStatus.ERROR,
                                    "UNCONFIRMED_TIMEOUT",
                                    now,
                                    "Recovered by race test"
                            ));
                    if (updated != null && updated > 0) {
                        totalWins.addAndGet(updated);
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        for (java.util.concurrent.Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        // Exactly one thread won the atomic compare-and-set
        assertThat(totalWins.get()).isEqualTo(1);

        ExecutionEntity recovered = executionJpaRepository.findById(executionId).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        // Generation incremented exactly once: 1 -> 2
        assertThat(recovered.getClaimGeneration()).isEqualTo(2L);
    }

    @Test
    @Transactional
    @DisplayName("Stale worker cannot renew lease or heartbeat after recovery")
    void testStaleWorkerCannotRenewLeaseAfterRecovery() {
        String executionId = "exec-stale-hb-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setProject(testProject);
        entity.setTestCaseId("tc-stale-hb");
        entity.setTestCaseName("Stale Heartbeat Test");
        entity.setStatus(ExecutionStatus.RUNNING);
        entity.setStartTime(Instant.now().minusSeconds(400));
        entity.setClaimGeneration(1L);
        entity.setClaimedByWorker("worker-stale");
        entity.setClaimExpiresAt(Instant.now().minusSeconds(50));
        executionJpaRepository.saveAndFlush(entity);

        Instant now = Instant.now();
        // Recovery advances generation 1 -> 2 and sets status = ERROR
        int recovered = executionJpaRepository.recoverExpiredExecution(
                executionId,
                List.of(ExecutionStatus.RUNNING, ExecutionStatus.CANCEL_PENDING),
                now,
                ExecutionStatus.ERROR,
                "UNCONFIRMED_TIMEOUT",
                now,
                "Recovered"
        );
        assertThat(recovered).isEqualTo(1);

        // Stale worker tries to renew heartbeat with generation 1
        int renewed = executionJpaRepository.updateHeartbeat(
                executionId,
                1L, // stale generation
                Instant.now(),
                Instant.now().plusSeconds(300),
                ExecutionStatus.RUNNING
        );
        assertThat(renewed).isEqualTo(0);
    }
}
