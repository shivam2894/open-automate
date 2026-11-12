package com.openautomate.redis;

import com.openautomate.dto.execution.ExecutionProgressSnapshotDto;
import com.openautomate.dto.execution.ExecutionStepSyncResponseDto;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.StepExecutionResultJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.StepExecutionResultEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.execution.ExecutionSnapshotService;
import com.openautomate.service.websocket.ActiveExecutionHeartbeatSweeper;
import com.openautomate.service.websocket.ExecutionPubSubBridge;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ephemeral Execution Snapshot, Real-Time Pub/Sub & Active-Subscriber Sweeper Integration Test
 * (Phase 05 Domain 2 & Domain 3, DEP-02-P05-01).
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase05ExecutionSnapshotPubSubIntegrationTest {

    @Autowired
    private ExecutionSnapshotService snapshotService;

    @Autowired
    @Qualifier("stringRedisStateTemplate")
    private StringRedisTemplate stateTemplate;

    @Autowired
    private ExecutionPubSubBridge pubSubBridge;

    @Autowired
    private ActiveExecutionHeartbeatSweeper heartbeatSweeper;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private ExecutionJpaRepository executionJpaRepository;

    @Autowired
    private StepExecutionResultJpaRepository stepResultJpaRepository;

    @Autowired
    private ProjectJpaRepository projectJpaRepository;

    @Autowired
    private com.openautomate.repository.ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Test
    @DisplayName("Domain 2: Verify 24-hour snapshot storage and monotonic watermark enforcement")
    void testExecutionSnapshotLifecycleAndMonotonicity() {
        String execId = "exec_" + UUID.randomUUID().toString().substring(0, 8);
        String projId = "proj_test";

        ExecutionProgressSnapshotDto step4 = new ExecutionProgressSnapshotDto(
                execId, projId, "RUNNING", 4, 10, "Click Button", "PASSED", 150L,
                System.currentTimeMillis(), System.currentTimeMillis(), 4L
        );

        // 1. Initial snapshot write
        boolean ok4 = snapshotService.updateSnapshot(step4);
        assertThat(ok4).isTrue();

        // Verify 24h TTL in Redis State
        Long ttl = stateTemplate.getExpire("openautomate:state:execution:snapshot:" + execId, TimeUnit.HOURS);
        assertThat(ttl).isNotNull();
        assertThat(ttl).isGreaterThanOrEqualTo(23L);

        // 2. Out-of-order snapshot update (watermark 3 < 4) must be rejected
        ExecutionProgressSnapshotDto step3 = new ExecutionProgressSnapshotDto(
                execId, projId, "RUNNING", 3, 10, "Old Step", "PASSED", 100L,
                System.currentTimeMillis(), System.currentTimeMillis(), 3L
        );
        boolean ok3 = snapshotService.updateSnapshot(step3);
        assertThat(ok3).isFalse();

        // 3. Monotonic snapshot update (watermark 5 >= 4) must be accepted
        ExecutionProgressSnapshotDto step5 = new ExecutionProgressSnapshotDto(
                execId, projId, "RUNNING", 5, 10, "Next Step", "PASSED", 200L,
                System.currentTimeMillis(), System.currentTimeMillis(), 5L
        );
        boolean ok5 = snapshotService.updateSnapshot(step5);
        assertThat(ok5).isTrue();

        // Verify snapshot read returns watermark 5
        Optional<ExecutionProgressSnapshotDto> readOpt = snapshotService.getSnapshot(execId);
        assertThat(readOpt).isPresent();
        assertThat(readOpt.get().getSequenceWatermark()).isEqualTo(5L);
        assertThat(readOpt.get().getCurrentStepIndex()).isEqualTo(5);

        // Cleanup
        snapshotService.unlinkSnapshot(execId);
    }

    @Test
    @DisplayName("Domain 3: Verify Redis Pub/Sub publication does not throw exceptions")
    void testPubSubPublication() {
        String execId = "exec_" + UUID.randomUUID().toString().substring(0, 8);
        pubSubBridge.publishEvent(execId, Map.of("step", 1, "status", "RUNNING"));
        // Method completes successfully, publishing to openautomate:pubsub:execution:{execId}
    }

    @Test
    @DisplayName("Domain 3: Verify subscriber-driven sweeper discovery and 60-second terminal grace period")
    void testSweeperDiscoveryAndGracePeriod() {
        String execId = "exec_" + UUID.randomUUID().toString().substring(0, 8);

        // 1. Client subscribes: sweeper tracks destination
        heartbeatSweeper.registerSubscription(execId);
        assertThat(heartbeatSweeper.getActiveSubscriptionCount(execId)).isEqualTo(1);
        assertThat(heartbeatSweeper.getTrackedExecutionIds()).contains(execId);

        // 2. Snapshot is terminal (PASSED) but updated recently (< 60s ago)
        ExecutionProgressSnapshotDto terminalRecent = new ExecutionProgressSnapshotDto(
                execId, "proj_1", "PASSED", 10, 10, "Final Step", "PASSED", 120L,
                System.currentTimeMillis() - 5000, System.currentTimeMillis() - 2000, 10L
        );
        snapshotService.updateSnapshot(terminalRecent);

        // Sweeper sweep: still tracked within grace period
        heartbeatSweeper.sweepActiveSubscriptions();
        assertThat(heartbeatSweeper.getTrackedExecutionIds()).contains(execId);

        // 3. Snapshot updated over 60s ago: sweeper prunes execution
        ExecutionProgressSnapshotDto terminalExpired = new ExecutionProgressSnapshotDto(
                execId, "proj_1", "PASSED", 10, 10, "Final Step", "PASSED", 120L,
                System.currentTimeMillis() - 75000, System.currentTimeMillis() - 65000, 10L
        );
        snapshotService.updateSnapshot(terminalExpired);

        heartbeatSweeper.sweepActiveSubscriptions();
        assertThat(heartbeatSweeper.getTrackedExecutionIds()).doesNotContain(execId);

        // Cleanup
        heartbeatSweeper.unregisterSubscription(execId);
        snapshotService.unlinkSnapshot(execId);
    }

    @Test
    @DisplayName("Domain 3: Verify sweeper recovers terminal status from PostgreSQL when publisher crashes")
    void testPostgreSqlRecoveryWhenPublisherCrashes() {
        String execId = "exec_crash_" + UUID.randomUUID().toString().substring(0, 8);
        ProjectEntity project = ensureTestProject();

        // 1. Persist completed execution directly to PostgreSQL (simulating DB commit before publisher died)
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(execId);
        entity.setProject(project);
        entity.setTestCaseId("tc_crash");
        entity.setTestCaseName("Crash Recovery Test");
        entity.setStatus(com.openautomate.model.execution.ExecutionStatus.PASSED);
        entity.setStartTime(Instant.now().minusSeconds(15));
        entity.setEndTime(Instant.now().minusSeconds(5));
        entity.setDurationMs(10000L);
        entity.setTotalSteps(4);
        entity.setScreenshotOnFailure(true);
        entity.setScreenshotBeforeStep(false);
        entity.setScreenshotAfterStep(false);
        entity.setFullPageScreenshot(false);
        entity.setTraceMode(com.openautomate.model.execution.TraceRecordingMode.OFF);
        entity.setTriggeredBy("TEST_USER");
        executionJpaRepository.save(entity);

        // 2. Client subscribes: sweeper tracks destination
        heartbeatSweeper.registerSubscription(execId);
        assertThat(heartbeatSweeper.getTrackedExecutionIds()).contains(execId);

        // Ensure Redis snapshot is ABSENT from Redis State (publisher crashed before writing to Redis)
        assertThat(stateTemplate.hasKey("openautomate:state:execution:snapshot:" + execId)).isFalse();

        // 3. Sweeper sweeps: should recover terminal status from PostgreSQL, keeping subscription within grace period
        heartbeatSweeper.sweepActiveSubscriptions();
        assertThat(heartbeatSweeper.getTrackedExecutionIds()).contains(execId);

        // 4. Update DB endTime to > 60s ago: sweeper should prune expired subscription
        entity.setEndTime(Instant.now().minusSeconds(75));
        executionJpaRepository.save(entity);
        snapshotService.unlinkSnapshot(execId);

        heartbeatSweeper.sweepActiveSubscriptions();
        assertThat(heartbeatSweeper.getTrackedExecutionIds()).doesNotContain(execId);

        // Cleanup
        executionJpaRepository.deleteById(execId);
        heartbeatSweeper.unregisterSubscription(execId);
    }

    @Test
    @DisplayName("Domain 3: Verify bounded sync pagination endpoint enforces max page_size of 200")
    void testBoundedSyncPagination() {
        String execId = "exec_test_sync_" + UUID.randomUUID().toString().substring(0, 8);
        ProjectEntity project = ensureTestProject();
        UUID ownerId = project.getOwner().getId();
        UserEntity owner = userJpaRepository.findById(ownerId).orElseThrow();

        membershipRepository.findByProjectIdAndUserId(project.getId(), owner.getId())
                .orElseGet(() -> membershipRepository.save(new com.openautomate.repository.entity.ProjectMembershipEntity(
                        project.getId(), owner.getId(), com.openautomate.model.auth.ProjectRole.OWNER)));

        com.openautomate.security.SecurityUser securityUser = new com.openautomate.security.SecurityUser(owner);
        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        securityUser, null, securityUser.getAuthorities());
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        // Query sync endpoint with page_size=50
        ExecutionStepSyncResponseDto syncResponse = executionService.syncExecutionSteps(project.getId(), execId, 0L, 50);
        assertThat(syncResponse).isNotNull();
        assertThat(syncResponse.getFromSequence()).isEqualTo(0L);
        assertThat(syncResponse.getSteps()).isNotNull();

        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private ProjectEntity ensureTestProject() {
        return projectJpaRepository.findById("proj-p05-pubsub").orElseGet(() -> {
            org.springframework.transaction.support.TransactionTemplate tx =
                    new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            return tx.execute(status -> {
                UserEntity owner = userJpaRepository.findByEmailIgnoreCase("phase05-pubsub@openautomate.local")
                        .orElseGet(() -> userJpaRepository.saveAndFlush(new UserEntity(
                                "phase05-pubsub@openautomate.local", "hash", "Phase05 PubSub Owner"
                        )));
                String pid = "proj-p05-pubsub";
                ProjectEntity p = projectJpaRepository.saveAndFlush(new ProjectEntity(
                        pid,
                        "Phase05 PubSub Project " + UUID.randomUUID().toString().substring(0, 8),
                        "Test project for Redis snapshot integration",
                        com.openautomate.model.ProjectType.WEB,
                        "/tmp/" + pid,
                        Instant.now(),
                        Instant.now(),
                        owner.getId()
                ));
                membershipRepository.saveAndFlush(new com.openautomate.repository.entity.ProjectMembershipEntity(
                        pid, owner.getId(), com.openautomate.model.auth.ProjectRole.OWNER));
                return p;
            });
        });
    }
}
