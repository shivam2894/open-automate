package com.openautomate.service.execution;

import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExecutionHeartbeatServiceTest {

    private ExecutionJpaRepository executionJpaRepository;
    private SuiteExecutionJpaRepository suiteExecutionJpaRepository;
    private ExecutionHeartbeatService heartbeatService;

    private static final List<ExecutionStatus> EXPECTED_EXEC_STATUSES = List.of(
            ExecutionStatus.RUNNING,
            ExecutionStatus.CANCEL_PENDING
    );

    private static final List<SuiteExecutionStatus> EXPECTED_SUITE_STATUSES = List.of(
            SuiteExecutionStatus.RUNNING,
            SuiteExecutionStatus.CANCEL_PENDING
    );

    @BeforeEach
    void setUp() {
        executionJpaRepository = mock(ExecutionJpaRepository.class);
        suiteExecutionJpaRepository = mock(SuiteExecutionJpaRepository.class);
        // Default 5-minute (300s) TTL, 20-second (20000ms) heartbeat
        heartbeatService = new ExecutionHeartbeatService(executionJpaRepository, suiteExecutionJpaRepository, 300, 20000);
    }

    @Test
    @DisplayName("Should register active execution and renew lease by 5 minutes for valid generation")
    void testRenewHeartbeatSuccess() {
        String executionId = "exec-101";
        long generation = 1L;
        String workerId = "worker-thread-1";

        heartbeatService.register(executionId, generation, workerId);

        when(executionJpaRepository.updateHeartbeat(eq(executionId), eq(generation), any(Instant.class), any(Instant.class), eq(EXPECTED_EXEC_STATUSES), any(Instant.class)))
                .thenReturn(1);

        boolean renewed = heartbeatService.renewHeartbeat(executionId);
        assertThat(renewed).isTrue();
        assertThat(heartbeatService.isFenced(executionId)).isFalse();

        ArgumentCaptor<Instant> heartbeatCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> expiresCaptor = ArgumentCaptor.forClass(Instant.class);

        verify(executionJpaRepository).updateHeartbeat(
                eq(executionId),
                eq(generation),
                heartbeatCaptor.capture(),
                expiresCaptor.capture(),
                eq(EXPECTED_EXEC_STATUSES),
                any(Instant.class)
        );

        Instant heartbeatAt = heartbeatCaptor.getValue();
        Instant expiresAt = expiresCaptor.getValue();

        // Verify 5-minute (300-second) lease TTL
        long ttlSeconds = ChronoUnit.SECONDS.between(heartbeatAt, expiresAt);
        assertThat(ttlSeconds).isEqualTo(300);
    }

    @Test
    @DisplayName("Should detect fenced worker when heartbeat update matches zero rows")
    void testRenewHeartbeatFenced() {
        String executionId = "exec-102";
        long staleGeneration = 1L;
        String workerId = "worker-thread-2";

        heartbeatService.register(executionId, staleGeneration, workerId);

        // Zero rows updated indicates newer generation or terminal state
        when(executionJpaRepository.updateHeartbeat(eq(executionId), eq(staleGeneration), any(Instant.class), any(Instant.class), eq(EXPECTED_EXEC_STATUSES), any(Instant.class)))
                .thenReturn(0);

        boolean renewed = heartbeatService.renewHeartbeat(executionId);
        assertThat(renewed).isFalse();
        // Record was removed from active registrations upon fencing
        assertThat(heartbeatService.getActiveRegistrations()).doesNotContainKey(executionId);
        // Fenced state is preserved so worker thread aborts subsequent steps
        assertThat(heartbeatService.isFenced(executionId)).isTrue();
    }

    @Test
    @DisplayName("Should unregister execution upon clean completion")
    void testUnregisterExecution() {
        String executionId = "exec-103";
        heartbeatService.register(executionId, 2L, "worker-thread-3");
        assertThat(heartbeatService.getActiveRegistrations()).containsKey(executionId);

        heartbeatService.unregister(executionId);
        assertThat(heartbeatService.getActiveRegistrations()).doesNotContainKey(executionId);
    }

    @Test
    @DisplayName("Should register, renew, and fence suite executions")
    void testSuiteHeartbeatLifecycle() {
        String suiteExecutionId = "sexec-201";
        long generation = 1L;
        String workerId = "suite-coordinator-1";

        heartbeatService.registerSuite(suiteExecutionId, generation, workerId);
        assertThat(heartbeatService.getActiveSuiteRegistrations()).containsKey(suiteExecutionId);
        assertThat(heartbeatService.isSuiteFenced(suiteExecutionId)).isFalse();

        when(suiteExecutionJpaRepository.updateHeartbeat(eq(suiteExecutionId), eq(generation), any(Instant.class), any(Instant.class), eq(EXPECTED_SUITE_STATUSES), any(Instant.class)))
                .thenReturn(1);

        boolean renewed = heartbeatService.renewSuiteHeartbeat(suiteExecutionId);
        assertThat(renewed).isTrue();

        // Stale renewal attempt returns 0 -> fences suite
        when(suiteExecutionJpaRepository.updateHeartbeat(eq(suiteExecutionId), eq(generation), any(Instant.class), any(Instant.class), eq(EXPECTED_SUITE_STATUSES), any(Instant.class)))
                .thenReturn(0);

        boolean staleRenewed = heartbeatService.renewSuiteHeartbeat(suiteExecutionId);
        assertThat(staleRenewed).isFalse();
        assertThat(heartbeatService.isSuiteFenced(suiteExecutionId)).isTrue();
        assertThat(heartbeatService.getActiveSuiteRegistrations()).doesNotContainKey(suiteExecutionId);
    }

    @Test
    @DisplayName("Should periodically renew all active test case and suite registrations")
    void testRenewAllHeartbeats() {
        heartbeatService.register("exec-1", 1L, "w1");
        heartbeatService.register("exec-2", 1L, "w2");
        heartbeatService.registerSuite("sexec-1", 1L, "sw1");

        when(executionJpaRepository.updateHeartbeat(anyString(), anyLong(), any(Instant.class), any(Instant.class), eq(EXPECTED_EXEC_STATUSES), any(Instant.class)))
                .thenReturn(1);
        when(suiteExecutionJpaRepository.updateHeartbeat(anyString(), anyLong(), any(Instant.class), any(Instant.class), eq(EXPECTED_SUITE_STATUSES), any(Instant.class)))
                .thenReturn(1);

        heartbeatService.renewAllHeartbeats();

        verify(executionJpaRepository, times(2)).updateHeartbeat(
                anyString(), anyLong(), any(Instant.class), any(Instant.class), eq(EXPECTED_EXEC_STATUSES), any(Instant.class)
        );
        verify(suiteExecutionJpaRepository, times(1)).updateHeartbeat(
                anyString(), anyLong(), any(Instant.class), any(Instant.class), eq(EXPECTED_SUITE_STATUSES), any(Instant.class)
        );
    }
}
