package com.openautomate.integration.cluster;

import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.UserEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MultiNodeExecutionLeaseAndFencingTest {

    private ClusterTestNode nodeA;
    private ClusterTestNode nodeB;

    private UserEntity testUser;
    private ProjectEntity testProject;

    @BeforeEach
    void setUp() throws Exception {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();

        nodeA = ClusterTestHarness.startNode("lease-node-A");
        nodeB = ClusterTestHarness.startNode("lease-node-B");

        // Seed shared user and project in PostgreSQL
        UserJpaRepository userRepo = nodeA.getBean(UserJpaRepository.class);
        ProjectJpaRepository projRepo = nodeA.getBean(ProjectJpaRepository.class);
        ProjectMembershipJpaRepository memberRepo = nodeA.getBean(ProjectMembershipJpaRepository.class);
        TransactionTemplate tx = nodeA.getTransactionTemplate();

        tx.execute(status -> {
            testUser = userRepo.findByEmailIgnoreCase("cluster-test@openautomate.local")
                    .orElseGet(() -> userRepo.save(new UserEntity("cluster-test@openautomate.local", "hashedpass", "Cluster User")));

            String projId = "proj-lease-" + UUID.randomUUID().toString().substring(0, 8);
            testProject = projRepo.save(new ProjectEntity(
                    projId,
                    "Cluster Lease Project " + projId,
                    "Cluster Lease Project Description",
                    ProjectType.WEB,
                    "/tmp/openautomate-test/" + projId,
                    Instant.now(),
                    Instant.now(),
                    testUser.getId()
            ));

            memberRepo.save(new ProjectMembershipEntity(projId, testUser.getId(), ProjectRole.OWNER));
            return null;
        });
    }

    @AfterEach
    void tearDown() {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
    }

    @Test
    @DisplayName("Scenario C: Atomic Lease Acquisition, Heartbeat Lease Renewal & Non-Owner Rejection")
    void testExecutionLeaseOwnershipAndHeartbeatRenewal() {
        ExecutionJpaRepository execRepoA = nodeA.getBean(ExecutionJpaRepository.class);
        ExecutionJpaRepository execRepoB = nodeB.getBean(ExecutionJpaRepository.class);
        TransactionTemplate txA = nodeA.getTransactionTemplate();
        TransactionTemplate txB = nodeB.getTransactionTemplate();

        String execId = "exec-c-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        // 1. Seed an active execution claimed by Node A with generation 1
        txA.execute(status -> {
            ExecutionEntity exec = new ExecutionEntity();
            exec.setId(execId);
            exec.setProject(testProject);
            exec.setTestCaseId("tc-c");
            exec.setTestCaseName("Test Case Scenario C");
            exec.setStatus(ExecutionStatus.RUNNING);
            exec.setStartTime(now);
            exec.setClaimedByWorker("lease-node-A:worker-1");
            exec.setClaimGeneration(1L);
            exec.setLastHeartbeatAt(now);
            exec.setClaimExpiresAt(now.plusSeconds(30));
            exec.setTotalSteps(5);
            exec.setDurationMs(0L);
            return execRepoA.save(exec);
        });

        // 2. Node A renews lease at generation 1 -> returns 1 row updated
        Instant renewalTime = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant newExpiry = renewalTime.plusSeconds(45);
        int rowsA = txA.execute(status -> execRepoA.updateHeartbeat(
                execId,
                1L,
                renewalTime,
                newExpiry,
                List.of(ExecutionStatus.RUNNING, ExecutionStatus.CANCEL_PENDING),
                Instant.now()
        ));
        assertThat(rowsA).isEqualTo(1);

        // Verify PostgreSQL updated state
        ExecutionEntity renewedEntity = execRepoB.findById(execId).orElseThrow();
        assertThat(renewedEntity.getClaimGeneration()).isEqualTo(1L);
        assertThat(renewedEntity.getClaimExpiresAt()).isEqualTo(newExpiry);

        // 3. Node B attempts unauthorized renewal with stale/wrong generation 99L -> returns 0 rows updated
        int rowsBWrongGen = txB.execute(status -> execRepoB.updateHeartbeat(
                execId,
                99L,
                Instant.now(),
                Instant.now().plusSeconds(60),
                List.of(ExecutionStatus.RUNNING, ExecutionStatus.CANCEL_PENDING),
                Instant.now()
        ));
        assertThat(rowsBWrongGen).isEqualTo(0);

        // 4. Policy A anti-resurrection: If claimExpiresAt < now (expired lease), renewal fails with 0 rows updated
        Instant pastExpiry = Instant.now().minusSeconds(10);
        txA.execute(status -> {
            ExecutionEntity e = execRepoA.findById(execId).orElseThrow();
            e.setClaimExpiresAt(pastExpiry);
            return execRepoA.save(e);
        });

        int rowsAExpired = txA.execute(status -> execRepoA.updateHeartbeat(
                execId,
                1L,
                Instant.now(),
                Instant.now().plusSeconds(30),
                List.of(ExecutionStatus.RUNNING, ExecutionStatus.CANCEL_PENDING),
                Instant.now() // current server time
        ));
        assertThat(rowsAExpired).isEqualTo(0);
    }

    @Test
    @DisplayName("Scenario D: Stale Worker Fencing at Commit Boundary (Execution & Suite)")
    void testStaleWorkerFencingAtCommitBoundary() {
        ExecutionJpaRepository execRepoA = nodeA.getBean(ExecutionJpaRepository.class);
        ExecutionJpaRepository execRepoB = nodeB.getBean(ExecutionJpaRepository.class);
        SuiteExecutionJpaRepository suiteRepoA = nodeA.getBean(SuiteExecutionJpaRepository.class);
        SuiteExecutionJpaRepository suiteRepoB = nodeB.getBean(SuiteExecutionJpaRepository.class);

        TransactionTemplate txA = nodeA.getTransactionTemplate();
        TransactionTemplate txB = nodeB.getTransactionTemplate();

        String execId = "exec-d-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        // 1. Node A owns execution with generation 1
        txA.execute(status -> {
            ExecutionEntity exec = new ExecutionEntity();
            exec.setId(execId);
            exec.setProject(testProject);
            exec.setTestCaseId("tc-d");
            exec.setTestCaseName("Test Case Scenario D");
            exec.setStatus(ExecutionStatus.RUNNING);
            exec.setStartTime(now);
            exec.setClaimedByWorker("lease-node-A:worker-1");
            exec.setClaimGeneration(1L);
            exec.setLastHeartbeatAt(now.minusSeconds(40));
            exec.setClaimExpiresAt(now.minusSeconds(10)); // Expired lease
            exec.setTotalSteps(5);
            exec.setDurationMs(0L);
            return execRepoA.save(exec);
        });

        // 2. Node B detects expired lease and recovers execution to ERROR at generation 2
        int recoveredRows = txB.execute(status -> execRepoB.recoverExpiredExecution(
                execId,
                List.of(ExecutionStatus.RUNNING, ExecutionStatus.CANCEL_PENDING),
                Instant.now(),
                ExecutionStatus.ERROR,
                "CLEANED_BY_NODE_B",
                Instant.now(),
                "Lease expired. Recovered by Node B."
        ));
        assertThat(recoveredRows).isEqualTo(1);

        // Verify Node B promoted generation to 2 and status to ERROR
        ExecutionEntity recovered = execRepoB.findById(execId).orElseThrow();
        assertThat(recovered.getClaimGeneration()).isEqualTo(2L);
        assertThat(recovered.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(recovered.getErrorMessage()).contains("Recovered by Node B");

        // 3. CRITICAL FENCING ASSERTION: Node A's stale worker attempts to finalize with generation 1
        // Expected: Database CAS rejects the update (0 rows updated), preventing stale write
        int staleCommitRows = txA.execute(status -> execRepoA.finalizeExecutionFenced(
                execId,
                1L, // Stale generation 1
                ExecutionStatus.RUNNING,
                ExecutionStatus.PASSED,
                "DONE",
                Instant.now(),
                1200L,
                null,
                null
        ));
        assertThat(staleCommitRows).isEqualTo(0);

        // Verify Node B's authoritative state in PostgreSQL was NOT overwritten or corrupted
        ExecutionEntity stateAfterStaleAttempt = execRepoB.findById(execId).orElseThrow();
        assertThat(stateAfterStaleAttempt.getClaimGeneration()).isEqualTo(2L);
        assertThat(stateAfterStaleAttempt.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(stateAfterStaleAttempt.getErrorMessage()).contains("Recovered by Node B");

        // --- SUB-SCENARIO: Suite Execution Fencing ---
        String suiteExecId = "sexec-d-" + UUID.randomUUID().toString().substring(0, 8);
        txA.execute(status -> {
            SuiteExecutionEntity suite = new SuiteExecutionEntity();
            suite.setId(suiteExecId);
            suite.setProject(testProject);
            suite.setSuiteId("suite-d");
            suite.setSuiteName("Test Suite D");
            suite.setStatus(SuiteExecutionStatus.RUNNING);
            suite.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            suite.setBrowserMode(SuiteBrowserMode.ISOLATED);
            suite.setParallelWorkers(1);
            suite.setTotalTestCases(1);
            suite.setTriggeredBy("SYSTEM");
            suite.setStartTime(now);
            suite.setClaimedByWorker("lease-node-A:suite-worker");
            suite.setClaimGeneration(1L);
            suite.setLastHeartbeatAt(now.minusSeconds(40));
            suite.setClaimExpiresAt(now.minusSeconds(10)); // Expired lease
            suite.setDurationMs(0L);
            return suiteRepoA.save(suite);
        });

        // Node B claims recovery on expired suite, advancing generation to 2
        int suiteClaimed = txB.execute(status -> suiteRepoB.claimExpiredSuiteExecution(
                suiteExecId,
                List.of(SuiteExecutionStatus.RUNNING, SuiteExecutionStatus.CANCEL_PENDING),
                1L,
                "lease-node-B:recovery-worker",
                Instant.now().plusSeconds(30),
                "RECONCILIATION_IN_PROGRESS",
                Instant.now()
        ));
        assertThat(suiteClaimed).isEqualTo(1);

        // Node A's stale suite worker attempts to finalize with generation 1
        int staleSuiteRows = txA.execute(status -> suiteRepoA.finalizeSuiteFenced(
                suiteExecId,
                1L, // Stale generation 1
                "lease-node-A:suite-worker",
                List.of(SuiteExecutionStatus.RUNNING, SuiteExecutionStatus.CANCEL_PENDING),
                SuiteExecutionStatus.PASSED,
                "FINISHED",
                null,
                null,
                5,
                0,
                0,
                Instant.now(),
                5000L,
                Instant.now()
        ));
        assertThat(staleSuiteRows).isEqualTo(0);

        // Node B successfully finalizes with generation 2
        int validRecoveryRows = txB.execute(status -> suiteRepoB.finalizeSuiteFenced(
                suiteExecId,
                2L, // Authoritative generation 2
                "lease-node-B:recovery-worker",
                List.of(SuiteExecutionStatus.RUNNING, SuiteExecutionStatus.CANCEL_PENDING),
                SuiteExecutionStatus.ERROR,
                "RECOVERED",
                "NODE_CRASH_OR_EXPIRED_LEASE",
                "Recovered by Node B",
                0,
                1,
                0,
                Instant.now(),
                1000L,
                Instant.now()
        ));
        assertThat(validRecoveryRows).isEqualTo(1);

        SuiteExecutionEntity finalSuite = suiteRepoB.findById(suiteExecId).orElseThrow();
        assertThat(finalSuite.getStatus()).isEqualTo(SuiteExecutionStatus.ERROR);
        assertThat(finalSuite.getClaimGeneration()).isEqualTo(2L);
        assertThat(finalSuite.getFailureSummary()).isEqualTo("Recovered by Node B");
    }
}
