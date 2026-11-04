package com.openautomate.integration.cluster;

import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.schedule.MisfirePolicy;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.SuiteScheduleJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.SuiteScheduleEntity;
import com.openautomate.repository.entity.UserEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class MultiNodeScheduleIdempotencyTest {

    private ClusterTestNode nodeA;
    private ClusterTestNode nodeB;
    private ExecutorService executor;

    private UserEntity testUser;
    private ProjectEntity testProject;

    @BeforeEach
    void setUp() throws Exception {
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
        executor = Executors.newCachedThreadPool();

        nodeA = ClusterTestHarness.startNode("sched-node-A");
        nodeB = ClusterTestHarness.startNode("sched-node-B");

        UserJpaRepository userRepo = nodeA.getBean(UserJpaRepository.class);
        ProjectJpaRepository projRepo = nodeA.getBean(ProjectJpaRepository.class);
        ProjectMembershipJpaRepository memberRepo = nodeA.getBean(ProjectMembershipJpaRepository.class);
        TransactionTemplate tx = nodeA.getTransactionTemplate();

        tx.execute(status -> {
            testUser = userRepo.findByEmailIgnoreCase("schedule-test@openautomate.local")
                    .orElseGet(() -> userRepo.save(new UserEntity("schedule-test@openautomate.local", "hashedpass", "Schedule User")));

            String projId = "proj-sched-" + UUID.randomUUID().toString().substring(0, 8);
            testProject = projRepo.save(new ProjectEntity(
                    projId,
                    "Schedule Project " + projId,
                    "Schedule Project Description",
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
        if (executor != null) {
            executor.shutdownNow();
        }
        ClusterTestHarness.stopAllNodes();
        ClusterTestHarness.cleanDatabaseTables();
    }

    @Test
    @DisplayName("Scenario H: Concurrent Schedule Trigger Idempotency & Unique Execution Invariant")
    void testConcurrentScheduleTriggerIdempotency() throws Exception {
        SuiteScheduleJpaRepository schedRepoA = nodeA.getBean(SuiteScheduleJpaRepository.class);
        SuiteExecutionJpaRepository suiteExecRepoA = nodeA.getBean(SuiteExecutionJpaRepository.class);
        SuiteExecutionJpaRepository suiteExecRepoB = nodeB.getBean(SuiteExecutionJpaRepository.class);

        String scheduleId = "sched-" + UUID.randomUUID().toString().substring(0, 8);
        Instant occurrenceTime = Instant.parse("2026-10-31T10:00:00Z");
        Instant now = Instant.now();

        // 1. Seed a due schedule in PostgreSQL
        nodeA.getTransactionTemplate().execute(status -> {
            SuiteScheduleEntity sched = new SuiteScheduleEntity();
            sched.setId(scheduleId);
            sched.setProject(testProject);
            sched.setSuiteId("suite-nightly");
            sched.setName("Nightly Multi-Node Smoke Suite");
            sched.setCronExpression("0 0 10 * * ?");
            sched.setTimeZone("UTC");
            sched.setEnabled(true);
            sched.setMisfirePolicy(MisfirePolicy.FIRE_ONCE_ON_RESTART);
            sched.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            sched.setBrowserMode(SuiteBrowserMode.ISOLATED);
            sched.setParallelWorkers(2);
            sched.setCreatedByUserId(testUser.getId());
            sched.setCreatedAt(now.minusSeconds(300));
            sched.setUpdatedAt(now.minusSeconds(300));
            sched.setNextRunAt(occurrenceTime);
            sched.setTriggerLockUntil(null);
            return schedRepoA.save(sched);
        });

        // 2. Concurrently attempt occurrence claiming from Node A and Node B
        Instant lockDuration = now.plusSeconds(120);
        CountDownLatch startLatch = new CountDownLatch(1);

        Callable<Integer> claimTaskNodeA = () -> {
            startLatch.await(2, TimeUnit.SECONDS);
            return nodeA.getTransactionTemplate().execute(status ->
                    schedRepoA.claimScheduleOccurrence(scheduleId, occurrenceTime, lockDuration, Instant.now())
            );
        };

        Callable<Integer> claimTaskNodeB = () -> {
            startLatch.await(2, TimeUnit.SECONDS);
            return nodeB.getTransactionTemplate().execute(status ->
                    nodeB.getBean(SuiteScheduleJpaRepository.class).claimScheduleOccurrence(
                            scheduleId, occurrenceTime, lockDuration, Instant.now()
                    )
            );
        };

        Future<Integer> futureA = executor.submit(claimTaskNodeA);
        Future<Integer> futureB = executor.submit(claimTaskNodeB);
        startLatch.countDown();

        int resultA = futureA.get(5, TimeUnit.SECONDS);
        int resultB = futureB.get(5, TimeUnit.SECONDS);

        // Exactly one node must successfully claim the occurrence (1), the other must fail (0)
        assertThat(resultA + resultB).isEqualTo(1);
        assertThat(Math.min(resultA, resultB)).isEqualTo(0);
        assertThat(Math.max(resultA, resultB)).isEqualTo(1);

        // 3. Downstream Trigger Idempotency Key Invariant:
        // When execution creation is dispatched, trigger_idempotency_key = scheduleId + ":" + occurrenceTime
        String idempotencyKey = scheduleId + ":" + occurrenceTime.toString();

        // Node A creates the suite execution with this idempotency key
        nodeA.getTransactionTemplate().execute(status -> {
            SuiteExecutionEntity execA = new SuiteExecutionEntity();
            execA.setId("sexec-node-A-" + UUID.randomUUID().toString().substring(0, 8));
            execA.setProject(testProject);
            execA.setSuiteId("suite-nightly");
            execA.setSuiteName("Nightly Multi-Node Smoke Suite");
            execA.setStatus(SuiteExecutionStatus.RUNNING);
            execA.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
            execA.setBrowserMode(SuiteBrowserMode.ISOLATED);
            execA.setParallelWorkers(2);
            execA.setTotalTestCases(2);
            execA.setStartTime(Instant.now());
            execA.setDurationMs(0L);
            execA.setClaimGeneration(1L);
            execA.setScheduleId(scheduleId);
            execA.setTriggerIdempotencyKey(idempotencyKey);
            return suiteExecRepoA.save(execA);
        });

        // Node B attempts to create or check duplicate trigger idempotency key
        AtomicInteger duplicateDetected = new AtomicInteger(0);
        nodeB.getTransactionTemplate().execute(status -> {
            if (suiteExecRepoB.findByTriggerIdempotencyKey(idempotencyKey).isPresent()) {
                duplicateDetected.incrementAndGet();
            } else {
                SuiteExecutionEntity execB = new SuiteExecutionEntity();
                execB.setId("sexec-node-B-" + UUID.randomUUID().toString().substring(0, 8));
                execB.setProject(testProject);
                execB.setSuiteId("suite-nightly");
                execB.setSuiteName("Nightly Multi-Node Smoke Suite");
                execB.setStatus(SuiteExecutionStatus.RUNNING);
                execB.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
                execB.setBrowserMode(SuiteBrowserMode.ISOLATED);
                execB.setParallelWorkers(2);
                execB.setTotalTestCases(2);
                execB.setStartTime(Instant.now());
                execB.setDurationMs(0L);
                execB.setClaimGeneration(1L);
                execB.setScheduleId(scheduleId);
                execB.setTriggerIdempotencyKey(idempotencyKey);
                suiteExecRepoB.save(execB);
            }
            return null;
        });

        assertThat(duplicateDetected.get()).isEqualTo(1);

        // 4. Assert PostgreSQL invariant: Exactly ONE suite execution exists for this schedule occurrence
        int totalExecutionsForSchedule = nodeB.getJdbcTemplate().queryForObject(
                "SELECT COUNT(*) FROM suite_executions WHERE trigger_idempotency_key = ?",
                Integer.class,
                idempotencyKey
        );
        assertThat(totalExecutionsForSchedule).isEqualTo(1);
    }
}
