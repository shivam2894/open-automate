package com.openautomate.grid;

import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.grid.CanonicalExecutionCoordinationService;
import com.openautomate.service.grid.GridCancellationWatchdogService;
import com.openautomate.service.grid.HostAgentClient;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Phase 06 Workstream C: Comprehensive Cancellation Watchdog & Host Agent Termination Integration Tests.
 * Tests all mandatory cancellation failure modes (§8.1, §10.1 Scenario 9).
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase06CancellationWatchdogIntegrationTest {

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
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private UserEntity anchorUser;

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM concurrency_reservations WHERE project_id LIKE 'proj-cancel-%'");
        jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE execution_id IN (SELECT id FROM executions WHERE project_id LIKE 'proj-cancel-%')");
        jdbcTemplate.update("DELETE FROM execution_dispatch_queue WHERE project_id LIKE 'proj-cancel-%'");
        jdbcTemplate.update("DELETE FROM executions WHERE project_id LIKE 'proj-cancel-%'");
        jdbcTemplate.update("DELETE FROM project_concurrency_quotas WHERE project_id LIKE 'proj-cancel-%'");
        jdbcTemplate.update("DELETE FROM projects WHERE id LIKE 'proj-cancel-%'");
    }

    @BeforeEach
    void setUp() {
        anchorUser = userRepository.findAll().stream().findFirst().orElseGet(() ->
                userRepository.saveAndFlush(new UserEntity("p06-cancel-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test", "hash", "P06 Cancel User")));
    }

    private record TestSetup(String projectId, String executionId, String assignmentId, String workerId, String incarnationId) {}

    private TestSetup createDispatchedExecution(String testName) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-cancel-" + suffix;
        String executionId = "exec-cancel-" + suffix;
        String workerId = "worker-cancel-" + suffix;
        String incarnationId = UUID.randomUUID().toString();

        ProjectEntity project = new TransactionTemplate(transactionManager).execute(status -> {
            ProjectEntity p = new ProjectEntity(
                    projectId, testName + " " + suffix, "Test", ProjectType.WEB, "/tmp/" + projectId,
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

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname("host-1");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("macOS");
        worker.setArchitecture("aarch64");
        worker.setStatus(com.openautomate.model.grid.WorkerStatus.ONLINE);
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(0);
        worker.setLastHeartbeatAt(Instant.now());
        worker.setRegisteredAt(Instant.now());
        workerRepository.save(worker);

        CanonicalExecutionCoordinationService.ExecutionDispatchResult dispatchResult =
                coordinationService.executeCanonicalExecutionDispatch(
                        projectId, null, executionId, workerId, incarnationId, 1L
                );

        coordinationService.confirmExecutionClaim(UUID.randomUUID().toString(), dispatchResult.assignmentId(), workerId, incarnationId, 1L);
        coordinationService.confirmExecutionStart(UUID.randomUUID().toString(), executionId, dispatchResult.assignmentId(), workerId, incarnationId, 1L);

        return new TestSetup(projectId, executionId, dispatchResult.assignmentId(), workerId, incarnationId);
    }

    @Test
    @DisplayName("Scenario 1: Successful graceful cancellation releases quota and capacity")
    void testSuccessfulGracefulCancellation() {
        TestSetup setup = createDispatchedExecution("Graceful Cancel");
        GridCancellationWatchdogService service = new GridCancellationWatchdogService(
                executionRepository, assignmentRepository, workerRepository, coordinationService, null, transactionManager
        );

        // 1. Request cancellation
        boolean reqOk = service.requestCancellation(setup.executionId(), "User abort");
        assertThat(reqOk).isTrue();

        ExecutionEntity postReq = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(postReq.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);

        // 2. Worker acknowledges cancellation gracefully
        boolean ackOk = service.acknowledgeWorkerCancellation(
                setup.executionId(), setup.assignmentId(), setup.workerId(), setup.incarnationId(), 1L
        );
        assertThat(ackOk).isTrue();

        // 3. Verify resource release
        ExecutionEntity postAck = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(postAck.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);

        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(setup.projectId()).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(0);

        ExecutionWorkerEntity worker = workerRepository.findByWorkerIdAndWorkerIncarnationId(setup.workerId(), setup.incarnationId()).orElseThrow();
        assertThat(worker.getActiveConcurrency()).isEqualTo(0);
    }

    @Test
    @DisplayName("Scenario 2: Stale worker cancellation acknowledgement from superseded generation is rejected")
    void testStaleCancellationAcknowledgementRejected() {
        TestSetup setup = createDispatchedExecution("Stale Cancel Ack");
        GridCancellationWatchdogService service = new GridCancellationWatchdogService(
                executionRepository, assignmentRepository, workerRepository, coordinationService, null, transactionManager
        );

        service.requestCancellation(setup.executionId(), "User abort");

        // Stale generation 999
        boolean ackOk = service.acknowledgeWorkerCancellation(
                setup.executionId(), setup.assignmentId(), setup.workerId(), setup.incarnationId(), 999L
        );
        assertThat(ackOk).isFalse();

        // Execution remains CANCEL_PENDING; capacity NOT released
        ExecutionEntity postAck = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(postAck.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);

        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(setup.projectId()).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario 3: Watchdog timeout with Host Agent termination verified dead releases resources safely")
    void testWatchdogTimeout_HostAgentTerminationSucceeds() {
        TestSetup setup = createDispatchedExecution("Watchdog Terminate Success");
        HostAgentClient hostAgent = mock(HostAgentClient.class);
        when(hostAgent.terminateWorkerProcess(setup.workerId(), setup.incarnationId())).thenReturn(true);
        when(hostAgent.isProcessAlive(setup.workerId(), setup.incarnationId())).thenReturn(false); // Verified dead!

        GridCancellationWatchdogService service = new GridCancellationWatchdogService(
                executionRepository, assignmentRepository, workerRepository, coordinationService, hostAgent, transactionManager
        );

        service.requestCancellation(setup.executionId(), "Watchdog test");

        GridCancellationWatchdogService.WatchdogEscalationResult result =
                service.handleCancellationTimeout(setup.executionId());

        assertThat(result).isEqualTo(GridCancellationWatchdogService.WatchdogEscalationResult.TERMINATION_VERIFIED_AND_RELEASED);

        // Worker fenced
        ExecutionWorkerEntity worker = workerRepository.findByWorkerIdAndWorkerIncarnationId(setup.workerId(), setup.incarnationId()).orElseThrow();
        assertThat(worker.isFenced()).isTrue();
        assertThat(worker.getActiveConcurrency()).isEqualTo(0);

        // Quota released
        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(setup.projectId()).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(0);

        // Execution status = ERROR with WORKER_CRASH_OR_TIMEOUT
        ExecutionEntity postTimeout = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(postTimeout.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(postTimeout.getFailureCategory()).isEqualTo("WORKER_CRASH_OR_TIMEOUT");
    }

    @Test
    @DisplayName("Scenario 4: Watchdog timeout when Host Agent reports process STILL ALIVE fails closed (capacity retained)")
    void testWatchdogTimeout_ProcessStillAlive_FailsClosed() {
        TestSetup setup = createDispatchedExecution("Watchdog Process Alive Fail Closed");
        HostAgentClient hostAgent = mock(HostAgentClient.class);
        when(hostAgent.terminateWorkerProcess(setup.workerId(), setup.incarnationId())).thenReturn(true);
        when(hostAgent.isProcessAlive(setup.workerId(), setup.incarnationId())).thenReturn(true); // Still running!

        GridCancellationWatchdogService service = new GridCancellationWatchdogService(
                executionRepository, assignmentRepository, workerRepository, coordinationService, hostAgent, transactionManager
        );

        service.requestCancellation(setup.executionId(), "Watchdog test");

        GridCancellationWatchdogService.WatchdogEscalationResult result =
                service.handleCancellationTimeout(setup.executionId());

        assertThat(result).isEqualTo(GridCancellationWatchdogService.WatchdogEscalationResult.PROCESS_STILL_ALIVE_FAIL_CLOSED);

        // FAIL CLOSED: Capacity and quota are NOT released while process might still be running!
        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(setup.projectId()).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(1);

        ExecutionWorkerEntity worker = workerRepository.findByWorkerIdAndWorkerIncarnationId(setup.workerId(), setup.incarnationId()).orElseThrow();
        assertThat(worker.isFenced()).isTrue(); // Fenced, but capacity not released
        assertThat(worker.getActiveConcurrency()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario 5: Watchdog timeout when Host Agent is unavailable fails closed")
    void testWatchdogTimeout_HostAgentUnavailable_FailsClosed() {
        TestSetup setup = createDispatchedExecution("Host Agent Unavailable");
        GridCancellationWatchdogService service = new GridCancellationWatchdogService(
                executionRepository, assignmentRepository, workerRepository, coordinationService, null, transactionManager // null host agent
        );

        service.requestCancellation(setup.executionId(), "Watchdog test");

        GridCancellationWatchdogService.WatchdogEscalationResult result =
                service.handleCancellationTimeout(setup.executionId());

        assertThat(result).isEqualTo(GridCancellationWatchdogService.WatchdogEscalationResult.HOST_AGENT_UNAVAILABLE_FAIL_CLOSED);

        // FAIL CLOSED: Quota and capacity retained
        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(setup.projectId()).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario 6: Duplicate cancellation requests are idempotent")
    void testDuplicateCancellationIsIdempotent() {
        TestSetup setup = createDispatchedExecution("Duplicate Cancel");
        GridCancellationWatchdogService service = new GridCancellationWatchdogService(
                executionRepository, assignmentRepository, workerRepository, coordinationService, null, transactionManager
        );

        boolean req1 = service.requestCancellation(setup.executionId(), "First request");
        boolean req2 = service.requestCancellation(setup.executionId(), "Duplicate request");

        assertThat(req1).isTrue();
        assertThat(req2).isTrue(); // Idempotent 200/202

        ExecutionEntity exec = executionRepository.findById(setup.executionId()).orElseThrow();
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.CANCEL_PENDING);
    }
}
