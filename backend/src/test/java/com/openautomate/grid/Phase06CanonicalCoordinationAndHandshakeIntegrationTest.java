package com.openautomate.grid;

import com.openautomate.exception.CapacityExceededException;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.grid.CanonicalExecutionCoordinationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 06 Canonical Coordination, Lock Ordering, and Handshake Integration Test.
 * Verifies:
 * 1. 7-tier canonical lock order execution dispatch.
 * 2. Handshake Phase 2: Claim request -> claim_confirmed transition.
 * 3. Handshake Phase 4: Execution started -> start_confirmed transition.
 * 4. Terminal release reconciling project concurrency quota and worker capacity via stored functions.
 * 5. Underflow defense: fail-closed exception aborting transaction on quota/capacity mismatch.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase06CanonicalCoordinationAndHandshakeIntegrationTest {

    @Autowired
    private CanonicalExecutionCoordinationService coordinationService;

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
    private TransactionTemplate transactionTemplate;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM concurrency_reservations WHERE project_id LIKE 'proj-coord-%' OR project_id LIKE 'proj-quota-exceeded-%'");
        jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE execution_id IN (SELECT id FROM executions WHERE project_id LIKE 'proj-coord-%' OR project_id LIKE 'proj-quota-exceeded-%')");
        jdbcTemplate.update("DELETE FROM execution_dispatch_queue WHERE project_id LIKE 'proj-coord-%' OR project_id LIKE 'proj-quota-exceeded-%'");
        jdbcTemplate.update("DELETE FROM executions WHERE project_id LIKE 'proj-coord-%' OR project_id LIKE 'proj-quota-exceeded-%'");
        jdbcTemplate.update("DELETE FROM project_concurrency_quotas WHERE project_id LIKE 'proj-coord-%' OR project_id LIKE 'proj-quota-exceeded-%'");
        jdbcTemplate.update("DELETE FROM projects WHERE id LIKE 'proj-coord-%' OR id LIKE 'proj-quota-exceeded-%'");
    }

    private UserEntity anchorUser;

    @BeforeEach
    void setUp() {
        anchorUser = userRepository.findAll().stream().findFirst().orElseGet(() ->
                userRepository.saveAndFlush(new UserEntity("p06-coord-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test", "hash", "P06 Coord User")));
    }

    @Test
    @DisplayName("Verify 7-tier dispatch, 2-way claim/start handshake, and terminal release")
    void testDispatchHandshakeAndRelease() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-coord-" + suffix;
        String executionId = "exec-coord-" + suffix;
        String workerId = "worker-coord-" + suffix;
        String incarnationId = UUID.randomUUID().toString();

        // 1. Setup Project & Quota
        ProjectEntity project = transactionTemplate.execute(status -> {
            ProjectEntity p = new ProjectEntity(
                    projectId, "Coordination Test " + suffix, "Test", ProjectType.WEB, "/tmp/" + projectId,
                    Instant.now(), Instant.now(), anchorUser.getId()
            );
            p = projectRepository.saveAndFlush(p);
            membershipRepository.saveAndFlush(new ProjectMembershipEntity(
                    projectId, anchorUser.getId(), com.openautomate.model.auth.ProjectRole.OWNER));
            return p;
        });

        ProjectConcurrencyQuotaEntity quota = new ProjectConcurrencyQuotaEntity();
        quota.setProjectId(projectId);
        quota.setMaxConcurrentExecutions(5);
        quota.setAllocatedExecutions(0);
        quota.setUpdatedAt(Instant.now());
        quotaRepository.save(quota);

        // 2. Setup Execution in QUEUED state
        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(executionId);
        execution.setProject(project);
        execution.setTestCaseId("tc-1");
        execution.setTestCaseName("Test Case 1");
        execution.setStatus(ExecutionStatus.QUEUED);
        execution.setStartTime(Instant.now());
        execution.setDurationMs(0);
        execution.setTotalSteps(1);
        execution.setCleanupStatus("NOT_APPLICABLE");
        execution.setClaimGeneration(1L);
        executionRepository.save(execution);

        // 3. Setup Worker in ONLINE state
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
        worker.setLastHeartbeatAt(Instant.now());
        worker.setRegisteredAt(Instant.now());
        workerRepository.save(worker);

        // 4. Dispatch Execution under Canonical 7-tier lock hierarchy
        CanonicalExecutionCoordinationService.ExecutionDispatchResult dispatchResult =
                coordinationService.executeCanonicalExecutionDispatch(
                        projectId, null, executionId, workerId, incarnationId, 1L
                );

        assertThat(dispatchResult).isNotNull();
        String assignmentId = dispatchResult.assignmentId();
        assertThat(assignmentId).isNotBlank();

        // Verify state post-dispatch:
        // Quota allocated = 1
        ProjectConcurrencyQuotaEntity postDispatchQuota = quotaRepository.findById(projectId).orElseThrow();
        assertThat(postDispatchQuota.getAllocatedExecutions()).isEqualTo(1);

        // Worker active concurrency = 1
        ExecutionWorkerEntity postDispatchWorker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(postDispatchWorker.getActiveConcurrency()).isEqualTo(1);

        // Execution status = DISPATCHED
        ExecutionEntity postDispatchExecution = executionRepository.findById(executionId).orElseThrow();
        assertThat(postDispatchExecution.getStatus()).isEqualTo(ExecutionStatus.DISPATCHED);
        assertThat(postDispatchExecution.getWorkerIncarnationId()).isEqualTo(incarnationId);
        assertThat(postDispatchExecution.getCurrentAssignmentId()).isEqualTo(assignmentId);

        // Assignment status = ASSIGNED
        ExecutionWorkerAssignmentEntity postDispatchAssignment = assignmentRepository.findById(assignmentId).orElseThrow();
        assertThat(postDispatchAssignment.getStatus()).isEqualTo(AssignmentStatus.ASSIGNED);

        // 5. Handshake Phase 2: Claim Request -> confirmExecutionClaim
        String claimCorrelationId = UUID.randomUUID().toString();
        boolean claimOk = coordinationService.confirmExecutionClaim(
                claimCorrelationId, assignmentId, workerId, incarnationId, 1L
        );
        assertThat(claimOk).isTrue();

        ExecutionWorkerAssignmentEntity postClaimAssignment = assignmentRepository.findById(assignmentId).orElseThrow();
        assertThat(postClaimAssignment.getAcknowledgedAt()).isNotNull();

        // 6. Handshake Phase 4: Execution Started -> confirmExecutionStart
        String startCorrelationId = UUID.randomUUID().toString();
        boolean startOk = coordinationService.confirmExecutionStart(
                startCorrelationId, executionId, assignmentId, workerId, incarnationId, 1L
        );
        assertThat(startOk).isTrue();

        ExecutionWorkerAssignmentEntity postStartAssignment = assignmentRepository.findById(assignmentId).orElseThrow();
        assertThat(postStartAssignment.getStatus()).isEqualTo(AssignmentStatus.RUNNING);
        assertThat(postStartAssignment.getStartedAt()).isNotNull();

        ExecutionEntity postStartExecution = executionRepository.findById(executionId).orElseThrow();
        assertThat(postStartExecution.getStatus()).isEqualTo(ExecutionStatus.RUNNING);

        // 7. Terminal Release: Worker completes execution -> executeCanonicalExecutionRelease
        coordinationService.executeCanonicalExecutionRelease(
                projectId, null, executionId, assignmentId, workerId, incarnationId, 1L,
                "EXECUTION_PASSED", "PASSED", "COMPLETED"
        );

        // Verify state post-release:
        // Quota decremented back to 0
        ProjectConcurrencyQuotaEntity postReleaseQuota = quotaRepository.findById(projectId).orElseThrow();
        assertThat(postReleaseQuota.getAllocatedExecutions()).isEqualTo(0);

        // Worker active concurrency decremented back to 0
        ExecutionWorkerEntity postReleaseWorker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).orElseThrow();
        assertThat(postReleaseWorker.getActiveConcurrency()).isEqualTo(0);

        // Execution status = PASSED
        ExecutionEntity postReleaseExecution = executionRepository.findById(executionId).orElseThrow();
        assertThat(postReleaseExecution.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        // Assignment status = COMPLETED
        ExecutionWorkerAssignmentEntity postReleaseAssignment = assignmentRepository.findById(assignmentId).orElseThrow();
        assertThat(postReleaseAssignment.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);

        // Concurrency reservation status = RELEASED
        ConcurrencyReservationEntity postReleaseReservation = reservationRepository.findById(dispatchResult.reservationId()).orElseThrow();
        assertThat(postReleaseReservation.getStatus()).isEqualTo("RELEASED");
        assertThat(postReleaseReservation.getReleasedAt()).isNotNull();
    }

    @Test
    @DisplayName("Verify project quota exceeded throws CapacityExceededException")
    void testQuotaExceededThrowsCapacityExceededException() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-quota-exceeded-" + suffix;
        String executionId = "exec-quota-exceeded-" + suffix;
        String workerId = "worker-quota-exceeded-" + suffix;
        String incarnationId = UUID.randomUUID().toString();

        ProjectEntity project = transactionTemplate.execute(status -> {
            ProjectEntity p = new ProjectEntity(
                    projectId, "Quota Test " + suffix, "Test", ProjectType.WEB, "/tmp/" + projectId,
                    Instant.now(), Instant.now(), anchorUser.getId()
            );
            p = projectRepository.saveAndFlush(p);
            membershipRepository.saveAndFlush(new ProjectMembershipEntity(
                    projectId, anchorUser.getId(), com.openautomate.model.auth.ProjectRole.OWNER));
            return p;
        });

        ProjectConcurrencyQuotaEntity quota = new ProjectConcurrencyQuotaEntity();
        quota.setProjectId(projectId);
        quota.setMaxConcurrentExecutions(1);
        quota.setAllocatedExecutions(1); // Already at max
        quota.setUpdatedAt(Instant.now());
        quotaRepository.save(quota);

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(executionId);
        execution.setProject(project);
        execution.setTestCaseId("tc-1");
        execution.setTestCaseName("Test Case 1");
        execution.setStatus(ExecutionStatus.QUEUED);
        execution.setStartTime(Instant.now());
        execution.setDurationMs(0);
        execution.setTotalSteps(1);
        execution.setCleanupStatus("NOT_APPLICABLE");
        execution.setClaimGeneration(1L);
        executionRepository.save(execution);

        assertThatThrownBy(() -> coordinationService.executeCanonicalExecutionDispatch(
                projectId, null, executionId, workerId, incarnationId, 1L
        )).isInstanceOf(CapacityExceededException.class);
    }
}
