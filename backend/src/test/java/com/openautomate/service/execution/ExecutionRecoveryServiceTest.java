package com.openautomate.service.execution;

import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.service.auth.SecurityAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExecutionRecoveryServiceTest {

    private ExecutionJpaRepository executionJpaRepository;
    private SuiteExecutionJpaRepository suiteExecutionJpaRepository;
    private SecurityAuditService securityAuditService;
    private ExecutionHeartbeatService heartbeatService;
    private ExecutionRecoveryService recoveryService;

    @BeforeEach
    void setUp() {
        executionJpaRepository = mock(ExecutionJpaRepository.class);
        suiteExecutionJpaRepository = mock(SuiteExecutionJpaRepository.class);
        securityAuditService = mock(SecurityAuditService.class);
        heartbeatService = mock(ExecutionHeartbeatService.class);

        recoveryService = new ExecutionRecoveryService(
                executionJpaRepository,
                suiteExecutionJpaRepository,
                securityAuditService,
                heartbeatService
        );
    }

    @Test
    @DisplayName("Should detect expired execution, atomically advance claim_generation and set status=ERROR")
    void testRecoverExpiredExecutions() {
        String executionId = "exec-expired-1";
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setStatus(ExecutionStatus.RUNNING);
        entity.setClaimGeneration(1L);
        entity.setClaimExpiresAt(Instant.now().minusSeconds(10));

        ProjectEntity project = new ProjectEntity();
        project.setId("proj-1");
        entity.setProject(project);

        when(executionJpaRepository.findExpiredExecutions(anyList(), any(Instant.class)))
                .thenReturn(List.of(entity));

        // Atomic CAS update: 1 row affected indicates successful recovery
        when(executionJpaRepository.recoverExpiredExecution(
                eq(executionId),
                anyList(),
                any(Instant.class),
                eq(ExecutionStatus.ERROR),
                eq("UNCONFIRMED_TIMEOUT"),
                any(Instant.class),
                anyString()
        )).thenReturn(1);

        int recovered = recoveryService.recoverExpiredExecutions();
        assertThat(recovered).isEqualTo(1);

        verify(heartbeatService).unregister(executionId);
        verify(securityAuditService).recordProjectAuditEvent(
                eq("EXECUTION_RECOVERED_LEASE_EXPIRED"),
                isNull(),
                eq("system:reconciliation"),
                eq("proj-1"),
                argThat(details -> details.get("fencedGeneration").equals(1L) && details.get("newGeneration").equals(2L))
        );
    }

    @Test
    @DisplayName("Should handle recovery race: if another recovery won, losing sweep safely no-ops")
    void testRecoverExpiredExecutionsRaceLoss() {
        String executionId = "exec-expired-2";
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(executionId);
        entity.setStatus(ExecutionStatus.RUNNING);
        entity.setClaimGeneration(1L);

        when(executionJpaRepository.findExpiredExecutions(anyList(), any(Instant.class)))
                .thenReturn(List.of(entity));

        // 0 rows affected indicates another recovery thread or completion already won
        when(executionJpaRepository.recoverExpiredExecution(
                eq(executionId), anyList(), any(Instant.class), any(), anyString(), any(Instant.class), anyString()
        )).thenReturn(0);

        int recovered = recoveryService.recoverExpiredExecutions();
        assertThat(recovered).isEqualTo(0);

        // Audit event should NOT be logged if zero rows were recovered
        verify(securityAuditService, never()).recordProjectAuditEvent(
                eq("EXECUTION_RECOVERED_LEASE_EXPIRED"), any(), any(), any(), any()
        );
    }

    @Test
    @DisplayName("Should perform startup recovery sweep on boot for orphaned executions and suites")
    void testStartupRecoverySweep() {
        when(executionJpaRepository.recoverOrphanedOnStartup(
                anyList(),
                eq(ExecutionStatus.ERROR),
                eq("UNCONFIRMED_TIMEOUT"),
                any(Instant.class),
                anyString()
        )).thenReturn(3);

        when(suiteExecutionJpaRepository.recoverOrphanedSuitesOnStartup(
                anyList(),
                eq(SuiteExecutionStatus.ERROR),
                eq("UNCONFIRMED_TIMEOUT"),
                any(Instant.class),
                anyString()
        )).thenReturn(1);

        int totalRecovered = recoveryService.recoverOrphanedOnStartup();
        assertThat(totalRecovered).isEqualTo(4);

        verify(securityAuditService).recordAuditEvent(
                eq("STARTUP_RECOVERY_COMPLETED"),
                isNull(),
                eq("system:reconciliation"),
                isNull(),
                eq("execution-recovery"),
                argThat(details -> details.get("recoveredExecutions").equals(3) && details.get("recoveredSuites").equals(1))
        );
    }
}
