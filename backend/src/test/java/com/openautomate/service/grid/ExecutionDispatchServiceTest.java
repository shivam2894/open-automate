package com.openautomate.service.grid;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.grid.*;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.StepExecutionResultEntity;
import com.openautomate.service.auth.SecurityAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;

import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = org.mockito.quality.Strictness.LENIENT)
class ExecutionDispatchServiceTest {

    @Mock
    private ExecutionDispatchQueueJpaRepository queueRepository;

    @Mock
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Mock
    private ExecutionWorkerJpaRepository workerRepository;

    @Mock
    private WorkerCapabilityJpaRepository capabilityRepository;

    @Mock
    private ExecutionJpaRepository executionRepository;

    @Mock
    private StepExecutionResultJpaRepository stepResultRepository;

    @Mock
    private SecurityAuditService auditService;

    private OpenAutomateProperties properties;
    private ObjectMapper objectMapper;
    private ExecutionDispatchService dispatchService;

    @BeforeEach
    void setUp() {
        properties = new OpenAutomateProperties();
        properties.getGrid().setSessionTokenTtlSeconds(30);
        objectMapper = tools.jackson.databind.json.JsonMapper.builder().findAndAddModules().build();

        lenient().when(executionRepository.getCurrentDatabaseTime()).thenAnswer(inv -> Instant.now());
        lenient().when(executionRepository.isClaimLeaseValid(any())).thenReturn(true);
        lenient().when(executionRepository.renewClaimLeaseAtomic(any(), anyLong(), any(), anyInt())).thenReturn(1);
        lenient().when(executionRepository.completeExecutionAtomic(any(), anyLong(), any(), any(), any(), any(),
                anyLong(), any(), any())).thenReturn(1);

        dispatchService = new ExecutionDispatchService(
                queueRepository,
                assignmentRepository,
                workerRepository,
                capabilityRepository,
                executionRepository,
                stepResultRepository,
                properties,
                auditService,
                objectMapper);
    }

    @Test
    @DisplayName("enqueueExecution: successfully serializes and persists dispatch queue task")
    void testEnqueueExecution_Success() {
        when(queueRepository.findByExecutionId("exec-1")).thenReturn(Optional.empty());

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setExecutionId("exec-1");
        pkg.setProjectId("proj-1");

        when(queueRepository.save(any(ExecutionDispatchQueueEntity.class))).thenAnswer(i -> i.getArgument(0));

        ExecutionDispatchQueueEntity saved = dispatchService.enqueueExecution(
                "exec-1", "proj-1", null, 100, BrowserEngine.CHROMIUM, "chromium", pkg);

        assertThat(saved).isNotNull();
        assertThat(saved.getExecutionId()).isEqualTo("exec-1");
        assertThat(saved.getStatus()).isEqualTo(DispatchQueueStatus.QUEUED);
        assertThat(saved.getRequiredBrowserEngine()).isEqualTo(BrowserEngine.CHROMIUM);
        assertThat(saved.getAttempts()).isEqualTo(0);
        assertThat(saved.getPayload()).contains("exec-1");
    }

    @Test
    @DisplayName("enqueueExecution: idempotent when task already enqueued")
    void testEnqueueExecution_Idempotent() {
        ExecutionDispatchQueueEntity existing = new ExecutionDispatchQueueEntity();
        existing.setExecutionId("exec-1");
        when(queueRepository.findByExecutionId("exec-1")).thenReturn(Optional.of(existing));

        ExecutionDispatchQueueEntity result = dispatchService.enqueueExecution(
                "exec-1", "proj-1", null, 100, BrowserEngine.CHROMIUM, "chromium", new ExecutionAssignmentPackage());

        assertThat(result).isSameAs(existing);
        verify(queueRepository, never()).save(any());
    }

    @Test
    @DisplayName("pollAndClaimAssignment: worker not found throws BadCredentialsException")
    void testPoll_WorkerNotFound() {
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1")).thenReturn(Optional.empty());

        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 1, List.of("CHROMIUM"), 5);

