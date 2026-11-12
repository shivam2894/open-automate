package com.openautomate.redis;

import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.session.SessionRevocationCacheService;
import com.openautomate.security.session.SessionRevocationCacheService.SessionValidationOutcome;
import com.openautomate.service.execution.ExecutionSnapshotService;
import com.openautomate.service.redis.RedisStateMonitoringService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 05 Domain 4 & Section 4: Redis State Memory Management, OOM Monitoring,
 * Degradation Classification, and Circuit Breaker Recovery Integration Test (DEP-02-P05-01).
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase05RedisOomDegradationIntegrationTest {

    @Autowired
    private RedisStateMonitoringService monitoringService;

    @Autowired
    private ExecutionSnapshotService snapshotService;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private SessionRevocationCacheService sessionRevocationCacheService;

    @Autowired
    private UserJpaRepository userRepository;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        monitoringService.resetCircuitBreaker();
    }

    @Test
    @DisplayName("4.1/4.2: Verify Redis State live memory health, fragmentation, zero evicted keys, and healthy circuit breaker")
    void testRedisStateMemoryHealthReporting() {
        RedisStateMonitoringService.MemoryHealthStatus status = monitoringService.checkStateMemoryHealth();

        assertThat(status.usedMemoryBytes()).isGreaterThan(0L);
        assertThat(status.maxMemoryBytes()).isEqualTo(1024L * 1024 * 1024); // 1GB configured maxmemory
        assertThat(status.memoryRatio()).isLessThan(0.75); // Below warning threshold
        assertThat(status.evictedKeys()).isZero();          // Invariant: noeviction must NEVER evict
        assertThat(status.oomErrors()).isZero();
        assertThat(status.isOomWarning()).isFalse();
        assertThat(status.isOomCritical()).isFalse();
        assertThat(status.circuitBreakerState()).isEqualTo(RedisStateMonitoringService.CircuitBreakerState.HEALTHY);
    }

    @Test
    @DisplayName("4.2: Verify 75% warning and 90% critical / OOM threshold classifications")
    void testWarningAndCriticalThresholdDetection() {
        // 1. Memory ratio 76% (>= 0.75 -> WARNING)
        monitoringService.setCircuitBreakerState(RedisStateMonitoringService.CircuitBreakerState.HEALTHY);
        monitoringService.updateCircuitBreaker(0.76, true, false);
        assertThat(monitoringService.getCircuitBreakerState())
                .isEqualTo(RedisStateMonitoringService.CircuitBreakerState.DEGRADED_WARNING);

        // 2. Memory ratio 91% (>= 0.90 -> CRITICAL OOM)
        monitoringService.updateCircuitBreaker(0.91, true, true);
        assertThat(monitoringService.getCircuitBreakerState())
                .isEqualTo(RedisStateMonitoringService.CircuitBreakerState.CRITICAL_OOM);
    }

    @Test
    @DisplayName("4.4: Verify Circuit Breaker automated recovery when memory < 70% is sustained for the required duration")
    void testCircuitBreakerSustainedRecoveryAt70Percent() throws InterruptedException {
        // Configure short test duration of 100ms
        monitoringService.setSustainedRecoveryDuration(Duration.ofMillis(100));
        monitoringService.setCircuitBreakerState(RedisStateMonitoringService.CircuitBreakerState.CRITICAL_OOM);

        // Memory drops below 70% (0.65)
        monitoringService.updateCircuitBreaker(0.65, false, false);
        // Before 100ms has elapsed: must remain CRITICAL_OOM
        assertThat(monitoringService.getCircuitBreakerState())
                .isEqualTo(RedisStateMonitoringService.CircuitBreakerState.CRITICAL_OOM);

        // Wait 120ms to satisfy sustained recovery condition
        Thread.sleep(120);
        monitoringService.updateCircuitBreaker(0.65, false, false);

        // Circuit breaker must have recovered to HEALTHY
        assertThat(monitoringService.getCircuitBreakerState())
                .isEqualTo(RedisStateMonitoringService.CircuitBreakerState.HEALTHY);

        // Reset to default 60s
        monitoringService.setSustainedRecoveryDuration(Duration.ofSeconds(60));
    }

    @Autowired
    private com.openautomate.repository.ProjectJpaRepository projectJpaRepository;

    @Autowired
    private com.openautomate.repository.StepExecutionResultJpaRepository stepResultJpaRepository;

    @Autowired
    private com.openautomate.repository.ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("4.3: Tier 2 Degradation: Execution snapshot write failure drops ephemeral cache without affecting PostgreSQL source of truth")
    void testExecutionSnapshotDegradationFallbackToPostgres() {
        String executionId = "exec_oom_" + UUID.randomUUID().toString().substring(0, 8);
        var project = projectJpaRepository.findById("proj-p05-oom").orElseGet(() -> {
            org.springframework.transaction.support.TransactionTemplate tx =
                    new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            return tx.execute(status -> {
                UserEntity owner = userRepository.findByEmailIgnoreCase("phase05-oom@openautomate.local")
                        .orElseGet(() -> userRepository.saveAndFlush(new UserEntity(
                                "phase05-oom@openautomate.local", "hash", "Phase05 OOM Owner"
                        )));
                String pid = "proj-p05-oom";
                com.openautomate.repository.entity.ProjectEntity p = projectJpaRepository.saveAndFlush(new com.openautomate.repository.entity.ProjectEntity(
                        pid,
                        "Phase05 OOM Project " + UUID.randomUUID().toString().substring(0, 8),
                        "Test project for Redis OOM degradation",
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

        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setProject(project);
        entity.setTestCaseId("tc_01");
        entity.setTestCaseName("OOM Degradation Test");
        entity.setStatus(com.openautomate.model.execution.ExecutionStatus.RUNNING);
        entity.setStartTime(Instant.now());
        entity.setDurationMs(0L);
        entity.setTotalSteps(5);
        entity.setScreenshotOnFailure(true);
        entity.setScreenshotBeforeStep(false);
        entity.setScreenshotAfterStep(false);
        entity.setFullPageScreenshot(false);
        entity.setTraceMode(com.openautomate.model.execution.TraceRecordingMode.OFF);
        entity.setTriggeredBy("TEST_RUNNER");
        executionRepository.save(entity);

        // Create snapshot service with failing template simulating OOM error
        StringRedisTemplate failingTemplate = org.mockito.Mockito.mock(StringRedisTemplate.class);
        org.mockito.Mockito.when(failingTemplate.opsForValue()).thenThrow(
                new RedisSystemException("OOM command not allowed when used memory > 'maxmemory'", new RuntimeException()));

        ExecutionSnapshotService degradedSnapshotService = new ExecutionSnapshotService(
                failingTemplate, new tools.jackson.databind.ObjectMapper(), executionRepository, stepResultJpaRepository);

        com.openautomate.dto.execution.ExecutionProgressSnapshotDto snapshot =
                new com.openautomate.dto.execution.ExecutionProgressSnapshotDto(
                        executionId, project.getId(), "RUNNING", 1, 5, "Step 1", "RUNNING", 50L,
                        System.currentTimeMillis(), System.currentTimeMillis(), 1L
                );

        // Snapshot update fails gracefully (drops ephemeral snapshot without throwing)
        boolean accepted = degradedSnapshotService.updateSnapshot(snapshot);
        assertThat(accepted).isFalse();

        // Verify PostgreSQL entity remains intact and accessible
        Optional<ExecutionEntity> pgEntity = executionRepository.findById(executionId);
        assertThat(pgEntity).isPresent();
        assertThat(pgEntity.get().getStatus()).isEqualTo(com.openautomate.model.execution.ExecutionStatus.RUNNING);

        // Snapshot read falls back to PostgreSQL
        var snapshotOpt = degradedSnapshotService.getSnapshot(executionId);
        assertThat(snapshotOpt).isPresent();
        assertThat(snapshotOpt.get().getStatus()).isEqualTo("RUNNING");

        executionRepository.deleteById(executionId);
    }

    @Test
    @DisplayName("4.3: Tier 1 Security Fallback: Session revocation returns UNVERIFIABLE (fail-closed) when both Redis and PostgreSQL fail")
    void testSessionRevocationFailClosedWhenBothRedisAndPostgresFail() {
        UUID testUserId = UUID.randomUUID();

        // Create SessionRevocationCacheService with failing template and failing repository
        StringRedisTemplate failingRedis = org.mockito.Mockito.mock(StringRedisTemplate.class);
        org.mockito.Mockito.when(failingRedis.opsForValue()).thenThrow(
                new RedisSystemException("OOM command not allowed when used memory > 'maxmemory'", new RuntimeException()));

        UserJpaRepository failingUserRepo = org.mockito.Mockito.mock(UserJpaRepository.class);
        org.mockito.Mockito.when(failingUserRepo.findById(testUserId)).thenThrow(
                new org.springframework.dao.DataAccessResourceFailureException("PostgreSQL connection pool exhausted"));

        SessionRevocationCacheService unviableService = new SessionRevocationCacheService(failingRedis, failingUserRepo);

        SessionValidationOutcome outcome = unviableService.validateSession(testUserId, 1L);

        // Strict Fail-Closed Security: Must return UNVERIFIABLE (which AccountStatusFilter maps to HTTP 503)
        assertThat(outcome).isEqualTo(SessionValidationOutcome.UNVERIFIABLE);
    }
}
