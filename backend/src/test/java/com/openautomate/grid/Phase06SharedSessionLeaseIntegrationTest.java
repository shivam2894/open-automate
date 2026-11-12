package com.openautomate.grid;

import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.grid.WorkerSessionLeaseService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 06 Workstream G: Shared-Session Browser Context Affinity and Pre-Creation Lease Activation (§7, §7.1, §7.2).
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase06SharedSessionLeaseIntegrationTest {

    @Autowired
    private WorkerSessionLeaseService sessionLeaseService;

    @Autowired
    private WorkerSessionLeaseJpaRepository leaseRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private SuiteExecutionJpaRepository suiteExecutionRepository;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private final java.util.List<String> createdProjectIds = new java.util.concurrent.CopyOnWriteArrayList<>();

    private UserEntity anchorUser;

    @BeforeEach
    void setUp() {
        anchorUser = userRepository.findAll().stream().findFirst().orElseGet(() ->
                userRepository.saveAndFlush(new UserEntity("p06-lease-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test", "hash", "P06 Lease User")));
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        for (String id : createdProjectIds) {
            jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
            jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
            jdbcTemplate.update("DELETE FROM worker_session_leases WHERE project_id = ?", id);
            jdbcTemplate.update("DELETE FROM suite_test_case_executions WHERE project_id = ?", id);
            jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", id);
            jdbcTemplate.update("DELETE FROM suite_executions WHERE project_id = ?", id);
            jdbcTemplate.update("DELETE FROM projects WHERE id = ?", id);
        }
        createdProjectIds.clear();
    }

    private record SharedSessionTestContext(
            String projectId,
            String suiteExecutionId,
            String child1Id,
            String child2Id,
            String workerId,
            String workerIncarnationId
    ) {}

    private SharedSessionTestContext setupSuiteAndChildren(String testName) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String projectId = "proj-suite-" + suffix;
        createdProjectIds.add(projectId);
        String suiteExecutionId = "suite-exec-" + suffix;
        String child1Id = "child-1-" + suffix;
        String child2Id = "child-2-" + suffix;
        String workerId = "worker-suite-" + suffix;
        String incarnationId = UUID.randomUUID().toString();

        ProjectEntity project = new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            ProjectEntity p = new ProjectEntity(
                    projectId, testName + " " + suffix, "Test", ProjectType.WEB, "/tmp/" + projectId,
                    Instant.now(), Instant.now(), anchorUser.getId()
            );
            p = projectRepository.saveAndFlush(p);
            membershipRepository.saveAndFlush(new ProjectMembershipEntity(
                    projectId, anchorUser.getId(), com.openautomate.model.auth.ProjectRole.OWNER));
            return p;
        });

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

        SuiteExecutionEntity suite = new SuiteExecutionEntity();
        suite.setId(suiteExecutionId);
        suite.setProject(project);
        suite.setSuiteId("suite-1");
        suite.setSuiteName("Checkout Suite");
        suite.setStatus(SuiteExecutionStatus.RUNNING);
        suite.setFailurePolicy(com.openautomate.model.suite.FailurePolicy.CONTINUE_ON_FAILURE);
        suite.setBrowserMode(com.openautomate.model.suite.SuiteBrowserMode.SHARED_SESSION);
        suite.setParallelWorkers(1);
        suite.setStartTime(Instant.now());
        suite.setDurationMs(0L);
        suite.setTotalTestCases(2);
        suite.setPassedCount(0);
        suite.setFailedCount(0);
        suite.setNotRunCount(0);
        suite.setCurrentTestCaseIndex(0);
        suite.setCleanupStatus("NOT_APPLICABLE");
        suite.setClaimGeneration(1L);
        suite.setScreenshotOnFailure(true);
        suite.setScreenshotBeforeStep(false);
        suite.setScreenshotAfterStep(false);
        suite.setFullPageScreenshot(false);
        suite.setTraceMode(com.openautomate.model.execution.TraceRecordingMode.OFF);
        suite.setTriggeredBy("test-runner");
        suiteExecutionRepository.save(suite);

        ExecutionEntity child1 = new ExecutionEntity();
        child1.setId(child1Id);
        child1.setProject(project);
        child1.setSuiteExecutionId(suiteExecutionId);
        child1.setTestCaseId("tc-1");
        child1.setTestCaseName("Login Test");
        child1.setStatus(ExecutionStatus.RUNNING);
        child1.setStartTime(Instant.now());
        child1.setDurationMs(0);
        child1.setTotalSteps(1);
        child1.setCleanupStatus("NOT_APPLICABLE");
        executionRepository.save(child1);

        ExecutionEntity child2 = new ExecutionEntity();
        child2.setId(child2Id);
        child2.setProject(project);
        child2.setSuiteExecutionId(suiteExecutionId);
        child2.setTestCaseId("tc-2");
        child2.setTestCaseName("Checkout Test");
        child2.setStatus(ExecutionStatus.QUEUED);
        child2.setStartTime(Instant.now());
        child2.setDurationMs(0);
        child2.setTotalSteps(1);
        child2.setCleanupStatus("NOT_APPLICABLE");
        executionRepository.save(child2);

        return new SharedSessionTestContext(projectId, suiteExecutionId, child1Id, child2Id, workerId, incarnationId);
    }

    @Test
    @DisplayName("Pre-creation lease lifecycle: ACQUIRED before context creation, ACTIVE on context_ready, RELEASED upon suite completion")
    void testPreCreationLeaseLifecycle() {
        SharedSessionTestContext ctx = setupSuiteAndChildren("Lease Lifecycle");

        // 1. Acquire lease before context creation
        WorkerSessionLeaseEntity lease = sessionLeaseService.acquireSessionLease(
                ctx.projectId(), ctx.suiteExecutionId(), ctx.workerId(), ctx.workerIncarnationId(), "CHROMIUM"
        );
        assertThat(lease.getSessionId()).isNotBlank();
        assertThat(lease.getStatus()).isEqualTo("ACQUIRED");

        // 2. Worker initializes BrowserContext and emits context_ready -> activates lease
        boolean activated = sessionLeaseService.activateSessionLease(
                lease.getSessionId(), ctx.workerId(), ctx.workerIncarnationId()
        );
        assertThat(activated).isTrue();

        WorkerSessionLeaseEntity activeLease = leaseRepository.findById(lease.getSessionId()).orElseThrow();
        assertThat(activeLease.getStatus()).isEqualTo("ACTIVE");

        // 3. Duplicate context_ready is idempotent
        boolean duplicateActivated = sessionLeaseService.activateSessionLease(
                lease.getSessionId(), ctx.workerId(), ctx.workerIncarnationId()
        );
        assertThat(duplicateActivated).isTrue();

        // 4. Suite finishes -> release lease
        sessionLeaseService.releaseSessionLease(lease.getSessionId());
        WorkerSessionLeaseEntity releasedLease = leaseRepository.findById(lease.getSessionId()).orElseThrow();
        assertThat(releasedLease.getStatus()).isEqualTo("RELEASED");
        assertThat(releasedLease.getReleasedAt()).isNotNull();
    }

    @Test
    @DisplayName("Context loss handling: in-flight child becomes ERROR (SHARED_SESSION_CONTEXT_LOST), queued children CANCELLED, parent FAILED, zero reassignment")
    void testContextLossHandling() {
        SharedSessionTestContext ctx = setupSuiteAndChildren("Context Loss");

        WorkerSessionLeaseEntity lease = sessionLeaseService.acquireSessionLease(
                ctx.projectId(), ctx.suiteExecutionId(), ctx.workerId(), ctx.workerIncarnationId(), "CHROMIUM"
        );
        sessionLeaseService.activateSessionLease(lease.getSessionId(), ctx.workerId(), ctx.workerIncarnationId());

        // Pinned worker crashes while child1 is executing
        sessionLeaseService.handleContextLoss(lease.getSessionId(), ctx.child1Id());

        // 1. In-flight child1 marked ERROR with SHARED_SESSION_CONTEXT_LOST
        ExecutionEntity child1 = executionRepository.findById(ctx.child1Id()).orElseThrow();
        assertThat(child1.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(child1.getFailureCategory()).isEqualTo("SHARED_SESSION_CONTEXT_LOST");

        // 2. Queued child2 marked CANCELLED with SKIPPED_DUE_TO_CONTEXT_LOSS
        ExecutionEntity child2 = executionRepository.findById(ctx.child2Id()).orElseThrow();
        assertThat(child2.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(child2.getCleanupStatus()).isEqualTo("SKIPPED_DUE_TO_CONTEXT_LOSS");

        // 3. Parent suite marked FAILED
        SuiteExecutionEntity suite = suiteExecutionRepository.findById(ctx.suiteExecutionId()).orElseThrow();
        assertThat(suite.getStatus()).isEqualTo(SuiteExecutionStatus.FAILED);

        // 4. Lease marked EXPIRED
        WorkerSessionLeaseEntity expiredLease = leaseRepository.findById(lease.getSessionId()).orElseThrow();
        assertThat(expiredLease.getStatus()).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("Mismatched worker cannot activate session lease")
    void testMismatchedWorkerCannotActivateLease() {
        SharedSessionTestContext ctx = setupSuiteAndChildren("Mismatched Worker");

        WorkerSessionLeaseEntity lease = sessionLeaseService.acquireSessionLease(
                ctx.projectId(), ctx.suiteExecutionId(), ctx.workerId(), ctx.workerIncarnationId(), "CHROMIUM"
        );

        // Another worker attempts to activate this lease
        boolean activated = sessionLeaseService.activateSessionLease(
                lease.getSessionId(), "rogue-worker", UUID.randomUUID().toString()
        );
        assertThat(activated).isFalse();

        WorkerSessionLeaseEntity currentLease = leaseRepository.findById(lease.getSessionId()).orElseThrow();
        assertThat(currentLease.getStatus()).isEqualTo("ACQUIRED");
    }
}
