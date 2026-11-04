package com.openautomate.service.execution;

import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.suite.*;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.cluster.ClusterNodeRegistryService;
import com.openautomate.service.suite.SuiteExecutionHistoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 10C Acceptance Test Suite:
 * Verifies cluster-safe execution recovery, Policy A lease expiration, clock semantics,
 * startup sweep node isolation, 5-phase suite recovery, anti-resurrection guards, and fencing.
 */
@SpringBootTest
@ActiveProfiles("test")
public class ClusteredExecutionRecoveryServiceTest {

    @Autowired
    private ExecutionJpaRepository executionJpaRepository;

    @Autowired
    private SuiteExecutionJpaRepository suiteExecutionJpaRepository;

    @Autowired
    private SuiteTestCaseExecutionJpaRepository suiteTestCaseExecutionJpaRepository;

    @Autowired
    private ProjectJpaRepository projectJpaRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private ExecutionHeartbeatService heartbeatService;

    @Autowired
    private ExecutionRecoveryService recoveryService;

    @Autowired
    private ExecutionReportFilesystemService executionReportFilesystemService;

    @Autowired
    private SuiteExecutionHistoryService suiteExecutionHistoryService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private ProjectEntity testProject;
    private UserEntity testUser;

    @BeforeEach
    void setUp() {
        if (!userRepository.existsByEmailIgnoreCase("cluster-recovery-test@openautomate.local")) {
            testUser = userRepository.saveAndFlush(new UserEntity(
                    "cluster-recovery-test@openautomate.local", "hash", "Cluster Recovery User"
            ));
        } else {
            testUser = userRepository.findByEmailIgnoreCase("cluster-recovery-test@openautomate.local").get();
        }

        String projId = "clust-rec-" + UUID.randomUUID().toString().substring(0, 8);
        new TransactionTemplate(transactionManager).execute(status -> {
            testProject = projectJpaRepository.save(new ProjectEntity(
                    projId,
                    "Cluster Recovery Project " + projId,
                    "Description",
                    com.openautomate.model.ProjectType.WEB,
                    "/tmp/" + projId,
                    Instant.now(),
                    Instant.now(),
                    testUser.getId()
            ));
            membershipRepository.save(new ProjectMembershipEntity(
                    projId,
                    testUser.getId(),
                    com.openautomate.model.auth.ProjectRole.OWNER
            ));
            return null;
        });
    }

