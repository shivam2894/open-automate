package com.openautomate.grid;

import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.grid.StaleExecutionAssignmentSweeperTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 06 Sweeper, Fencing, and Interrupted Execution Recovery Integration Test.
 * Verifies:
 * 1. Offline worker detection sweeper (last_heartbeat_at > 30s transitions to OFFLINE).
 * 2. Phase 1 Unstarted Dispatch Reclamation (DISPATCHED with started_at NULL reclaims to QUEUED,
 *    increments claim_generation, reconciles quota/capacity).
 * 3. Phase 2 Interrupted Execution Recovery (RUNNING with expired worker heartbeat transitions
 *    to ERROR with OUTCOME_UNKNOWN; zero blind redispatch; reconciles quota/capacity).
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase06SweeperAndFencingIntegrationTest {

    @Autowired
    private StaleExecutionAssignmentSweeperTask sweeperTask;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private ProjectConcurrencyQuotaJpaRepository quotaRepository;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Autowired
    private ConcurrencyReservationJpaRepository reservationRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private final java.util.List<String> createdProjectIds = new java.util.concurrent.CopyOnWriteArrayList<>();

    private UserEntity anchorUser;

    @BeforeEach
    void setUp() {
        anchorUser = userRepository.findAll().stream().findFirst().orElseGet(() ->
                userRepository.saveAndFlush(new UserEntity("p06-sweeper-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test", "hash", "P06 Sweeper User")));
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        for (String id : createdProjectIds) {
            jdbcTemplate.update("DELETE FROM concurrency_reservations WHERE project_id = ?", id);
            jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
            jdbcTemplate.update("DELETE FROM execution_dispatch_queue WHERE project_id = ?", id);
            jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", id);
            jdbcTemplate.update("DELETE FROM project_concurrency_quotas WHERE project_id = ?", id);
            jdbcTemplate.update("DELETE FROM projects WHERE id = ?", id);
        }
        createdProjectIds.clear();
        jdbcTemplate.update("DELETE FROM execution_workers WHERE worker_id LIKE 'worker-%'");
    }

    private ProjectEntity saveProjectWithOwner(String projectId, String name) {
        createdProjectIds.add(projectId);
        return new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            ProjectEntity p = new ProjectEntity(
                    projectId, name, "Test", ProjectType.WEB, "/tmp/" + projectId,
                    Instant.now(), Instant.now(), anchorUser.getId()
            );
            p = projectRepository.saveAndFlush(p);
            membershipRepository.saveAndFlush(new ProjectMembershipEntity(
                    projectId, anchorUser.getId(), com.openautomate.model.auth.ProjectRole.OWNER));
            return p;
        });
    }

    @Test
    @DisplayName("Verify offline worker detection transitions stale workers to OFFLINE")
    void testSweepOfflineWorkers() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String workerId = "worker-stale-" + suffix;
        String incarnationId = UUID.randomUUID().toString();

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname("host-" + suffix);
        worker.setIpAddress("127.0.0.1");
        worker.setOs("LINUX");
        worker.setArchitecture("X86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(0);
        worker.setLastHeartbeatAt(Instant.now().minusSeconds(60));
        worker.setRegisteredAt(Instant.now().minusSeconds(120));
        workerRepository.save(worker);

        int swept = sweeperTask.sweepOfflineWorkers();
        assertThat(swept).isGreaterThanOrEqualTo(1);

        ExecutionWorkerEntity refreshed = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(refreshed.getStatus()).isEqualTo(WorkerStatus.OFFLINE);
    }

    @Test
    @DisplayName("Verify Phase 1 reclaims stale unstarted dispatch to QUEUED and increments claim_generation")
    void testSweepUnstartedDispatches() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-unstarted-" + suffix;
        String executionId = "exec-unstarted-" + suffix;
        String workerId = "worker-unstarted-" + suffix;
        String incarnationId = UUID.randomUUID().toString();
        String assignmentId = "asgn_" + suffix;

        // 1. Project & Quota
        ProjectEntity project = saveProjectWithOwner(projectId, "Unstarted Test " + suffix);

        ProjectConcurrencyQuotaEntity quota = new ProjectConcurrencyQuotaEntity();
        quota.setProjectId(projectId);
        quota.setMaxConcurrentExecutions(5);
        quota.setAllocatedExecutions(1);
        quota.setUpdatedAt(Instant.now());
        quotaRepository.save(quota);

        // 2. Worker
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname("host-" + suffix);
        worker.setIpAddress("127.0.0.1");
        worker.setOs("LINUX");
        worker.setArchitecture("X86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setLastHeartbeatAt(Instant.now());
        worker.setRegisteredAt(Instant.now());
        workerRepository.save(worker);

        // 3. Execution in DISPATCHED state with expired claim (first saved without assignment to satisfy FK)
        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(executionId);
        execution.setProject(project);
        execution.setTestCaseId("tc-1");
        execution.setTestCaseName("Test Case 1");
        execution.setStatus(ExecutionStatus.DISPATCHED);
        execution.setStartTime(Instant.now());
        execution.setDurationMs(0);
        execution.setTotalSteps(1);
        execution.setCleanupStatus("NOT_APPLICABLE");
        execution.setClaimGeneration(1L);
        execution.setClaimedByWorker(workerId);
        execution.setWorkerIncarnationId(incarnationId);
        execution.setClaimExpiresAt(Instant.now().minusSeconds(10)); // Expired!
        executionRepository.save(execution);

        // 4. Assignment in ASSIGNED state with started_at NULL
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(assignmentId);
        assignment.setExecutionId(executionId);
        assignment.setWorkerId(workerId);
        assignment.setWorkerIncarnationId(incarnationId);
        assignment.setClaimGeneration(1L);
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        assignment.setAssignedAt(Instant.now().minusSeconds(20));
        assignment.setLastHeartbeatAt(Instant.now().minusSeconds(20));
        assignment.setStartedAt(null);
        assignmentRepository.save(assignment);

        // Link assignment to execution
        execution.setCurrentAssignmentId(assignmentId);
        executionRepository.save(execution);

        // 5. Concurrency Reservation in ACTIVE state
        ConcurrencyReservationEntity reservation = new ConcurrencyReservationEntity();
        reservation.setId(UUID.randomUUID());
        reservation.setProjectId(projectId);
        reservation.setExecutionId(executionId);
        reservation.setStatus("ACTIVE");
        reservation.setClaimGeneration(1L);
        reservation.setWorkerIncarnationId(incarnationId);
        reservation.setAllocatedAt(Instant.now().minusSeconds(20));
        reservationRepository.save(reservation);

        // Run Sweeper Phase 1
        int reclaimed = sweeperTask.sweepUnstartedDispatches();
        assertThat(reclaimed).isGreaterThanOrEqualTo(1);

        // Verify Execution transitioned back to QUEUED with incremented generation
        ExecutionEntity refreshedExec = executionRepository.findById(executionId).orElseThrow();
        assertThat(refreshedExec.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
        assertThat(refreshedExec.getClaimGeneration()).isEqualTo(2L);
        assertThat(refreshedExec.getClaimedByWorker()).isNull();
        assertThat(refreshedExec.getCurrentAssignmentId()).isNull();

        // Verify Assignment marked FENCED
        ExecutionWorkerAssignmentEntity refreshedAsgn = assignmentRepository.findById(assignmentId).orElseThrow();
        assertThat(refreshedAsgn.getStatus().name()).isEqualTo("FENCED");

        // Verify Project Quota decremented
        ProjectConcurrencyQuotaEntity refreshedQuota = quotaRepository.findById(projectId).orElseThrow();
        assertThat(refreshedQuota.getAllocatedExecutions()).isEqualTo(0);

        // Verify Worker Capacity decremented
        ExecutionWorkerEntity refreshedWorker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(refreshedWorker.getActiveConcurrency()).isEqualTo(0);
    }

    @Test
    @DisplayName("Verify Phase 2 recovers interrupted execution to ERROR / OUTCOME_UNKNOWN (zero blind redispatch)")
    void testSweepInterruptedExecutions() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-interrupted-" + suffix;
        String executionId = "exec-interrupted-" + suffix;
        String workerId = "worker-interrupted-" + suffix;
        String incarnationId = UUID.randomUUID().toString();
        String assignmentId = "asgn_" + suffix;

        // 1. Project & Quota
        ProjectEntity project = saveProjectWithOwner(projectId, "Interrupted Test " + suffix);

        ProjectConcurrencyQuotaEntity quota = new ProjectConcurrencyQuotaEntity();
        quota.setProjectId(projectId);
        quota.setMaxConcurrentExecutions(5);
        quota.setAllocatedExecutions(1);
        quota.setUpdatedAt(Instant.now());
        quotaRepository.save(quota);

        // 2. Worker with missed heartbeats (> 30s)
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname("host-" + suffix);
        worker.setIpAddress("127.0.0.1");
        worker.setOs("LINUX");
        worker.setArchitecture("X86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setLastHeartbeatAt(Instant.now().minusSeconds(45));
        worker.setRegisteredAt(Instant.now().minusSeconds(120));
        workerRepository.save(worker);

        // 3. Execution in RUNNING state (first saved without assignment to satisfy FK)
        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(executionId);
        execution.setProject(project);
        execution.setTestCaseId("tc-1");
        execution.setTestCaseName("Test Case 1");
        execution.setStatus(ExecutionStatus.RUNNING);
        execution.setStartTime(Instant.now().minusSeconds(40));
        execution.setDurationMs(0);
        execution.setTotalSteps(1);
        execution.setCleanupStatus("NOT_APPLICABLE");
        execution.setClaimGeneration(1L);
        execution.setClaimedByWorker(workerId);
        execution.setWorkerIncarnationId(incarnationId);
        execution.setLastHeartbeatAt(Instant.now().minusSeconds(45));
        executionRepository.save(execution);

        // 4. Assignment in RUNNING state with started_at populated
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(assignmentId);
        assignment.setExecutionId(executionId);
        assignment.setWorkerId(workerId);
        assignment.setWorkerIncarnationId(incarnationId);
        assignment.setClaimGeneration(1L);
        assignment.setStatus(AssignmentStatus.RUNNING);
        assignment.setAssignedAt(Instant.now().minusSeconds(50));
        assignment.setStartedAt(Instant.now().minusSeconds(40));
        assignment.setLastHeartbeatAt(Instant.now().minusSeconds(45));
        assignmentRepository.save(assignment);

        // Link assignment to execution
        execution.setCurrentAssignmentId(assignmentId);
        executionRepository.save(execution);

        // 5. Concurrency Reservation in ACTIVE state
        ConcurrencyReservationEntity reservation = new ConcurrencyReservationEntity();
        reservation.setId(UUID.randomUUID());
        reservation.setProjectId(projectId);
        reservation.setExecutionId(executionId);
        reservation.setStatus("ACTIVE");
        reservation.setClaimGeneration(1L);
        reservation.setWorkerIncarnationId(incarnationId);
        reservation.setAllocatedAt(Instant.now().minusSeconds(50));
        reservationRepository.save(reservation);

        // Run Sweeper Phase 2
        int recovered = sweeperTask.sweepInterruptedExecutions();
        assertThat(recovered).isGreaterThanOrEqualTo(1);

        // Verify Execution transitioned to ERROR with OUTCOME_UNKNOWN (Zero blind redispatch!)
        ExecutionEntity refreshedExec = executionRepository.findById(executionId).orElseThrow();
        assertThat(refreshedExec.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(refreshedExec.getErrorMessage()).contains("OUTCOME_UNKNOWN");

        // Verify Assignment marked FAILED
        ExecutionWorkerAssignmentEntity refreshedAsgn = assignmentRepository.findById(assignmentId).orElseThrow();
        assertThat(refreshedAsgn.getStatus()).isEqualTo(AssignmentStatus.FAILED);

        // Verify Project Quota decremented
        ProjectConcurrencyQuotaEntity refreshedQuota = quotaRepository.findById(projectId).orElseThrow();
        assertThat(refreshedQuota.getAllocatedExecutions()).isEqualTo(0);

        // Verify Worker Capacity decremented
        ExecutionWorkerEntity refreshedWorker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(refreshedWorker.getActiveConcurrency()).isEqualTo(0);
    }

    private record UnstartedSetup(
            String projectId,
            String executionId,
            String workerId,
            String incarnationId,
            String assignmentId
    ) {}

    private UnstartedSetup createUnstartedSetup(String label) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-" + label + "-" + suffix;
        String executionId = "exec-" + label + "-" + suffix;
        String workerId = "worker-" + label + "-" + suffix;
        String incarnationId = UUID.randomUUID().toString();
        String assignmentId = "asgn_" + suffix;

        ProjectEntity project = saveProjectWithOwner(projectId, "Test " + label + " " + suffix);

        ProjectConcurrencyQuotaEntity quota = new ProjectConcurrencyQuotaEntity();
        quota.setProjectId(projectId);
        quota.setMaxConcurrentExecutions(5);
        quota.setAllocatedExecutions(1);
        quota.setUpdatedAt(Instant.now());
        quotaRepository.save(quota);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname("host-" + suffix);
        worker.setIpAddress("127.0.0.1");
        worker.setOs("LINUX");
        worker.setArchitecture("X86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setLastHeartbeatAt(Instant.now());
        worker.setRegisteredAt(Instant.now());
        workerRepository.save(worker);

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(executionId);
        execution.setProject(project);
        execution.setTestCaseId("tc-1");
        execution.setTestCaseName("Test Case 1");
        execution.setStatus(ExecutionStatus.DISPATCHED);
        execution.setStartTime(Instant.now());
        execution.setDurationMs(0);
        execution.setTotalSteps(1);
        execution.setCleanupStatus("NOT_APPLICABLE");
        execution.setClaimGeneration(1L);
        execution.setClaimedByWorker(workerId);
        execution.setWorkerIncarnationId(incarnationId);
        execution.setClaimExpiresAt(Instant.now().minusSeconds(10));
        executionRepository.save(execution);

        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(assignmentId);
        assignment.setExecutionId(executionId);
        assignment.setWorkerId(workerId);
        assignment.setWorkerIncarnationId(incarnationId);
        assignment.setClaimGeneration(1L);
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        assignment.setAssignedAt(Instant.now().minusSeconds(20));
        assignment.setLastHeartbeatAt(Instant.now().minusSeconds(20));
        assignment.setStartedAt(null);
        assignmentRepository.save(assignment);

        execution.setCurrentAssignmentId(assignmentId);
        executionRepository.save(execution);

        ConcurrencyReservationEntity reservation = new ConcurrencyReservationEntity();
        reservation.setId(UUID.randomUUID());
        reservation.setProjectId(projectId);
        reservation.setExecutionId(executionId);
        reservation.setStatus("ACTIVE");
        reservation.setClaimGeneration(1L);
        reservation.setWorkerIncarnationId(incarnationId);
        reservation.setAllocatedAt(Instant.now().minusSeconds(20));
        reservationRepository.save(reservation);

        return new UnstartedSetup(projectId, executionId, workerId, incarnationId, assignmentId);
    }

    @Test
    @DisplayName("Verify 9-predicate CAS rejections when individual predicates are invalidated")
    void testNinePredicateCasRejection_WhenAnyPredicateInvalidated() {
        // Test 1: Invalidate Predicate 1 (non-existent execution ID)
        Boolean r1 = executionRepository.reclaimStaleUnstartedDispatch("non-existent-" + UUID.randomUUID());
        assertThat(r1).isFalse();

        // Test 2: Invalidate Predicate 3 (status != 'DISPATCHED')
        UnstartedSetup s2 = createUnstartedSetup("pred3");
        jdbcTemplate.update("UPDATE executions SET status = 'CANCEL_PENDING' WHERE id = ?", s2.executionId());
        Boolean r2 = executionRepository.reclaimStaleUnstartedDispatch(s2.executionId());
        assertThat(r2).isFalse();
        assertThat(quotaRepository.findById(s2.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(1);

        // Test 3: Invalidate Predicate 6 & 7 (claim_expires_at in the future)
        UnstartedSetup s3 = createUnstartedSetup("pred7");
        jdbcTemplate.update("UPDATE executions SET claim_expires_at = clock_timestamp() + INTERVAL '1 hour' WHERE id = ?", s3.executionId());
        Boolean r3 = executionRepository.reclaimStaleUnstartedDispatch(s3.executionId());
        assertThat(r3).isFalse();
        assertThat(quotaRepository.findById(s3.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(1);

        // Test 4: Invalidate Predicate 9a (started_at IS NOT NULL on assignment)
        UnstartedSetup s4 = createUnstartedSetup("pred9a");
        jdbcTemplate.update("UPDATE execution_worker_assignments SET started_at = clock_timestamp() WHERE assignment_id = ?", s4.assignmentId());
        Boolean r4 = executionRepository.reclaimStaleUnstartedDispatch(s4.executionId());
        assertThat(r4).isFalse(); // Refuses to reclaim started execution via unstarted sweeper
        assertThat(quotaRepository.findById(s4.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(1);

        // Test 5: Invalidate Predicate 9b (asgn_status != 'ASSIGNED')
        UnstartedSetup s5 = createUnstartedSetup("pred9b");
        jdbcTemplate.update("UPDATE execution_worker_assignments SET status = 'CANCELLED' WHERE assignment_id = ?", s5.assignmentId());
        Boolean r5 = executionRepository.reclaimStaleUnstartedDispatch(s5.executionId());
        assertThat(r5).isFalse();
        assertThat(quotaRepository.findById(s5.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(1);

        // Test 6: Invalidate assignment linkage (current_assignment_id is NULL)
        UnstartedSetup s6 = createUnstartedSetup("pred-unlink");
        jdbcTemplate.update("UPDATE executions SET current_assignment_id = NULL WHERE id = ?", s6.executionId());
        Boolean r6 = executionRepository.reclaimStaleUnstartedDispatch(s6.executionId());
        assertThat(r6).isFalse();
        assertThat(quotaRepository.findById(s6.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(1);
    }

    @Test
    @DisplayName("Verify duplicate reclamation cannot release quota or capacity twice")
    void testDuplicateReclamationCannotReleaseQuotaOrCapacityTwice() {
        UnstartedSetup setup = createUnstartedSetup("dup-rec");

        // First attempt succeeds
        Boolean firstRec = executionRepository.reclaimStaleUnstartedDispatch(setup.executionId());
        assertThat(firstRec).isTrue();
        assertThat(quotaRepository.findById(setup.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(0);
        assertThat(workerRepository.findByWorkerIdAndWorkerIncarnationId(setup.workerId(), setup.incarnationId()).orElseThrow().getActiveConcurrency()).isEqualTo(0);

        // Second duplicate attempt is idempotent and rejected
        Boolean secondRec = executionRepository.reclaimStaleUnstartedDispatch(setup.executionId());
        assertThat(secondRec).isFalse();

        // Invariants strictly preserved (not decremented below zero)
        assertThat(quotaRepository.findById(setup.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(0);
        assertThat(workerRepository.findByWorkerIdAndWorkerIncarnationId(setup.workerId(), setup.incarnationId()).orElseThrow().getActiveConcurrency()).isEqualTo(0);
    }

    @Test
    @DisplayName("Verify concurrent sweeper calls cannot reclaim same assignment twice")
    void testConcurrentSweepersCannotReclaimSameAssignmentTwice() throws Exception {
        UnstartedSetup setup = createUnstartedSetup("conc-rec");

        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        java.util.concurrent.Future<Boolean> f1 = executor.submit(() -> executionRepository.reclaimStaleUnstartedDispatch(setup.executionId()));
        java.util.concurrent.Future<Boolean> f2 = executor.submit(() -> executionRepository.reclaimStaleUnstartedDispatch(setup.executionId()));

        boolean res1 = f1.get(5, java.util.concurrent.TimeUnit.SECONDS);
        boolean res2 = f2.get(5, java.util.concurrent.TimeUnit.SECONDS);
        executor.shutdown();

        // Exactly one sweeper must succeed, and the other must return false
        assertThat(res1 ^ res2).isTrue();

        // Quota and capacity released exactly once
        assertThat(quotaRepository.findById(setup.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(0);
        assertThat(workerRepository.findByWorkerIdAndWorkerIncarnationId(setup.workerId(), setup.incarnationId()).orElseThrow().getActiveConcurrency()).isEqualTo(0);
    }

    @FunctionalInterface
    interface SqlMutator {
        void mutate(Connection conn, UnstartedSetup setup) throws Exception;
    }

    private void runConcurrentCasRaceTest(UnstartedSetup setup, SqlMutator mutator) throws Exception {
        try (Connection conn = jdbcTemplate.getDataSource().getConnection()) {
            conn.setAutoCommit(false);

            // Hold Tier 2 lock on project_concurrency_quotas row FOR UPDATE
            try (PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM project_concurrency_quotas WHERE project_id = ? FOR UPDATE")) {
                ps.setString(1, setup.projectId());
                ps.executeQuery();
            }

            // Launch sweeper in separate thread. It performs preliminary read, then blocks at Tier 2
            ExecutorService executor = Executors.newSingleThreadExecutor();
            Future<Boolean> sweeperFuture = executor.submit(() ->
                    executionRepository.reclaimStaleUnstartedDispatch(setup.executionId())
            );

            // Wait until sweeper thread has completed preliminary read and is actively waiting on Tier 2
            long waitStart = System.currentTimeMillis();
            boolean blocked = false;
            while (System.currentTimeMillis() - waitStart < 3000) {
                Integer waiting = jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND state = 'active' AND query LIKE '%reclaim_stale_unstarted_dispatch%'",
                        Integer.class
                );
                if (waiting != null && waiting > 0) {
                    blocked = true;
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(blocked).as("Sweeper thread must block on Tier 2 quota lock after preliminary read").isTrue();

            // Mutate the targeted predicate in Connection 1
            mutator.mutate(conn, setup);

            // Commit Connection 1, releasing Tier 2 lock and committing mutation
            conn.commit();

            // Sweeper unblocks and evaluates Tier 4 CAS
            Boolean result = sweeperFuture.get(5, TimeUnit.SECONDS);
            executor.shutdown();

            // Authoritative CAS must reject reclamation
            assertThat(result).isFalse();

            // Verify project quota and worker capacity remain unchanged
            assertThat(quotaRepository.findById(setup.projectId()).orElseThrow().getAllocatedExecutions()).isEqualTo(1);
            assertThat(workerRepository.findByWorkerIdAndWorkerIncarnationId(setup.workerId(), setup.incarnationId()).orElseThrow().getActiveConcurrency()).isEqualTo(1);

            // Verify reservation remains ACTIVE
            assertThat(reservationRepository.findByExecutionId(setup.executionId()).orElseThrow().getStatus()).isEqualTo("ACTIVE");
        }
    }

    @Test
    @DisplayName("Predicate 2: Verify CAS rejects reclamation when claim_generation is changed concurrently")
    void testCasRejectsChangedClaimGeneration() throws Exception {
        UnstartedSetup setup = createUnstartedSetup("gen-race");
        String newAssignmentId = "asgn-gen2-" + UUID.randomUUID().toString().substring(0, 8);
        runConcurrentCasRaceTest(setup, (conn, s) -> {
            try (PreparedStatement ps1 = conn.prepareStatement(
                    "INSERT INTO execution_worker_assignments (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation, attempt_number, status, assigned_at) " +
                    "VALUES (?, ?, ?, ?, 2, 2, 'ASSIGNED', clock_timestamp())");
                 PreparedStatement ps2 = conn.prepareStatement(
                    "UPDATE executions SET current_assignment_id = ?, claim_generation = 2 WHERE id = ?")) {
                ps1.setString(1, newAssignmentId);
                ps1.setString(2, s.executionId());
                ps1.setString(3, s.workerId());
                ps1.setString(4, s.incarnationId());
                ps1.executeUpdate();

                ps2.setString(1, newAssignmentId);
                ps2.setString(2, s.executionId());
                ps2.executeUpdate();
            }
        });
        ExecutionEntity exec = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.DISPATCHED);
        assertThat(exec.getClaimGeneration()).isEqualTo(2L);
        assertThat(exec.getCurrentAssignmentId()).isEqualTo(newAssignmentId);
    }

    @Test
    @DisplayName("Predicate 4: Verify CAS rejects reclamation when claimed_by_worker is changed concurrently")
    void testCasRejectsChangedClaimedWorker() throws Exception {
        UnstartedSetup setup = createUnstartedSetup("wrk-race");
        String newWorkerId = "worker-race-new-" + UUID.randomUUID().toString().substring(0, 8);
        ExecutionWorkerEntity newWorker = new ExecutionWorkerEntity();
        newWorker.setWorkerId(newWorkerId);
        newWorker.setWorkerIncarnationId(setup.incarnationId());
        newWorker.setHostname("host-wrk-race");
        newWorker.setIpAddress("127.0.0.1");
        newWorker.setOs("LINUX");
        newWorker.setArchitecture("X86_64");
        newWorker.setStatus(WorkerStatus.ONLINE);
        newWorker.setMaxConcurrency(2);
        newWorker.setActiveConcurrency(1);
        newWorker.setLastHeartbeatAt(Instant.now());
        newWorker.setRegisteredAt(Instant.now());
        workerRepository.save(newWorker);

        String newAssignmentId = "asgn-wrk2-" + UUID.randomUUID().toString().substring(0, 8);
        runConcurrentCasRaceTest(setup, (conn, s) -> {
            try (PreparedStatement ps1 = conn.prepareStatement(
                    "INSERT INTO execution_worker_assignments (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation, attempt_number, status, assigned_at) " +
                    "VALUES (?, ?, ?, ?, 1, 1, 'ASSIGNED', clock_timestamp())");
                 PreparedStatement ps2 = conn.prepareStatement(
                    "UPDATE executions SET current_assignment_id = ?, claimed_by_worker = ? WHERE id = ?")) {
                ps1.setString(1, newAssignmentId);
                ps1.setString(2, s.executionId());
                ps1.setString(3, newWorkerId);
                ps1.setString(4, s.incarnationId());
                ps1.executeUpdate();

                ps2.setString(1, newAssignmentId);
                ps2.setString(2, newWorkerId);
                ps2.setString(3, s.executionId());
                ps2.executeUpdate();
            }
        });
        ExecutionEntity exec = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.DISPATCHED);
        assertThat(exec.getClaimedByWorker()).isEqualTo(newWorkerId);
    }

    @Test
    @DisplayName("Predicate 5: Verify CAS rejects reclamation when worker_incarnation_id is changed concurrently")
    void testCasRejectsChangedWorkerIncarnation() throws Exception {
        UnstartedSetup setup = createUnstartedSetup("inc-race");
        String newIncarnationId = UUID.randomUUID().toString();
        ExecutionWorkerEntity newWorkerInc = new ExecutionWorkerEntity();
        newWorkerInc.setWorkerId(setup.workerId());
        newWorkerInc.setWorkerIncarnationId(newIncarnationId);
        newWorkerInc.setHostname("host-inc-race");
        newWorkerInc.setIpAddress("127.0.0.1");
        newWorkerInc.setOs("LINUX");
        newWorkerInc.setArchitecture("X86_64");
        newWorkerInc.setStatus(WorkerStatus.ONLINE);
        newWorkerInc.setMaxConcurrency(2);
        newWorkerInc.setActiveConcurrency(1);
        newWorkerInc.setLastHeartbeatAt(Instant.now());
        newWorkerInc.setRegisteredAt(Instant.now());
        workerRepository.save(newWorkerInc);

        String newAssignmentId = "asgn-inc2-" + UUID.randomUUID().toString().substring(0, 8);
        runConcurrentCasRaceTest(setup, (conn, s) -> {
            try (PreparedStatement ps1 = conn.prepareStatement(
                    "INSERT INTO execution_worker_assignments (assignment_id, execution_id, worker_id, worker_incarnation_id, claim_generation, attempt_number, status, assigned_at) " +
                    "VALUES (?, ?, ?, ?, 1, 1, 'ASSIGNED', clock_timestamp())");
                 PreparedStatement ps2 = conn.prepareStatement(
                    "UPDATE executions SET current_assignment_id = ?, worker_incarnation_id = ? WHERE id = ?")) {
                ps1.setString(1, newAssignmentId);
                ps1.setString(2, s.executionId());
                ps1.setString(3, s.workerId());
                ps1.setString(4, newIncarnationId);
                ps1.executeUpdate();

                ps2.setString(1, newAssignmentId);
                ps2.setString(2, newIncarnationId);
                ps2.setString(3, s.executionId());
                ps2.executeUpdate();
            }
        });
        ExecutionEntity exec = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.DISPATCHED);
        assertThat(exec.getWorkerIncarnationId()).isEqualTo(newIncarnationId);
    }

    @Test
    @DisplayName("Predicate 6: Verify CAS rejects reclamation when claim_expires_at is changed concurrently")
    void testCasRejectsExtendedClaimExpiry() throws Exception {
        UnstartedSetup setup = createUnstartedSetup("exp-race");
        runConcurrentCasRaceTest(setup, (conn, s) -> {
            try (PreparedStatement ps = conn.prepareStatement("UPDATE executions SET claim_expires_at = clock_timestamp() - INTERVAL '45 seconds' WHERE id = ?")) {
                ps.setString(1, s.executionId());
                ps.executeUpdate();
            }
        });
        ExecutionEntity exec = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.DISPATCHED);
    }

    @Test
    @DisplayName("Predicate 8: Verify CAS rejects reclamation when last_heartbeat_at is changed concurrently")
    void testCasRejectsChangedHeartbeatTimestamp() throws Exception {
        UnstartedSetup setup = createUnstartedSetup("hb-race");
        runConcurrentCasRaceTest(setup, (conn, s) -> {
            try (PreparedStatement ps = conn.prepareStatement("UPDATE executions SET last_heartbeat_at = clock_timestamp() - INTERVAL '5 seconds' WHERE id = ?")) {
                ps.setString(1, s.executionId());
                ps.executeUpdate();
            }
        });
        ExecutionEntity exec = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.DISPATCHED);
        assertThat(exec.getLastHeartbeatAt()).isNotNull();
    }
}