        assertThatThrownBy(() -> dispatchService.pollAndClaimAssignment("worker-1", "inc-1", req))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    @DisplayName("pollAndClaimAssignment: worker DRAINING returns empty with drainRequested=true")
    void testPoll_WorkerDraining() {
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId("worker-1");
        worker.setWorkerIncarnationId("inc-1");
        worker.setStatus(WorkerStatus.DRAINING);
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1"))
                .thenReturn(Optional.of(worker));

        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 1, List.of("CHROMIUM"), 5);

        WorkerAssignmentPollResponseDto resp = dispatchService.pollAndClaimAssignment("worker-1", "inc-1", req);
        assertThat(resp.isHasAssignment()).isFalse();
        assertThat(resp.isDrainRequested()).isTrue();
    }

    @Test
    @DisplayName("pollAndClaimAssignment: no capacity returns empty")
    void testPoll_NoCapacity() {
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId("worker-1");
        worker.setWorkerIncarnationId("inc-1");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(2);
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1"))
                .thenReturn(Optional.of(worker));

        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 0, List.of("CHROMIUM"), 5);

        WorkerAssignmentPollResponseDto resp = dispatchService.pollAndClaimAssignment("worker-1", "inc-1", req);
        assertThat(resp.isHasAssignment()).isFalse();
    }

    @Test
    @DisplayName("pollAndClaimAssignment: claims task and advances claim generation")
    void testPoll_SuccessfulClaim() {
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId("worker-1");
        worker.setWorkerIncarnationId("inc-1");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(0);
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1"))
                .thenReturn(Optional.of(worker));

        ExecutionDispatchQueueEntity queueEntity = new ExecutionDispatchQueueEntity();
        queueEntity.setQueueId("q-1");
        queueEntity.setExecutionId("exec-1");
        queueEntity.setProjectId("proj-1");
        queueEntity.setStatus(DispatchQueueStatus.QUEUED);
        queueEntity.setAttempts(0);
        queueEntity.setMaxAttempts(3);
        queueEntity.setPayload("{\"executionId\":\"exec-1\",\"projectId\":\"proj-1\"}");

        when(queueRepository.claimNextEligibleTask(any())).thenReturn(Optional.of(queueEntity));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(1L);
        exec.setStatus(ExecutionStatus.QUEUED);
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        when(assignmentRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(queueRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(executionRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 2, List.of("CHROMIUM"), 5);

        WorkerAssignmentPollResponseDto resp = dispatchService.pollAndClaimAssignment("worker-1", "inc-1", req);

        assertThat(resp.isHasAssignment()).isTrue();
        assertThat(resp.getAssignment()).isNotNull();
        assertThat(resp.getAssignment().getAssignmentId()).isNotNull();
        assertThat(resp.getAssignment().getClaimGeneration()).isEqualTo(2L);

        assertThat(queueEntity.getStatus()).isEqualTo(DispatchQueueStatus.CLAIMED);
        assertThat(queueEntity.getAttempts()).isEqualTo(1);
        assertThat(queueEntity.getAssignedWorkerId()).isEqualTo("worker-1");

        assertThat(exec.getClaimGeneration()).isEqualTo(2L);
        assertThat(exec.getClaimedByWorker()).isEqualTo("worker-1:inc-1");
        assertThat(exec.getClaimExpiresAt()).isAfter(Instant.now());

        verify(assignmentRepository).save(any(ExecutionWorkerAssignmentEntity.class));
    }

    @Test
    @DisplayName("acknowledgeAssignment: worker ID mismatch throws AccessDeniedException")
    void testAcknowledge_WorkerIdMismatch() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        AssignmentAckRequestDto req = new AssignmentAckRequestDto("inc-1", "exec-1", 2L);

        assertThatThrownBy(() -> dispatchService.acknowledgeAssignment("worker-2", "inc-1", "assign-1", req))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("acknowledgeAssignment: generation mismatch throws StaleWorkerFencedException")
    void testAcknowledge_Fenced() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        assignment.setClaimGeneration(2L);
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(3L); // Higher generation already claimed
        exec.setClaimedByWorker("worker-1:inc-1");
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentAckRequestDto req = new AssignmentAckRequestDto("inc-1", "exec-1", 2L);

        assertThatThrownBy(() -> dispatchService.acknowledgeAssignment("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(StaleWorkerFencedException.class);
    }

    @Test
    @DisplayName("acknowledgeAssignment: successful acknowledgment transitions queue to ASSIGNED and assignment to RUNNING")
    void testAcknowledge_Success() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        assignment.setClaimGeneration(2L);
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setClaimExpiresAt(Instant.now().plusSeconds(30));
        exec.setStatus(ExecutionStatus.QUEUED);
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        ExecutionDispatchQueueEntity queueEntity = new ExecutionDispatchQueueEntity();
        queueEntity.setExecutionId("exec-1");
        queueEntity.setStatus(DispatchQueueStatus.CLAIMED);
        when(queueRepository.findByExecutionId("exec-1")).thenReturn(Optional.of(queueEntity));

        AssignmentAckRequestDto req = new AssignmentAckRequestDto("inc-1", "exec-1", 2L);

        AssignmentAckResponseDto resp = dispatchService.acknowledgeAssignment("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isAcknowledged()).isTrue();
        assertThat(resp.getStatus()).isEqualTo("ASSIGNED");
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.ASSIGNED);
        assertThat(assignment.getStartedAt()).isNull();
        assertThat(queueEntity.getStatus()).isEqualTo(DispatchQueueStatus.ASSIGNED);
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.DISPATCHED);
    }

    @Test
    @DisplayName("renewAssignmentLease: heartbeat for cancelled execution returns cancellationRequested=true")
    void testHeartbeat_Cancelled() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        assignment.setClaimGeneration(2L);
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.CANCELLED);
        exec.setCancellationReason("User stopped run");
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto("inc-1", "exec-1", 2L);

        AssignmentHeartbeatResponseDto resp = dispatchService.renewAssignmentLease("worker-1", "inc-1", "assign-1",
                req);
        assertThat(resp.isRenewed()).isTrue();
        assertThat(resp.isCancellationRequested()).isTrue();
    }

    @Test
    @DisplayName("rejectAssignment: retries with exponential backoff if attempts < maxAttempts")
    void testReject_RetryWithBackoff() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        assignment.setClaimGeneration(1L);
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionDispatchQueueEntity queueEntry = new ExecutionDispatchQueueEntity();
        queueEntry.setQueueId("q-1");
        queueEntry.setExecutionId("exec-1");
        queueEntry.setAttempts(1);
        queueEntry.setMaxAttempts(3);
        when(queueRepository.findByExecutionId("exec-1")).thenReturn(Optional.of(queueEntry));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(1L);
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentRejectRequestDto req = new AssignmentRejectRequestDto(
                "inc-1", "exec-1", 1L, "Browser launch crashed", true);

        AssignmentRejectResponseDto resp = dispatchService.rejectAssignment("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isRejected()).isTrue();
        assertThat(resp.getQueueStatus()).isEqualTo(DispatchQueueStatus.QUEUED.name());
        assertThat(queueEntry.getStatus()).isEqualTo(DispatchQueueStatus.QUEUED);
        assertThat(queueEntry.getAssignedWorkerId()).isNull();
        assertThat(queueEntry.getNextVisibleAt()).isAfter(Instant.now().plusSeconds(4)); // 5s backoff
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.FAILED);
    }

    @Test
    @DisplayName("rejectAssignment: dead-letters task when attempts reach maxAttempts")
    void testReject_DeadLetter() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        assignment.setClaimGeneration(1L);
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionDispatchQueueEntity queueEntry = new ExecutionDispatchQueueEntity();
        queueEntry.setQueueId("q-1");
        queueEntry.setExecutionId("exec-1");
        queueEntry.setAttempts(3);
        queueEntry.setMaxAttempts(3);
        when(queueRepository.findByExecutionId("exec-1")).thenReturn(Optional.of(queueEntry));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(1L);
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentRejectRequestDto req = new AssignmentRejectRequestDto(
                "inc-1", "exec-1", 1L, "Persistent crash", true);

        AssignmentRejectResponseDto resp = dispatchService.rejectAssignment("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isRejected()).isTrue();
        assertThat(resp.getQueueStatus()).isEqualTo(DispatchQueueStatus.DEAD_LETTER.name());
        assertThat(queueEntry.getStatus()).isEqualTo(DispatchQueueStatus.DEAD_LETTER);
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.ERROR);
        assertThat(exec.getErrorMessage()).contains("Assignment rejected after 3 attempt(s)");
    }

    @Test
    @DisplayName("cancelQueuedExecution: cancels queue task if queued/claimed/assigned/retry_pending")
    void testCancelQueuedExecution() {
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setStatus(ExecutionStatus.QUEUED);
        exec.setClaimGeneration(1L);
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        ExecutionDispatchQueueEntity queue = new ExecutionDispatchQueueEntity();
        queue.setExecutionId("exec-1");
        queue.setStatus(DispatchQueueStatus.QUEUED);
        when(queueRepository.findByExecutionIdForUpdate("exec-1")).thenReturn(Optional.of(queue));

        int cancelled = dispatchService.cancelQueuedExecution("exec-1");
        assertThat(cancelled).isEqualTo(1);
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(queue.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);
        verify(executionRepository).save(exec);
        verify(queueRepository).save(queue);
    }

    @Test
    @DisplayName("recordAssignmentProgress: worker mismatch throws AccessDeniedException")
    void testRecordProgress_WorkerMismatch() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);

        assertThatThrownBy(() -> dispatchService.recordAssignmentProgress("worker-2", "inc-1", "assign-1", req))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("recordAssignmentProgress: generation mismatch throws StaleWorkerFencedException")
    void testRecordProgress_Fenced() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(3L);
        exec.setClaimedByWorker("worker-1:inc-1");
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L); // Stale generation

        assertThatThrownBy(() -> dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(StaleWorkerFencedException.class);
    }

    @Test
    @DisplayName("recordAssignmentProgress: rejects progress when lease has expired under Policy A")
    void testRecordProgress_LeaseExpired() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().minusSeconds(10)); // Expired lease
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));
        when(executionRepository.isClaimLeaseValid("exec-1")).thenReturn(false);

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStepIndex(1);

        assertThatThrownBy(() -> dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(StaleWorkerFencedException.class)
                .hasMessageContaining("expired under Policy A");
    }

    @Test
    @DisplayName("recordAssignmentProgress: duplicate telemetry returns idempotent success without inserting second row")
    void testRecordProgress_IdempotentDuplicate() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        StepExecutionResultEntity existing = new StepExecutionResultEntity();
        existing.setInvocationId("exec-1:2:1:1");
        existing.setInvocationRevision(1L);
        existing.setStepIndex(1);
        existing.setExecutionSeq(1);
        existing.setStatus(StepExecutionStatus.PASSED);
        existing.setAction(ActionType.CLICK);
        when(stepResultRepository.findByInvocationId("exec-1:2:1:1")).thenReturn(Optional.of(existing));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStepIndex(1);
        req.setExecutionSeq(1);
        req.setInvocationId("exec-1:2:1:1");
        req.setInvocationRevision(1L);
        req.setAction("CLICK");
        req.setStatus("PASSED");

        AssignmentProgressResponseDto resp = dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1",
                req);

        assertThat(resp.isAccepted()).isTrue();
        // Verify save was NOT called for duplicate
        verify(stepResultRepository, never()).save(any(StepExecutionResultEntity.class));
    }

    @Test
    @DisplayName("recordAssignmentProgress: conflicting duplicate telemetry throws 409 Conflict")
    void testRecordProgress_ConflictDuplicate() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        StepExecutionResultEntity existing = new StepExecutionResultEntity();
        existing.setInvocationId("exec-1:2:1:1");
        existing.setInvocationRevision(1L);
        existing.setStepIndex(1);
        existing.setExecutionSeq(1);
        existing.setStatus(StepExecutionStatus.PASSED);
        existing.setAction(ActionType.CLICK);
        when(stepResultRepository.findByInvocationId("exec-1:2:1:1")).thenReturn(Optional.of(existing));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStepIndex(1);
        req.setExecutionSeq(1);
        req.setInvocationId("exec-1:2:1:1");
        req.setInvocationRevision(1L);
        req.setAction("CLICK");
        req.setStatus("FAILED"); // Conflicting status!

        assertThatThrownBy(() -> dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("Conflicting invocation telemetry");
    }

    @Test
    @DisplayName("recordAssignmentProgress: successfully extends lease and persists step result")
    void testRecordProgress_Success() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStepIndex(1);
        req.setStepId("s-1");
        req.setStepName("Open Google");
        req.setAction("OPEN_URL");
        req.setStatus("PASSED");
        req.setDurationMs(230);

        AssignmentProgressResponseDto resp = dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1",
                req);

        assertThat(resp.isAccepted()).isTrue();
        assertThat(resp.isCancellationRequested()).isFalse();
        assertThat(exec.getClaimExpiresAt()).isAfter(Instant.now());
        assertThat(exec.getLastHeartbeatAt()).isNotNull();

        verify(stepResultRepository).save(any(StepExecutionResultEntity.class));
        verify(executionRepository).save(exec);
        verify(assignmentRepository).save(assignment);
    }

    @Test
    @DisplayName("recordAssignmentProgress: detects cancellation when execution status is CANCEL_PENDING")
    void testRecordProgress_DetectsCancellation() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.CANCEL_PENDING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStepIndex(1);

        AssignmentProgressResponseDto resp = dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1",
                req);

        assertThat(resp.isAccepted()).isTrue();
        assertThat(resp.isCancellationRequested()).isTrue();
    }

    @Test
    @DisplayName("completeAssignment: worker mismatch throws AccessDeniedException")
    void testCompleteAssignment_WorkerMismatch() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);

        assertThatThrownBy(() -> dispatchService.completeAssignment("worker-2", "inc-1", "assign-1", req))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("completeAssignment: generation mismatch throws StaleWorkerFencedException")
    void testCompleteAssignment_Fenced() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(3L);
        exec.setClaimedByWorker("worker-1:inc-1");
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L); // Stale generation

        assertThatThrownBy(() -> dispatchService.completeAssignment("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(StaleWorkerFencedException.class);
    }

    @Test
    @DisplayName("completeAssignment: successfully finalizes PASSED execution and decrements worker active concurrency")
    void testCompleteAssignment_Success() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId("worker-1");
        worker.setWorkerIncarnationId("inc-1");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(2);
        worker.setStatus(WorkerStatus.BUSY);
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1"))
                .thenReturn(Optional.of(worker));

        ExecutionDispatchQueueEntity queueEntity = new ExecutionDispatchQueueEntity();
        queueEntity.setExecutionId("exec-1");
        queueEntity.setStatus(DispatchQueueStatus.ASSIGNED);
        when(queueRepository.findByExecutionId("exec-1")).thenReturn(Optional.of(queueEntity));

        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStatus("PASSED");
        req.setDurationMs(3400);
        req.setCleanupStatus("CLEAN_EXIT");

        AssignmentCompleteResponseDto resp = dispatchService.completeAssignment("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isFinalized()).isTrue();
        assertThat(resp.getExecutionId()).isEqualTo("exec-1");
        assertThat(resp.getStatus()).isEqualTo("PASSED");

        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(exec.getDurationMs()).isEqualTo(3400);
        assertThat(exec.getCleanupStatus()).isEqualTo("CLEAN_EXIT");

        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.COMPLETED);
        assertThat(queueEntity.getStatus()).isEqualTo(DispatchQueueStatus.COMPLETED);

        // Worker concurrency decremented from 2 to 1 and status transitioned from BUSY
        // to ONLINE
        assertThat(worker.getActiveConcurrency()).isEqualTo(1);
        assertThat(worker.getStatus()).isEqualTo(WorkerStatus.ONLINE);
    }

    @Test
    @DisplayName("completeAssignment: duplicate completion returns idempotent success and does NOT decrement concurrency again")
    void testCompleteAssignment_IdempotentDuplicate() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        assignment.setStatus(AssignmentStatus.COMPLETED); // Already terminal!
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.PASSED);
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStatus("PASSED");

        AssignmentCompleteResponseDto resp = dispatchService.completeAssignment("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isFinalized()).isTrue();
        assertThat(resp.getStatus()).isEqualTo("PASSED");

        // Verify workerRepository.save was NEVER called again for duplicate completion
        verify(workerRepository, never()).save(any(ExecutionWorkerEntity.class));
        verify(queueRepository, never()).save(any(ExecutionDispatchQueueEntity.class));
    }

    @Test
    @DisplayName("completeAssignment: duplicate completion with stale generation throws StaleWorkerFencedException")
    void testCompleteAssignment_DuplicateStaleGeneration() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        assignment.setStatus(AssignmentStatus.COMPLETED);
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(3L); // Reassigned generation
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L); // Stale generation

        assertThatThrownBy(() -> dispatchService.completeAssignment("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(StaleWorkerFencedException.class);
    }

    @Test
    @DisplayName("completeAssignment: preserves CANCELLED status when cancelled prior to completion")
    void testCompleteAssignment_PreservesCancellation() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.CANCEL_PENDING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        ExecutionDispatchQueueEntity queueEntity = new ExecutionDispatchQueueEntity();
        queueEntity.setExecutionId("exec-1");
        queueEntity.setStatus(DispatchQueueStatus.ASSIGNED);
        when(queueRepository.findByExecutionId("exec-1")).thenReturn(Optional.of(queueEntity));

        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStatus("PASSED"); // Worker thought it finished, but execution was cancelled

        AssignmentCompleteResponseDto resp = dispatchService.completeAssignment("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isFinalized()).isTrue();
        assertThat(resp.getStatus()).isEqualTo("CANCELLED");
        assertThat(exec.getStatus()).isEqualTo(ExecutionStatus.CANCELLED);
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);
        assertThat(queueEntity.getStatus()).isEqualTo(DispatchQueueStatus.CANCELLED);
    }

    @Test
    @DisplayName("Audit A: renewAssignmentLease fails closed with DatabaseClockUnavailableException when database query throws exception")
    void testRenewLease_DatabaseClockException_FailsClosed() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        when(executionRepository.isClaimLeaseValid("exec-1"))
                .thenThrow(new org.springframework.dao.QueryTimeoutException("Database connection timed out"));

        AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto("inc-1", "exec-1", 2L);

        assertThatThrownBy(() -> dispatchService.renewAssignmentLease("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(com.openautomate.exception.DatabaseClockUnavailableException.class)
                .hasMessageContaining("Authoritative database clock is unavailable");
    }

    @Test
    @DisplayName("Audit A: renewAssignmentLease fails closed with DatabaseClockUnavailableException when database query returns null")
    void testRenewLease_DatabaseClockNull_FailsClosed() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        when(executionRepository.isClaimLeaseValid("exec-1")).thenReturn(null);

        AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto("inc-1", "exec-1", 2L);

        assertThatThrownBy(() -> dispatchService.renewAssignmentLease("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(com.openautomate.exception.DatabaseClockUnavailableException.class)
                .hasMessageContaining("returned null");
    }

    @Test
    @DisplayName("Audit A: pollAndClaimAssignment fails closed with DatabaseClockUnavailableException when current database time returns null")
    void testPoll_DatabaseClockNull_FailsClosed() {
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId("worker-1");
        worker.setWorkerIncarnationId("inc-1");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(0);
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1"))
                .thenReturn(Optional.of(worker));

        ExecutionDispatchQueueEntity queueEntity = new ExecutionDispatchQueueEntity();
        queueEntity.setQueueId("q-1");
        queueEntity.setExecutionId("exec-1");
        queueEntity.setProjectId("proj-1");
        queueEntity.setStatus(DispatchQueueStatus.QUEUED);
        queueEntity.setAttempts(0);
        queueEntity.setMaxAttempts(3);
        queueEntity.setPayload("{\"executionId\":\"exec-1\",\"projectId\":\"proj-1\"}");

        when(queueRepository.claimNextEligibleTask(any())).thenReturn(Optional.of(queueEntity));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(1L);
        exec.setStatus(ExecutionStatus.QUEUED);
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        doReturn(null).when(executionRepository).getCurrentDatabaseTime();

        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 2, List.of("CHROMIUM"), 5);

        assertThatThrownBy(() -> dispatchService.pollAndClaimAssignment("worker-1", "inc-1", req))
                .isInstanceOf(com.openautomate.exception.DatabaseClockUnavailableException.class)
                .hasMessageContaining("returned null");
    }

    @Test
    @DisplayName("Audit B: renewAssignmentLease fails closed when atomic conditional update updates 0 rows (TOCTOU expiry)")
    void testRenewLease_AtomicUpdateZeroRows_FailsClosedWithStaleWorkerFenced() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setClaimExpiresAt(Instant.now().plusSeconds(1));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));
        when(executionRepository.isClaimLeaseValid("exec-1")).thenReturn(true);

        // Atomic update at mutation time matches 0 rows (lease expired right at
        // mutation)
        when(executionRepository.renewClaimLeaseAtomic("exec-1", 2L, "worker-1:inc-1", 30)).thenReturn(0);

        AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto("inc-1", "exec-1", 2L);

        assertThatThrownBy(() -> dispatchService.renewAssignmentLease("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(StaleWorkerFencedException.class)
                .hasMessageContaining("expired or was fenced at mutation time");
    }

    @Test
    @DisplayName("Audit B: completeAssignment fails closed when atomic conditional update updates 0 rows (TOCTOU expiry)")
    void testCompleteAssignment_AtomicUpdateZeroRows_FailsClosedWithStaleWorkerFenced() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setExecutionId("exec-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(1));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));
        when(executionRepository.isClaimLeaseValid("exec-1")).thenReturn(true);

        // Atomic update at mutation time matches 0 rows (lease expired right at
        // mutation)
        when(executionRepository.completeExecutionAtomic(eq("exec-1"), eq(2L), eq("worker-1:inc-1"), any(), any(),
                any(), anyLong(), any(), any()))
                .thenReturn(0);

        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStatus("PASSED");

        assertThatThrownBy(() -> dispatchService.completeAssignment("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(StaleWorkerFencedException.class)
                .hasMessageContaining("expired or was fenced at mutation time");
    }

    @Test
    @DisplayName("Phase 1 Invocation State Machine: Monotonic advance RUNNING rev 1 -> PASSED rev 2 updates entity in place")
    void testRecordProgress_MonotonicLifecycleTransition() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        StepExecutionResultEntity existing = new StepExecutionResultEntity();
        existing.setInvocationId("inv-1");
        existing.setInvocationRevision(1L);
        existing.setStepIndex(1);
        existing.setExecutionSeq(1);
        existing.setStatus(StepExecutionStatus.RUNNING);
        existing.setAction(ActionType.OPEN_URL);
        when(stepResultRepository.findByInvocationId("inv-1")).thenReturn(Optional.of(existing));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setInvocationId("inv-1");
        req.setInvocationRevision(2L);
        req.setEventId("evt-2");
        req.setStepIndex(1);
        req.setExecutionSeq(1);
        req.setAction("OPEN_URL");
        req.setStatus("PASSED");
        req.setDurationMs(120);

        AssignmentProgressResponseDto resp = dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isAccepted()).isTrue();
        assertThat(existing.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(existing.getInvocationRevision()).isEqualTo(2L);
        assertThat(existing.getLastEventId()).isEqualTo("evt-2");
        assertThat(existing.getDurationMs()).isEqualTo(120);
        verify(stepResultRepository).save(existing);
    }

    @Test
    @DisplayName("Phase 1 Invocation State Machine: Stale out-of-order rev 1 behind PASSED rev 2 is safely ignored")
    void testRecordProgress_StaleOutOfOrderIgnored() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        StepExecutionResultEntity existing = new StepExecutionResultEntity();
        existing.setInvocationId("inv-1");
        existing.setInvocationRevision(2L);
        existing.setStepIndex(1);
        existing.setExecutionSeq(1);
        existing.setStatus(StepExecutionStatus.PASSED);
        existing.setAction(ActionType.OPEN_URL);
        when(stepResultRepository.findByInvocationId("inv-1")).thenReturn(Optional.of(existing));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setInvocationId("inv-1");
        req.setInvocationRevision(1L);
        req.setStepIndex(1);
        req.setExecutionSeq(1);
        req.setAction("OPEN_URL");
        req.setStatus("RUNNING");

        AssignmentProgressResponseDto resp = dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isAccepted()).isTrue();
        assertThat(existing.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(existing.getInvocationRevision()).isEqualTo(2L);
        verify(stepResultRepository, never()).save(any(StepExecutionResultEntity.class));
    }

    @Test
    @DisplayName("Phase 1 Invocation State Machine: Conflicting transition after terminal state returns 409 CONFLICT")
    void testRecordProgress_PostTerminalConflict() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        StepExecutionResultEntity existing = new StepExecutionResultEntity();
        existing.setInvocationId("inv-1");
        existing.setInvocationRevision(2L);
        existing.setStepIndex(1);
        existing.setExecutionSeq(1);
        existing.setStatus(StepExecutionStatus.PASSED);
        existing.setAction(ActionType.OPEN_URL);
        when(stepResultRepository.findByInvocationId("inv-1")).thenReturn(Optional.of(existing));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setInvocationId("inv-1");
        req.setInvocationRevision(3L);
        req.setStepIndex(1);
        req.setExecutionSeq(1);
        req.setAction("OPEN_URL");
        req.setStatus("FAILED");

        assertThatThrownBy(() -> dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1", req))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("Conflicting transition on already terminal invocation");
    }

    @Test
    @DisplayName("Phase 1 Invocation State Machine: Non-action structural node persists with nullable action and UNSUPPORTED_NODE_TYPE")
    void testRecordProgress_ControlNodeWithNullAction() {
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        when(assignmentRepository.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker("worker-1:inc-1");
        exec.setStatus(ExecutionStatus.RUNNING);
        exec.setClaimExpiresAt(Instant.now().plusSeconds(60));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));

        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setInvocationId("inv-ctrl-1");
        req.setInvocationRevision(1L);
        req.setNodeType("CONDITIONAL");
        req.setAuthoredNodeId("if-1");
        req.setExecutionPath("root/if[0]");
        req.setStepIndex(1);
        req.setExecutionSeq(1);
        req.setStepId("if-1");
        req.setStepName("If Logged In");
        req.setAction(null);
        req.setStatus("ERROR");
        req.setErrorCode("UNSUPPORTED_NODE_TYPE");

        AssignmentProgressResponseDto resp = dispatchService.recordAssignmentProgress("worker-1", "inc-1", "assign-1", req);

        assertThat(resp.isAccepted()).isTrue();
        org.mockito.ArgumentCaptor<StepExecutionResultEntity> captor = org.mockito.ArgumentCaptor.forClass(StepExecutionResultEntity.class);
        verify(stepResultRepository).save(captor.capture());
        StepExecutionResultEntity saved = captor.getValue();
        assertThat(saved.getAction()).isNull();
        assertThat(saved.getNodeType()).isEqualTo(com.openautomate.model.flow.NodeType.CONDITIONAL);
        assertThat(saved.getErrorCode()).isEqualTo("UNSUPPORTED_NODE_TYPE");
        assertThat(saved.getStatus()).isEqualTo(StepExecutionStatus.ERROR);
    }
}