    @AfterEach
    void tearDown() {
        if (testProject != null) {
            String projId = testProject.getId();
            new TransactionTemplate(transactionManager).execute(status -> {
                jdbcTemplate.update("DELETE FROM suite_test_case_executions WHERE suite_execution_id IN (SELECT id FROM suite_executions WHERE project_id = ?)", projId);
                jdbcTemplate.update("DELETE FROM suite_executions WHERE project_id = ?", projId);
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
    @DisplayName("1. Startup Isolation: Node B booting does NOT touch active valid leases on Node A")
    void testStartupRecoverySweepNodeIsolation() {
        String execNodeAId = "exec-nodeA-" + UUID.randomUUID().toString().substring(0, 8);
        String suiteNodeAId = "sexec-nodeA-" + UUID.randomUUID().toString().substring(0, 8);
        String execNodeBOldId = "exec-nodeB-old-" + UUID.randomUUID().toString().substring(0, 8);
        String execExpiredGlobalId = "exec-expired-global-" + UUID.randomUUID().toString().substring(0, 8);

        Instant now = Instant.now();

        new TransactionTemplate(transactionManager).execute(status -> {
            // Node A active execution with unexpired lease (valid for 5 more minutes)
            ExecutionEntity execA = new ExecutionEntity();
            execA.setId(execNodeAId);
            execA.setProject(testProject);
            execA.setTestCaseId("tc-nodeA");
            execA.setTestCaseName("Node A Test");
            execA.setStatus(ExecutionStatus.RUNNING);
            execA.setStartTime(now);
            execA.setClaimGeneration(1L);
            execA.setClaimedByWorker("node-A:inc-A1:thread-1");
            execA.setClaimExpiresAt(now.plusSeconds(300));
            executionJpaRepository.save(execA);

            // Node A active suite with unexpired lease
            SuiteExecutionEntity suiteA = new SuiteExecutionEntity();
            suiteA.setId(suiteNodeAId);
            suiteA.setProject(testProject);
            suiteA.setSuiteId("suite-nodeA");
            suiteA.setSuiteName("Node A Suite");
            suiteA.setStatus(SuiteExecutionStatus.RUNNING);
            suiteA.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            suiteA.setBrowserMode(SuiteBrowserMode.ISOLATED);
            suiteA.setParallelWorkers(1);
            suiteA.setStartTime(now);
            suiteA.setDurationMs(0);
            suiteA.setTotalTestCases(1);
            suiteA.setClaimGeneration(1L);
            suiteA.setClaimedByWorker("node-A:inc-A1:suite-coordinator");
            suiteA.setClaimExpiresAt(now.plusSeconds(300));
            suiteExecutionJpaRepository.save(suiteA);

            // Node B prior incarnation execution (left by Node B crash)
            ExecutionEntity execBOld = new ExecutionEntity();
            execBOld.setId(execNodeBOldId);
            execBOld.setProject(testProject);
            execBOld.setTestCaseId("tc-nodeB-old");
            execBOld.setTestCaseName("Node B Old Test");
            execBOld.setStatus(ExecutionStatus.RUNNING);
            execBOld.setStartTime(now.minusSeconds(60));
            execBOld.setClaimGeneration(1L);
            execBOld.setClaimedByWorker("node-B:inc-B-prior:thread-1");
            execBOld.setClaimExpiresAt(now.plusSeconds(240)); // lease technically unexpired but belongs to old incarnation of booting node!
            executionJpaRepository.save(execBOld);

            // Node C globally expired execution (lease expired 100s ago)
            ExecutionEntity execExpired = new ExecutionEntity();
            execExpired.setId(execExpiredGlobalId);
            execExpired.setProject(testProject);
            execExpired.setTestCaseId("tc-expired");
            execExpired.setTestCaseName("Expired Test");
            execExpired.setStatus(ExecutionStatus.RUNNING);
            execExpired.setStartTime(now.minusSeconds(400));
            execExpired.setClaimGeneration(1L);
            execExpired.setClaimedByWorker("node-C:inc-C1:thread-1");
            execExpired.setClaimExpiresAt(now.minusSeconds(100)); // expired!
            executionJpaRepository.save(execExpired);

            return null;
        });

        // Simulate Node B booting up with fresh incarnation id "inc-B-new"
        ClusterNodeRegistryService nodeBRegistry = org.mockito.Mockito.mock(ClusterNodeRegistryService.class);
        org.mockito.Mockito.when(nodeBRegistry.getNodeId()).thenReturn("node-B");
        org.mockito.Mockito.when(nodeBRegistry.getIncarnationId()).thenReturn("inc-B-new");

        ExecutionRecoveryService nodeBRecovery = new ExecutionRecoveryService(
                executionJpaRepository,
                suiteExecutionJpaRepository,
                suiteTestCaseExecutionJpaRepository,
                null,
                heartbeatService,
                nodeBRegistry
        );

        // Perform startup recovery on Node B
        Integer recovered = new TransactionTemplate(transactionManager).execute(status ->
                nodeBRecovery.recoverOrphanedOnStartup()
        );
        assertThat(recovered).isNotNull().isGreaterThanOrEqualTo(2);

        // Verify Node A executions were completely untouched
        ExecutionEntity execAResult = executionJpaRepository.findById(execNodeAId).orElseThrow();
        assertThat(execAResult.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
        assertThat(execAResult.getClaimGeneration()).isEqualTo(1L);

        SuiteExecutionEntity suiteAResult = suiteExecutionJpaRepository.findById(suiteNodeAId).orElseThrow();
        assertThat(suiteAResult.getStatus()).isEqualTo(SuiteExecutionStatus.RUNNING);
        assertThat(suiteAResult.getClaimGeneration()).isEqualTo(1L);

        // Verify Node B prior incarnation was recovered
        ExecutionEntity execBOldResult = executionJpaRepository.findById(execNodeBOldId).orElseThrow();
        assertThat(execBOldResult.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(execBOldResult.getCleanupStatus()).isEqualTo("UNCONFIRMED_TIMEOUT");
        assertThat(execBOldResult.getClaimGeneration()).isEqualTo(2L);

        // Verify Node C expired execution was recovered
        ExecutionEntity execExpiredResult = executionJpaRepository.findById(execExpiredGlobalId).orElseThrow();
        assertThat(execExpiredResult.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(execExpiredResult.getCleanupStatus()).isEqualTo("UNCONFIRMED_TIMEOUT");
        assertThat(execExpiredResult.getClaimGeneration()).isEqualTo(2L);
    }

    @Test
    @DisplayName("2. Policy A Lease Expiry: Expired lease triggers recovery to ERROR and advances generation")
    void testPolicyALeaseExpiryRecovery() {
        String execId = "exec-policyA-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        new TransactionTemplate(transactionManager).execute(status -> {
            ExecutionEntity entity = new ExecutionEntity();
            entity.setId(execId);
            entity.setProject(testProject);
            entity.setTestCaseId("tc-policyA");
            entity.setTestCaseName("Policy A Test");
            entity.setStatus(ExecutionStatus.RUNNING);
            entity.setStartTime(now.minusSeconds(350));
            entity.setClaimGeneration(1L);
            entity.setClaimedByWorker("node-1:inc-1:worker-1");
            entity.setClaimExpiresAt(now.minusSeconds(50)); // Expired 50 seconds ago
            executionJpaRepository.save(entity);
            return null;
        });

        int recovered = recoveryService.recoverExpiredExecutions();
        assertThat(recovered).isGreaterThanOrEqualTo(1);

        ExecutionEntity recoveredEntity = executionJpaRepository.findById(execId).orElseThrow();
        assertThat(recoveredEntity.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(recoveredEntity.getCleanupStatus()).isEqualTo("UNCONFIRMED_TIMEOUT");
        assertThat(recoveredEntity.getClaimGeneration()).isEqualTo(2L);
    }

    @Test
    @DisplayName("3. Anti-Resurrection Guard: Expired lease cannot be renewed by stale worker")
    void testAntiResurrectionLeaseRenewal() {
        String execId = "exec-antires-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        new TransactionTemplate(transactionManager).execute(status -> {
            ExecutionEntity entity = new ExecutionEntity();
            entity.setId(execId);
            entity.setProject(testProject);
            entity.setTestCaseId("tc-antires");
            entity.setTestCaseName("Anti Resurrection Test");
            entity.setStatus(ExecutionStatus.RUNNING);
            entity.setStartTime(now.minusSeconds(400));
            entity.setClaimGeneration(1L);
            entity.setClaimedByWorker("node-1:inc-1:worker-stale");
            entity.setClaimExpiresAt(now.minusSeconds(10)); // Expired!
            executionJpaRepository.save(entity);
            return null;
        });

        heartbeatService.register(execId, 1L, "node-1:inc-1:worker-stale");

        // Stale worker attempts to renew lease after it expired
        boolean renewed = heartbeatService.renewHeartbeat(execId);
        assertThat(renewed).isFalse();
        assertThat(heartbeatService.isFenced(execId)).isTrue();
        assertThat(heartbeatService.getActiveRegistrations()).doesNotContainKey(execId);
    }

    @Test
    @DisplayName("4. Cancellation Lease Renewal: Executions in CANCEL_PENDING successfully renew lease during cleanup")
    void testCancellationLeaseRenewal() {
        String execId = "exec-cancel-renew-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        new TransactionTemplate(transactionManager).execute(status -> {
            ExecutionEntity entity = new ExecutionEntity();
            entity.setId(execId);
            entity.setProject(testProject);
            entity.setTestCaseId("tc-cancel-renew");
            entity.setTestCaseName("Cancel Renew Test");
            entity.setStatus(ExecutionStatus.CANCEL_PENDING);
            entity.setCancellationRequestedAt(now.minusSeconds(5));
            entity.setStartTime(now.minusSeconds(100));
            entity.setClaimGeneration(1L);
            entity.setClaimedByWorker("node-1:inc-1:worker-cleaning");
            entity.setClaimExpiresAt(now.plusSeconds(60)); // Active unexpired lease
            executionJpaRepository.save(entity);
            return null;
        });

        heartbeatService.register(execId, 1L, "node-1:inc-1:worker-cleaning");

        // Worker performing cleanup in CANCEL_PENDING status must successfully renew lease
        boolean renewed = heartbeatService.renewHeartbeat(execId);
        assertThat(renewed).isTrue();
        assertThat(heartbeatService.isFenced(execId)).isFalse();

        ExecutionEntity updated = executionJpaRepository.findById(execId).orElseThrow();
        assertThat(updated.getClaimExpiresAt()).isAfter(now.plusSeconds(250));
    }

    @Test
    @DisplayName("5. Complete 5-Phase Suite Recovery: Claims suite, drains children, recomputes counters, marks ERROR")
    void testFivePhaseSuiteRecoveryAndChildDrain() {
        String suiteId = "sexec-recovery-" + UUID.randomUUID().toString().substring(0, 8);
        String child1Id = "exec-child1-" + UUID.randomUUID().toString().substring(0, 8);
        String child2Id = "exec-child2-" + UUID.randomUUID().toString().substring(0, 8);

        Instant now = Instant.now();

        new TransactionTemplate(transactionManager).execute(status -> {
            // Parent Suite Execution with expired lease
            SuiteExecutionEntity suite = new SuiteExecutionEntity();
            suite.setId(suiteId);
            suite.setProject(testProject);
            suite.setSuiteId("suite-test");
            suite.setSuiteName("5-Phase Recovery Suite");
            suite.setStatus(SuiteExecutionStatus.RUNNING);
            suite.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            suite.setBrowserMode(SuiteBrowserMode.ISOLATED);
            suite.setParallelWorkers(1);
            suite.setStartTime(now.minusSeconds(200));
            suite.setDurationMs(0);
            suite.setTotalTestCases(3);
            suite.setPassedCount(0);
            suite.setFailedCount(0);
            suite.setNotRunCount(0);
            suite.setClaimGeneration(1L);
            suite.setClaimedByWorker("node-dead:inc-dead:suite-coordinator");
            suite.setClaimExpiresAt(now.minusSeconds(30)); // Expired!
            suite = suiteExecutionJpaRepository.save(suite);

            // Child 1: already PASSED before crash
            ExecutionEntity child1 = new ExecutionEntity();
            child1.setId(child1Id);
            child1.setProject(testProject);
            child1.setTestCaseId("tc-1");
            child1.setTestCaseName("Child 1 Passed");
            child1.setStatus(ExecutionStatus.PASSED);
            child1.setStartTime(now.minusSeconds(190));
            child1.setEndTime(now.minusSeconds(150));
            child1.setDurationMs(40000);
            child1.setClaimGeneration(1L);
            executionJpaRepository.save(child1);

            // Child 2: was RUNNING and its lease expired
            ExecutionEntity child2 = new ExecutionEntity();
            child2.setId(child2Id);
            child2.setProject(testProject);
            child2.setTestCaseId("tc-2");
            child2.setTestCaseName("Child 2 Abandoned");
            child2.setStatus(ExecutionStatus.RUNNING);
            child2.setStartTime(now.minusSeconds(140));
            child2.setDurationMs(0);
            child2.setClaimGeneration(1L);
            child2.setClaimExpiresAt(now.minusSeconds(20)); // Child lease expired!
            executionJpaRepository.save(child2);

            // Suite test case summaries
            SuiteTestCaseExecutionEntity sum1 = new SuiteTestCaseExecutionEntity();
            sum1.setId(UUID.randomUUID().toString());
            sum1.setSuiteExecution(suite);
            sum1.setRunOrder(1);
            sum1.setTestCaseId("tc-1");
            sum1.setTestCaseName("Child 1");
            sum1.setExecutionId(child1Id);
            sum1.setStatus(TestCaseExecutionSummaryStatus.RUNNING); // was still recorded as RUNNING in suite
            suiteTestCaseExecutionJpaRepository.save(sum1);

            SuiteTestCaseExecutionEntity sum2 = new SuiteTestCaseExecutionEntity();
            sum2.setId(UUID.randomUUID().toString());
            sum2.setSuiteExecution(suite);
            sum2.setRunOrder(2);
            sum2.setTestCaseId("tc-2");
            sum2.setTestCaseName("Child 2");
            sum2.setExecutionId(child2Id);
            sum2.setStatus(TestCaseExecutionSummaryStatus.RUNNING);
            suiteTestCaseExecutionJpaRepository.save(sum2);

            SuiteTestCaseExecutionEntity sum3 = new SuiteTestCaseExecutionEntity();
            sum3.setId(UUID.randomUUID().toString());
            sum3.setSuiteExecution(suite);
            sum3.setRunOrder(3);
            sum3.setTestCaseId("tc-3");
            sum3.setTestCaseName("Child 3");
            sum3.setExecutionId(null);
            sum3.setStatus(TestCaseExecutionSummaryStatus.QUEUED); // unstarted
            suiteTestCaseExecutionJpaRepository.save(sum3);

            return null;
        });

        // Trigger 5-Phase Suite Recovery
        int recoveredSuites = recoveryService.recoverExpiredSuiteExecutions();
        assertThat(recoveredSuites).isEqualTo(1);

        // Verify Parent Suite Entity State
        SuiteExecutionEntity finalizedSuite = suiteExecutionJpaRepository.findById(suiteId).orElseThrow();
        assertThat(finalizedSuite.getStatus()).isEqualTo(SuiteExecutionStatus.ERROR);
        assertThat(finalizedSuite.getCleanupStatus()).isEqualTo("COMPLETED");
        assertThat(finalizedSuite.getClaimGeneration()).isEqualTo(2L);
        assertThat(finalizedSuite.getStopReason()).contains("lease expired");

        // Verify Reconciled Progress Counters (1 PASSED, 0 FAILED, 2 NOT_RUN/ABORTED)
        assertThat(finalizedSuite.getPassedCount()).isEqualTo(1);
        assertThat(finalizedSuite.getFailedCount()).isEqualTo(0);
        assertThat(finalizedSuite.getNotRunCount()).isEqualTo(2);

        // Verify Child 1 outcome preserved as PASSED
        ExecutionEntity child1Final = executionJpaRepository.findById(child1Id).orElseThrow();
        assertThat(child1Final.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        // Verify Child 2 was drained and recovered to ERROR
        ExecutionEntity child2Final = executionJpaRepository.findById(child2Id).orElseThrow();
        assertThat(child2Final.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(child2Final.getCleanupStatus()).isEqualTo("UNCONFIRMED_TIMEOUT");

        // Verify Child Summary Synchronizations
        List<SuiteTestCaseExecutionEntity> summaries = suiteTestCaseExecutionJpaRepository.findBySuiteExecutionIdOrderByRunOrderAsc(suiteId);
        assertThat(summaries).hasSize(3);
        assertThat(summaries.get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
        assertThat(summaries.get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.ERROR);
        assertThat(summaries.get(2).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.NOT_RUN);
    }

    @Test
    @DisplayName("6. Stale Worker Fencing: Superseded suite coordinator is rejected upon report write")
    void testStaleSuiteCoordinatorWriteFenced() {
        String suiteId = "sexec-fenced-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        new TransactionTemplate(transactionManager).execute(status -> {
            SuiteExecutionEntity suite = new SuiteExecutionEntity();
            suite.setId(suiteId);
            suite.setProject(testProject);
            suite.setSuiteId("suite-fenced");
            suite.setSuiteName("Fenced Suite");
            suite.setStatus(SuiteExecutionStatus.RUNNING);
            suite.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            suite.setBrowserMode(SuiteBrowserMode.ISOLATED);
            suite.setParallelWorkers(1);
            suite.setStartTime(now);
            suite.setDurationMs(0);
            suite.setTotalTestCases(1);
            // Current database row has advanced to generation 2 (e.g. by recovery sweeper)
            suite.setClaimGeneration(2L);
            suite.setClaimedByWorker("node-new:inc-new:recovery");
            suiteExecutionJpaRepository.save(suite);
            return null;
        });

        // Stale coordinator holding generation 1 attempts to commit report
        SuiteExecutionResult staleResult = new SuiteExecutionResult(
                suiteId,
                testProject.getId(),
                "suite-fenced",
                "Fenced Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                1
        );
        staleResult.setClaimGeneration(1L); // Stale generation!
        staleResult.setStatus(SuiteExecutionStatus.PASSED);

        assertThatThrownBy(() -> suiteExecutionHistoryService.saveExecutionReport(
                java.nio.file.Path.of(testProject.getFilesystemPath()), staleResult
        )).isInstanceOf(StaleWorkerFencedException.class)
                .hasMessageContaining("is fenced out by generation 2");
    }

    @Test
    @DisplayName("7. Concurrency Race: Multiple recovery sweepers atomically compete; exactly one wins")
    void testMultipleRecoverySweepersRace() throws Exception {
        String suiteId = "sexec-race-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        new TransactionTemplate(transactionManager).execute(status -> {
            SuiteExecutionEntity suite = new SuiteExecutionEntity();
            suite.setId(suiteId);
            suite.setProject(testProject);
            suite.setSuiteId("suite-race");
            suite.setSuiteName("Race Suite");
            suite.setStatus(SuiteExecutionStatus.RUNNING);
            suite.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            suite.setBrowserMode(SuiteBrowserMode.ISOLATED);
            suite.setParallelWorkers(1);
            suite.setStartTime(now.minusSeconds(100));
            suite.setDurationMs(0);
            suite.setTotalTestCases(1);
            suite.setClaimGeneration(1L);
            suite.setClaimedByWorker("node-dead:inc-dead:worker-1");
            suite.setClaimExpiresAt(now.minusSeconds(10)); // Expired!
            suiteExecutionJpaRepository.save(suite);
            return null;
        });

        int threadCount = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CyclicBarrier barrier = new CyclicBarrier(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        List<Future<?>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            final int sweeperIdx = i;
            futures.add(executor.submit(() -> {
                try {
                    barrier.await();
                    new TransactionTemplate(transactionManager).execute(status -> {
                        int claimed = suiteExecutionJpaRepository.claimExpiredSuiteExecution(
                                suiteId,
                                List.of(SuiteExecutionStatus.RUNNING, SuiteExecutionStatus.CANCEL_PENDING),
                                1L, // expected generation
                                "recovery-sweeper-" + sweeperIdx,
                                Instant.now().plusSeconds(60),
                                "RECONCILIATION_IN_PROGRESS",
                                Instant.now()
                        );
                        if (claimed == 1) {
                            successCount.incrementAndGet();
                        } else {
                            failureCount.incrementAndGet();
                        }
                        return null;
                    });
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }));
        }

        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        // Exactly one sweeper won the CAS race, and other 3 received 0 rows
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(failureCount.get()).isEqualTo(threadCount - 1);

        SuiteExecutionEntity claimedEntity = suiteExecutionJpaRepository.findById(suiteId).orElseThrow();
        assertThat(claimedEntity.getClaimGeneration()).isEqualTo(2L);
        assertThat(claimedEntity.getCleanupStatus()).isEqualTo("RECONCILIATION_IN_PROGRESS");
    }
}
