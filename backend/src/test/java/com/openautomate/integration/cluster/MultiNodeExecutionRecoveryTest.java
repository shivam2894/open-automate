package com.openautomate.integration.cluster;

import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.TestCaseExecutionSummaryStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.SuiteTestCaseExecutionJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.SuiteTestCaseExecutionEntity;
import com.openautomate.repository.entity.UserEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MultiNodeExecutionRecoveryTest {

    private ClusterTestNode nodeA;
    private ClusterTestNode nodeB;

    private UserEntity testUser;
    private ProjectEntity testProject;

    @BeforeEach
    void setUp() throws Exception {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();

        nodeA = ClusterTestHarness.startNode("rec-node-A");
        nodeB = ClusterTestHarness.startNode("rec-node-B");

        UserJpaRepository userRepo = nodeA.getBean(UserJpaRepository.class);
        ProjectJpaRepository projRepo = nodeA.getBean(ProjectJpaRepository.class);
        ProjectMembershipJpaRepository memberRepo = nodeA.getBean(ProjectMembershipJpaRepository.class);
        TransactionTemplate tx = nodeA.getTransactionTemplate();

        tx.execute(status -> {
            testUser = userRepo.findByEmailIgnoreCase("recovery-node-test@openautomate.local")
                    .orElseGet(() -> userRepo.save(new UserEntity("recovery-node-test@openautomate.local", "hashedpass", "Recovery User")));

            String projId = "proj-rec-" + UUID.randomUUID().toString().substring(0, 8);
            testProject = projRepo.save(new ProjectEntity(
                    projId,
                    "Cluster Recovery Project " + projId,
                    "Cluster Recovery Project Description",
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
    @DisplayName("Scenario E: Node Crash & 5-Phase Suite Execution Recovery with Preservation of Completed Work")
    void testNodeCrashAndSuiteExecutionRecovery() {
        SuiteExecutionJpaRepository suiteRepoA = nodeA.getBean(SuiteExecutionJpaRepository.class);
        ExecutionJpaRepository execRepoA = nodeA.getBean(ExecutionJpaRepository.class);
        SuiteTestCaseExecutionJpaRepository suiteCaseRepoA = nodeA.getBean(SuiteTestCaseExecutionJpaRepository.class);

        SuiteExecutionJpaRepository suiteRepoB = nodeB.getBean(SuiteExecutionJpaRepository.class);
        ExecutionJpaRepository execRepoB = nodeB.getBean(ExecutionJpaRepository.class);
        SuiteTestCaseExecutionJpaRepository suiteCaseRepoB = nodeB.getBean(SuiteTestCaseExecutionJpaRepository.class);

        TransactionTemplate txA = nodeA.getTransactionTemplate();
        TransactionTemplate txB = nodeB.getTransactionTemplate();

        String suiteId = "sexec-rec-" + UUID.randomUUID().toString().substring(0, 8);
        String child1Id = "child1-" + UUID.randomUUID().toString().substring(0, 8);
        String child2Id = "child2-" + UUID.randomUUID().toString().substring(0, 8);
        Instant now = Instant.now();

        // 1. Assign composite suite execution work to Node A
        txA.execute(status -> {
            SuiteExecutionEntity suite = new SuiteExecutionEntity();
            suite.setId(suiteId);
            suite.setProject(testProject);
            suite.setSuiteId("suite-rec");
            suite.setSuiteName("Multi-Node Recovery Suite");
            suite.setStatus(SuiteExecutionStatus.RUNNING);
            suite.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            suite.setBrowserMode(SuiteBrowserMode.ISOLATED);
            suite.setParallelWorkers(1);
            suite.setStartTime(now.minusSeconds(120));
            suite.setDurationMs(0L);
            suite.setTotalTestCases(3);
            suite.setPassedCount(0);
            suite.setFailedCount(0);
            suite.setNotRunCount(0);
            suite.setClaimGeneration(1L);
            suite.setClaimedByWorker("rec-node-A:worker-suite");
            suite.setClaimExpiresAt(now.minusSeconds(15)); // Expired lease
            suiteRepoA.save(suite);

            // Child 1: Completed and PASSED on Node A before crash
            ExecutionEntity child1 = new ExecutionEntity();
            child1.setId(child1Id);
            child1.setProject(testProject);
            child1.setTestCaseId("tc-1");
            child1.setTestCaseName("Child 1 Passed");
            child1.setStatus(ExecutionStatus.PASSED);
            child1.setStartTime(now.minusSeconds(110));
            child1.setEndTime(now.minusSeconds(70));
            child1.setDurationMs(40000L);
            child1.setTotalSteps(4);
            child1.setClaimGeneration(1L);
            execRepoA.save(child1);

            // Child 2: Was RUNNING on Node A when crash occurred
            ExecutionEntity child2 = new ExecutionEntity();
            child2.setId(child2Id);
            child2.setProject(testProject);
            child2.setTestCaseId("tc-2");
            child2.setTestCaseName("Child 2 Crashed");
            child2.setStatus(ExecutionStatus.RUNNING);
            child2.setStartTime(now.minusSeconds(60));
            child2.setDurationMs(0L);
            child2.setTotalSteps(5);
            child2.setClaimGeneration(1L);
            child2.setClaimExpiresAt(now.minusSeconds(10)); // Child lease expired
            execRepoA.save(child2);

            // Child Summary Entities
            SuiteTestCaseExecutionEntity sum1 = new SuiteTestCaseExecutionEntity();
            sum1.setId(UUID.randomUUID().toString());
            sum1.setSuiteExecution(suite);
            sum1.setRunOrder(1);
            sum1.setTestCaseId("tc-1");
            sum1.setTestCaseName("Child 1");
            sum1.setExecutionId(child1Id);
            sum1.setStatus(TestCaseExecutionSummaryStatus.RUNNING); // coordinator had not updated summary before crashing
            suiteCaseRepoA.save(sum1);

            SuiteTestCaseExecutionEntity sum2 = new SuiteTestCaseExecutionEntity();
            sum2.setId(UUID.randomUUID().toString());
            sum2.setSuiteExecution(suite);
            sum2.setRunOrder(2);
            sum2.setTestCaseId("tc-2");
            sum2.setTestCaseName("Child 2");
            sum2.setExecutionId(child2Id);
            sum2.setStatus(TestCaseExecutionSummaryStatus.RUNNING);
            suiteCaseRepoA.save(sum2);

            SuiteTestCaseExecutionEntity sum3 = new SuiteTestCaseExecutionEntity();
            sum3.setId(UUID.randomUUID().toString());
            sum3.setSuiteExecution(suite);
            sum3.setRunOrder(3);
            sum3.setTestCaseId("tc-3");
            sum3.setTestCaseName("Child 3");
            sum3.setExecutionId(null);
            sum3.setStatus(TestCaseExecutionSummaryStatus.QUEUED); // unstarted
            suiteCaseRepoA.save(sum3);

            return null;
        });

        // 2. Abruptly terminate Node A (bypassing Spring @PreDestroy)
        nodeA.simulateAbruptCrash();
        ClusterTestHarness.unregisterNode(nodeA);

        // 3. Node B detects expired lease and performs 5-phase suite recovery
        int recoveredCount = nodeB.getRecoveryService().recoverExpiredSuiteExecutions();
        assertThat(recoveredCount).isEqualTo(1);

        // 4. Verify Final State in PostgreSQL via Node B
        SuiteExecutionEntity finalSuite = suiteRepoB.findById(suiteId).orElseThrow();
        assertThat(finalSuite.getStatus()).isEqualTo(SuiteExecutionStatus.ERROR);
        assertThat(finalSuite.getCleanupStatus()).isEqualTo("COMPLETED");
        assertThat(finalSuite.getClaimGeneration()).isEqualTo(2L);
        assertThat(finalSuite.getStopReason()).contains("lease expired");

        // Rollup progress: 1 PASSED, 0 FAILED, 2 NOT_RUN
        assertThat(finalSuite.getPassedCount()).isEqualTo(1);
        assertThat(finalSuite.getFailedCount()).isEqualTo(0);
        assertThat(finalSuite.getNotRunCount()).isEqualTo(2);

        // Child 1: PASSED outcome preserved
        ExecutionEntity child1Final = execRepoB.findById(child1Id).orElseThrow();
        assertThat(child1Final.getStatus()).isEqualTo(ExecutionStatus.PASSED);

        // Child 2: Recovered from crashed RUNNING to ERROR
        ExecutionEntity child2Final = execRepoB.findById(child2Id).orElseThrow();
        assertThat(child2Final.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(child2Final.getCleanupStatus()).isEqualTo("UNCONFIRMED_TIMEOUT");

        // Summary records synchronized
        List<SuiteTestCaseExecutionEntity> summaries = suiteCaseRepoB.findBySuiteExecutionIdOrderByRunOrderAsc(suiteId);
        assertThat(summaries).hasSize(3);
        assertThat(summaries.get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
        assertThat(summaries.get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.ERROR);
        assertThat(summaries.get(2).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.NOT_RUN);

        // 5. Idempotency Check: Running recovery again on Node B produces 0 recovered items
        int secondPass = nodeB.getRecoveryService().recoverExpiredSuiteExecutions();
        assertThat(secondPass).isEqualTo(0);
    }
}

