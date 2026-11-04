package com.openautomate.service.grid;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.WorkerCapabilityJpaRepository;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.cluster.ClusterSchedulerLeaderService;
import com.openautomate.service.storage.ArtifactStorageService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GridExecutionRecoveryServiceTest {

    @Mock
    private ExecutionJpaRepository executionRepository;

    @Mock
    private ExecutionDispatchQueueJpaRepository queueRepository;

    @Mock
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Mock
    private ExecutionWorkerJpaRepository workerRepository;

    @Mock
    private WorkerCapabilityJpaRepository capabilityRepository;

    @Mock
    private ArtifactStorageService storageService;

    @Mock
    private ClusterSchedulerLeaderService leaderService;

    @Mock
    private SecurityAuditService auditService;

    private OpenAutomateProperties properties;
    private SimpleMeterRegistry meterRegistry;
    private GridExecutionRecoveryService recoveryService;

    @BeforeEach
    void setUp() {
        properties = new OpenAutomateProperties();
        properties.getGrid().setEnabled(true);
        properties.getGrid().setRecoveryIntervalMs(10000);
        properties.getGrid().setRecoveryBatchSize(50);
        properties.getGrid().setLeaseGracePeriodSeconds(0);
        properties.getGrid().setWorkerOfflineThresholdSeconds(15);
        properties.getGrid().setMaxRetryAttempts(3);
        properties.getGrid().setTempArtifactRetentionMinutes(60);
        properties.getCluster().setLeaderElectionEnabled(true);

        meterRegistry = new SimpleMeterRegistry();

        lenient().when(executionRepository.getCurrentDatabaseTime()).thenAnswer(inv -> Instant.now());
        lenient().when(executionRepository.isClaimLeaseValid(any())).thenReturn(false);

        recoveryService = new GridExecutionRecoveryService(
                executionRepository,
                queueRepository,
                assignmentRepository,
                workerRepository,
                capabilityRepository,
                storageService,
                properties,
                leaderService,
                auditService,
                meterRegistry
        );
    }

    @Test
    @DisplayName("Should skip recovery sweep when current node is not the elected scheduler leader")
    void testLeaderElection_skippedWhenNotLeader() {
        when(leaderService.isLeader()).thenReturn(false);

        int recovered = recoveryService.recoverExpiredGridAssignments();

        assertThat(recovered).isZero();
        verifyNoInteractions(queueRepository);
        verifyNoInteractions(executionRepository);
    }

    @Test
    @DisplayName("Should recover abandoned execution with attempt 1 -> requeue with 5s backoff, advance generation, and revoke token")
    void testRecoverExpiredGridAssignments_requeuesWithBackoffWhenUnderMaxAttempts() {
        when(leaderService.isLeader()).thenReturn(true);

        String executionId = "exec-abandoned-1";
        String queueId = "queue-1";
        String workerId = "worker-1";
        String incarnationId = "inc-1";

        Instant pastExpiry = Instant.now().minusSeconds(10);

        ExecutionDispatchQueueEntity queueItem = new ExecutionDispatchQueueEntity(executionId, "proj-1", BrowserEngine.CHROMIUM, "{}");
        queueItem.setQueueId(queueId);
        queueItem.setStatus(DispatchQueueStatus.CLAIMED);
        queueItem.setAttempts(1);
        queueItem.setMaxAttempts(3);
        queueItem.setAssignedWorkerId(workerId);
        queueItem.setAssignedWorkerIncarnationId(incarnationId);

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(executionId);
        execution.setStatus(ExecutionStatus.RUNNING);
        execution.setClaimedByWorker(workerId + ":" + incarnationId);
        execution.setClaimGeneration(1L);
        execution.setClaimExpiresAt(pastExpiry);

        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity(executionId, workerId, incarnationId, 1L, 1);
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        assignment.setUploadTokenHash("some-hash");
        assignment.setUploadTokenRevoked(false);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity(workerId, incarnationId, "host-1", "LINUX", "x86_64");
        worker.setActiveConcurrency(1);
        worker.setMaxConcurrency(2);
        worker.setStatus(WorkerStatus.ONLINE);

        when(queueRepository.findInFlightTasks()).thenReturn(List.of(queueItem));
        when(executionRepository.findById(executionId)).thenReturn(Optional.of(execution));
        when(executionRepository.findByIdForUpdate(executionId)).thenReturn(Optional.of(execution));
        when(queueRepository.findByExecutionId(executionId)).thenReturn(Optional.of(queueItem));
        when(assignmentRepository.findActiveByExecutionId(executionId)).thenReturn(List.of(assignment));
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId)).thenReturn(Optional.of(worker));

        int recovered = recoveryService.recoverExpiredGridAssignments();

        assertThat(recovered).isEqualTo(1);

        // Verify Queue is requeued with backoff
        assertThat(queueItem.getStatus()).isEqualTo(DispatchQueueStatus.QUEUED);
        assertThat(queueItem.getAssignedWorkerId()).isNull();
        assertThat(queueItem.getAssignedWorkerIncarnationId()).isNull();
        assertThat(queueItem.getNextVisibleAt()).isAfter(Instant.now().plusSeconds(4));

        // Verify Execution ownership is cleared and generation bumped
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.QUEUED);
        assertThat(execution.getClaimedByWorker()).isNull();
        assertThat(execution.getClaimExpiresAt()).isNull();
        assertThat(execution.getClaimGeneration()).isEqualTo(2L);

        // Verify Assignment is failed and token revoked
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.FAILED);
        assertThat(assignment.isUploadTokenRevoked()).isTrue();
        assertThat(assignment.getErrorSummary()).contains("Execution lease expired");

        // Verify Worker concurrency decremented
        assertThat(worker.getActiveConcurrency()).isZero();

        // Verify Metrics
        assertThat(meterRegistry.counter("openautomate.grid.recovery.requeued").count()).isEqualTo(1.0);
        assertThat(meterRegistry.counter("openautomate.grid.recovery.fenced").count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Should dead-letter execution when max attempts (3) are reached")
    void testRecoverExpiredGridAssignments_deadLettersWhenMaxAttemptsReached() {
        when(leaderService.isLeader()).thenReturn(true);

        String executionId = "exec-deadletter-1";
        String queueId = "queue-dl-1";
        String workerId = "worker-1";
        String incarnationId = "inc-1";

        Instant pastExpiry = Instant.now().minusSeconds(15);

        ExecutionDispatchQueueEntity queueItem = new ExecutionDispatchQueueEntity(executionId, "proj-1", BrowserEngine.CHROMIUM, "{}");
        queueItem.setQueueId(queueId);
        queueItem.setStatus(DispatchQueueStatus.ASSIGNED);
        queueItem.setAttempts(3); // Already at max attempts!
        queueItem.setMaxAttempts(3);
        queueItem.setAssignedWorkerId(workerId);
        queueItem.setAssignedWorkerIncarnationId(incarnationId);

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(executionId);
        execution.setStatus(ExecutionStatus.RUNNING);
        execution.setClaimedByWorker(workerId + ":" + incarnationId);
        execution.setClaimGeneration(3L);
        execution.setClaimExpiresAt(pastExpiry);

        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity(executionId, workerId, incarnationId, 3L, 3);
        assignment.setStatus(AssignmentStatus.RUNNING);
        assignment.setUploadTokenRevoked(false);

        when(queueRepository.findInFlightTasks()).thenReturn(List.of(queueItem));
        when(executionRepository.findById(executionId)).thenReturn(Optional.of(execution));
        when(executionRepository.findByIdForUpdate(executionId)).thenReturn(Optional.of(execution));
        when(queueRepository.findByExecutionId(executionId)).thenReturn(Optional.of(queueItem));
        when(assignmentRepository.findActiveByExecutionId(executionId)).thenReturn(List.of(assignment));
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId)).thenReturn(Optional.empty());

        int recovered = recoveryService.recoverExpiredGridAssignments();

        assertThat(recovered).isEqualTo(1);

        // Verify Queue is DEAD_LETTER
        assertThat(queueItem.getStatus()).isEqualTo(DispatchQueueStatus.DEAD_LETTER);

        // Verify Execution is ERROR with advanced generation
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(execution.getErrorMessage()).contains("Execution failed after 3 attempt(s)");
        assertThat(execution.getClaimGeneration()).isEqualTo(4L);

        // Verify Assignment is FAILED and token revoked
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.FAILED);
        assertThat(assignment.isUploadTokenRevoked()).isTrue();

        // Verify Metrics
        assertThat(meterRegistry.counter("openautomate.grid.recovery.dead_lettered").count()).isEqualTo(1.0);
        assertThat(meterRegistry.counter("openautomate.grid.recovery.fenced").count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Should finalize cancelled execution without retrying")
    void testRecoverExpiredGridAssignments_cancelsWhenExecutionCancelled() {
        when(leaderService.isLeader()).thenReturn(true);

        String executionId = "exec-cancelled-1";
        String queueId = "queue-cancel-1";
        String workerId = "worker-1";
        String incarnationId = "inc-1";

        ExecutionDispatchQueueEntity queueItem = new ExecutionDispatchQueueEntity(executionId, "proj-1", BrowserEngine.CHROMIUM, "{}");
        queueItem.setQueueId(queueId);
        queueItem.setStatus(DispatchQueueStatus.ASSIGNED);
        queueItem.setAttempts(1);
        queueItem.setMaxAttempts(3);
        queueItem.setAssignedWorkerId(workerId);
        queueItem.setAssignedWorkerIncarnationId(incarnationId);

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(executionId);
        execution.setStatus(ExecutionStatus.CANCEL_PENDING); // Explicit cancellation!
        execution.setClaimedByWorker(workerId + ":" + incarnationId);
        execution.setClaimGeneration(2L);
        execution.setClaimExpiresAt(Instant.now().minusSeconds(10));

        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity(executionId, workerId, incarnationId, 2L, 1);
        assignment.setStatus(AssignmentStatus.RUNNING);

        when(queueRepository.findInFlightTasks()).thenReturn(List.of(queueItem));
        when(executionRepository.findById(executionId)).thenReturn(Optional.of(execution));
        when(executionRepository.findByIdForUpdate(executionId)).thenReturn(Optional.of(execution));
        when(queueRepository.findByExecutionId(executionId)).thenReturn(Optional.of(queueItem));
        when(assignmentRepository.findActiveByExecutionId(executionId)).thenReturn(List.of(assignment));

        int recovered = recoveryService.recoverExpiredGridAssignments();

        assertThat(recovered).isEqualTo(1);
        assertThat(queueItem.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);
        assertThat(execution.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(execution.getClaimGeneration()).isEqualTo(3L);
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);
        assertThat(assignment.isUploadTokenRevoked()).isTrue();
    }

    @Test
    @DisplayName("Should mark stale workers as OFFLINE when missing heartbeats past threshold")
    void testSweepWorkerLiveness_marksStaleWorkersOffline() {
        when(leaderService.isLeader()).thenReturn(true);

        ExecutionWorkerEntity staleWorker = new ExecutionWorkerEntity("worker-stale", "inc-stale", "host-2", "LINUX", "x86_64");
        staleWorker.setStatus(WorkerStatus.ONLINE);
        staleWorker.setLastHeartbeatAt(Instant.now().minusSeconds(20));

        when(workerRepository.findStaleActiveWorkers(any(Instant.class))).thenReturn(List.of(staleWorker));

        int offlineCount = recoveryService.sweepWorkerLiveness();

        assertThat(offlineCount).isEqualTo(1);
        assertThat(staleWorker.getStatus()).isEqualTo(WorkerStatus.OFFLINE);
        verify(workerRepository).save(staleWorker);
        assertThat(meterRegistry.counter("openautomate.grid.recovery.workers_offline").count()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Should clean up abandoned temporary upload files older than retention")
    void testSweepIncompleteArtifacts_cleansTempFilesOlderThanRetention() {
        when(leaderService.isLeader()).thenReturn(true);
        when(storageService.cleanupOrphanedTempFiles(Duration.ofMinutes(60))).thenReturn(3);

        int cleaned = recoveryService.sweepIncompleteArtifacts();

        assertThat(cleaned).isEqualTo(3);
        verify(storageService).cleanupOrphanedTempFiles(Duration.ofMinutes(60));
        assertThat(meterRegistry.counter("openautomate.grid.recovery.temp_artifacts_cleaned").count()).isEqualTo(3.0);
    }
}

