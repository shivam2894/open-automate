package com.openautomate.service.localagent;

import com.openautomate.controller.LocalAgentRuntimeController;
import com.openautomate.dto.grid.AssignmentHeartbeatRequestDto;
import com.openautomate.dto.grid.AssignmentHeartbeatResponseDto;
import com.openautomate.dto.localagent.PersonalAgentCancelAckRequestDto;
import com.openautomate.dto.localagent.PersonalAgentCancelAckResponseDto;
import com.openautomate.dto.localagent.PersonalAgentHeartbeatRequestDto;
import com.openautomate.dto.localagent.PersonalAgentHeartbeatResponseDto;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.ExecutionTarget;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.LocalAgentCredentialJpaRepository;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.LocalAgentCredentialEntity;
import com.openautomate.security.LocalAgentAuthenticationFilter;
import com.openautomate.security.LocalAgentPrincipal;
import com.openautomate.service.execution.ExecutionTargetResolver;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteExecutionResult;
import com.openautomate.model.suite.SuiteExecutionStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PersonalAgentPhase3LifecycleTest {

    @Mock
    private LocalAgentCredentialJpaRepository credentialRepository;
    @Mock
    private ExecutionWorkerJpaRepository workerRepository;
    @Mock
    private ExecutionJpaRepository executionRepository;
    @Mock
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    @Mock
    private ExecutionDispatchQueueJpaRepository queueRepository;

    private MutableClock clock;
    private PersonalAgentEligibilityService eligibilityService;
    private PersonalAgentLifecycleService lifecycleService;
    private PersonalAgentRecoveryService recoveryService;

    private final UUID ownerId = UUID.randomUUID();
    private final String workerId = "pa-worker-1";
    private final String incarnationId = "inc-1";

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        clock = new MutableClock(Instant.parse("2026-12-13T10:00:00Z"));
        eligibilityService = new PersonalAgentEligibilityService(credentialRepository, workerRepository, null, clock);
        lifecycleService = new PersonalAgentLifecycleService(
                workerRepository, credentialRepository, executionRepository, assignmentRepository, queueRepository, clock);
        recoveryService = new PersonalAgentRecoveryService(
                executionRepository, assignmentRepository, queueRepository, workerRepository, clock);
    }

    @Test
    void eligibilityRejectsRevokedOfflineFencedAndIncompatibleAgents() {
        LocalAgentCredentialEntity cred = activeCredential();
        ExecutionWorkerEntity worker = onlinePersonalWorker(clock.instant().minusSeconds(5));

        when(credentialRepository.findByWorkerIdAndOwnerUserId(workerId, ownerId)).thenReturn(Optional.of(cred));
        when(workerRepository.findAllByWorkerId(workerId)).thenReturn(List.of(worker));

        ExecutionTargetResolver resolver = new ExecutionTargetResolver(eligibilityService);
        ExecutionTargetResolver.ResolvedTarget resolved =
                resolver.resolve(ExecutionTarget.PERSONAL_AGENT, null, workerId, null, ownerId);
        assertEquals(ExecutionTarget.PERSONAL_AGENT, resolved.executionTarget());
        assertEquals(workerId, resolved.targetWorkerId());

        // Offline (>30s heartbeat)
        worker.setLastHeartbeatAt(clock.instant().minusSeconds(31));
        assertThrows(ResponseStatusException.class,
                () -> resolver.resolve(ExecutionTarget.PERSONAL_AGENT, null, workerId, null, ownerId));

        // Fenced
        worker.setLastHeartbeatAt(clock.instant());
        worker.setFenced(true);
        assertFalse(eligibilityService.isWorkerEligible(ownerId, workerId));

        // Incompatible protocolVersion
        worker.setFenced(false);
        worker.setMetadata("{\"agentVersion\":\"1.0.0\",\"protocolVersion\":\"2.0\"}");
        assertFalse(eligibilityService.isWorkerEligible(ownerId, workerId));

        // Revoked
        worker.setMetadata("{\"agentVersion\":\"1.0.0\",\"protocolVersion\":\"1.0\"}");
        cred.setRevokedAt(clock.instant());
        assertFalse(eligibilityService.isWorkerEligible(ownerId, workerId));
    }

    @Test
    void recoveryBoundaryEnforcesExact120sDeadlineForPreAndPostStart() {
        Instant t0 = clock.instant();

        // 1. Post-start RUNNING execution
        ExecutionEntity runningExec = new ExecutionEntity();
        runningExec.setId("exec-running");
        runningExec.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        runningExec.setStatus(ExecutionStatus.RUNNING);
        runningExec.setStartTime(t0);
        runningExec.setLastHeartbeatAt(t0);
        runningExec.setCurrentAssignmentId("asgn-running");
        runningExec.setClaimGeneration(2L);

        ExecutionWorkerAssignmentEntity runningAsgn = new ExecutionWorkerAssignmentEntity(
                "exec-running", workerId, incarnationId, 2L, 1);
        runningAsgn.setAssignmentId("asgn-running");
        runningAsgn.setStatus(AssignmentStatus.RUNNING);
        runningAsgn.setStartedAt(t0);
        runningAsgn.setLastHeartbeatAt(t0);

        when(executionRepository.findByIdForUpdate("exec-running")).thenReturn(Optional.of(runningExec));
        when(assignmentRepository.findByAssignmentIdForUpdate("asgn-running")).thenReturn(Optional.of(runningAsgn));
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId)).thenReturn(Optional.empty());
        when(queueRepository.findByExecutionId("exec-running")).thenReturn(Optional.empty());

        // At t0 + 119s -> NOT recovered
        assertFalse(recoveryService.recoverSingleIfExpired("exec-running", t0.plusSeconds(119)));
        assertEquals(ExecutionStatus.RUNNING, runningExec.getStatus());

        // At t0 + 120s -> RECOVERED to ERROR + WORKER_CRASH_OR_TIMEOUT
        assertTrue(recoveryService.recoverSingleIfExpired("exec-running", t0.plusSeconds(120)));
        assertEquals(ExecutionStatus.ERROR, runningExec.getStatus());
        assertEquals(PersonalAgentRecoveryService.FAILURE_CATEGORY_WORKER_CRASH_OR_TIMEOUT,
                runningExec.getFailureCategory());
        assertEquals(AssignmentStatus.FENCED, runningAsgn.getStatus());

        // Idempotent second sweep -> false
        assertFalse(recoveryService.recoverSingleIfExpired("exec-running", t0.plusSeconds(135)));

        // 2. Pre-start DISPATCHED (startedAt == null) at t0 + 120s -> CANCELLED, NOT WORKER_CRASH_OR_TIMEOUT
        ExecutionEntity dispatchedExec = new ExecutionEntity();
        dispatchedExec.setId("exec-dispatched");
        dispatchedExec.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        dispatchedExec.setStatus(ExecutionStatus.DISPATCHED);
        dispatchedExec.setLastHeartbeatAt(t0);
        dispatchedExec.setCurrentAssignmentId("asgn-dispatched");
        dispatchedExec.setClaimGeneration(2L);

        ExecutionWorkerAssignmentEntity dispatchedAsgn = new ExecutionWorkerAssignmentEntity(
                "exec-dispatched", workerId, incarnationId, 2L, 1);
        dispatchedAsgn.setAssignmentId("asgn-dispatched");
        dispatchedAsgn.setStatus(AssignmentStatus.ASSIGNED);
        dispatchedAsgn.setStartedAt(null);
        dispatchedAsgn.setLastHeartbeatAt(t0);

        when(executionRepository.findByIdForUpdate("exec-dispatched")).thenReturn(Optional.of(dispatchedExec));
        when(assignmentRepository.findByAssignmentIdForUpdate("asgn-dispatched")).thenReturn(Optional.of(dispatchedAsgn));
        when(queueRepository.findByExecutionId("exec-dispatched")).thenReturn(Optional.empty());

        assertTrue(recoveryService.recoverSingleIfExpired("exec-dispatched", t0.plusSeconds(120)));
        assertEquals(ExecutionStatus.CANCELLED, dispatchedExec.getStatus());
        assertNull(dispatchedExec.getFailureCategory());
        assertEquals(AssignmentStatus.FENCED, dispatchedAsgn.getStatus());
    }

    @Test
    void cancelAckEnforcesSingleUseIdempotencyAndFencing() {
        Instant t0 = clock.instant();
        String rawCancelAckToken = "cat_asgn1_secret";
        String tokenHash = sha256Hex(rawCancelAckToken);

        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-1");
        exec.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        exec.setStatus(ExecutionStatus.CANCEL_PENDING);
        exec.setStartTime(t0.minusSeconds(10));
        exec.setClaimGeneration(3L);
        exec.setClaimedByWorker(workerId + ":" + incarnationId);
        exec.setCurrentAssignmentId("asgn-1");

        ExecutionWorkerAssignmentEntity asgn = new ExecutionWorkerAssignmentEntity(
                "exec-1", workerId, incarnationId, 3L, 1);
        asgn.setAssignmentId("asgn-1");
        asgn.setStatus(AssignmentStatus.RUNNING);
        asgn.setCancelAckTokenHash(tokenHash);
        asgn.setCancelAckExpiresAt(t0.plusSeconds(120));

        when(assignmentRepository.findByAssignmentIdForUpdate("asgn-1")).thenReturn(Optional.of(asgn));
        when(executionRepository.findByIdForUpdate("exec-1")).thenReturn(Optional.of(exec));
        when(queueRepository.findByExecutionId("exec-1")).thenReturn(Optional.empty());
        when(workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId)).thenReturn(Optional.empty());

        PersonalAgentCancelAckRequestDto req = new PersonalAgentCancelAckRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId(incarnationId);
        req.setClaimGeneration(3L);
        req.setCleanupStatus("CLEANED");

        PersonalAgentCancelAckResponseDto first = lifecycleService.acknowledgeCancellation(
                workerId, incarnationId, "asgn-1", rawCancelAckToken, req);
        assertTrue(first.isAcknowledged());
        assertFalse(first.isIdempotentReplay());
        assertEquals("CANCELLED", first.getStatus());
        assertNotNull(asgn.getCancelAckConsumedAt());

        // Duplicate replay returns idempotent 200
        PersonalAgentCancelAckResponseDto replay = lifecycleService.acknowledgeCancellation(
                workerId, incarnationId, "asgn-1", rawCancelAckToken, req);
        assertTrue(replay.isAcknowledged());
        assertTrue(replay.isIdempotentReplay());

        // Already recovered to ERROR (cancelAckConsumedAt == null) -> 409 ASSIGNMENT_FENCED
        asgn.setCancelAckConsumedAt(null);
        exec.setStatus(ExecutionStatus.ERROR);
        assertThrows(StaleWorkerFencedException.class, () -> lifecycleService.acknowledgeCancellation(
                workerId, incarnationId, "asgn-1", rawCancelAckToken, req));
    }

    @Test
    void heartbeatAndDeregisterUpdateWorkerStateCleanly() {
        LocalAgentCredentialEntity cred = activeCredential();
        ExecutionWorkerEntity worker = onlinePersonalWorker(clock.instant().minusSeconds(10));

        when(credentialRepository.findByWorkerIdAndOwnerUserId(workerId, ownerId)).thenReturn(Optional.of(cred));
        when(workerRepository.findByWorkerIdAndWorkerIncarnationIdForUpdate(workerId, incarnationId))
                .thenReturn(Optional.of(worker));

        PersonalAgentHeartbeatRequestDto hbReq = new PersonalAgentHeartbeatRequestDto();
        hbReq.setWorkerIncarnationId(incarnationId);
        hbReq.setActiveConcurrency(1);
        PersonalAgentHeartbeatResponseDto hbResp = lifecycleService.heartbeat(workerId, incarnationId, ownerId, hbReq);

        assertTrue(hbResp.isAcknowledged());
        assertEquals(15, hbResp.getHeartbeatIntervalSeconds());
        assertEquals(90, hbResp.getLeaseTtlSeconds());
        assertEquals(120, hbResp.getRecoveryWindowSeconds());
        assertEquals(clock.instant(), worker.getLastHeartbeatAt());

        // Deregister transitions TERMINATED
        when(assignmentRepository.findByWorkerIdAndWorkerIncarnationIdAndStatusIn(any(), any(), any()))
                .thenReturn(List.of());
        lifecycleService.deregister(workerId, incarnationId, ownerId);
        assertEquals(WorkerStatus.TERMINATED, worker.getStatus());
        assertTrue(worker.isFenced());
    }

    @Test
    void cancelAckTokenFilterAllowsCancelAckOnlyAndControllerRejectsOnPoll() throws Exception {
        LocalAgentAuthService authService = mock(LocalAgentAuthService.class);
        LocalAgentPrincipal cancelAckPrincipal = new LocalAgentPrincipal(
                workerId, incarnationId, ownerId, "CANCEL_ACK_TOKEN");
        when(authService.authenticateCancelAckToken("cat_secret", workerId, "asgn-1", incarnationId))
                .thenReturn(new com.openautomate.security.LocalAgentAuthenticationToken(cancelAckPrincipal));

        LocalAgentAuthenticationFilter filter = new LocalAgentAuthenticationFilter(authService, null);
        MockHttpServletRequest req = new MockHttpServletRequest(
                "POST", "/api/v1/local-agents/runtime/" + workerId + "/assignments/asgn-1/cancel-ack");
        req.addHeader("X-Cancel-Ack-Token", "cat_secret");
        req.addHeader("X-Worker-Incarnation-Id", incarnationId);
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, new MockFilterChain());
        assertEquals(200, res.getStatus());
        assertNotNull(SecurityContextHolder.getContext().getAuthentication());

        // Runtime controller rejects CANCEL_ACK_TOKEN on /assignments/poll
        ExecutionDispatchService dispatchService = mock(ExecutionDispatchService.class);
        LocalAgentRuntimeController controller = new LocalAgentRuntimeController(
                lifecycleService, dispatchService, null, null, null, null, null, null, null);
        assertThrows(AccessDeniedException.class,
                () -> controller.pollAssignments(workerId, null, cancelAckPrincipal));
        assertThrows(AccessDeniedException.class,
                () -> controller.heartbeat(workerId, null, cancelAckPrincipal));
    }

    @Test
    void renewLeaseDoesNotDriftCancelPendingPersonalAgent() {
        Instant t0 = clock.instant();
        ExecutionEntity exec = new ExecutionEntity();
        exec.setId("exec-pa");
        exec.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
        exec.setStatus(ExecutionStatus.CANCEL_PENDING);
        exec.setClaimGeneration(2L);
        exec.setClaimedByWorker(workerId + ":" + incarnationId);
        exec.setClaimExpiresAt(t0.plusSeconds(90));
        exec.setLastHeartbeatAt(t0);

        ExecutionWorkerAssignmentEntity asgn = new ExecutionWorkerAssignmentEntity(
                "exec-pa", workerId, incarnationId, 2L, 1);
        asgn.setAssignmentId("asgn-pa");
        asgn.setStatus(AssignmentStatus.RUNNING);
        asgn.setLastHeartbeatAt(t0);
        asgn.setCancelAckExpiresAt(t0.plusSeconds(120));

        when(assignmentRepository.findByAssignmentId("asgn-pa")).thenReturn(Optional.of(asgn));
        when(executionRepository.findByIdForUpdate("exec-pa")).thenReturn(Optional.of(exec));
        when(executionRepository.isClaimLeaseValid("exec-pa")).thenReturn(true);

        ExecutionDispatchService dispatchService = new ExecutionDispatchService(
                queueRepository, assignmentRepository, workerRepository, null, executionRepository,
                null, new com.openautomate.config.OpenAutomateProperties(), null, null);

        AssignmentHeartbeatRequestDto hb = new AssignmentHeartbeatRequestDto();
        hb.setExecutionId("exec-pa");
        hb.setClaimGeneration(2L);
        hb.setWorkerIncarnationId(incarnationId);

        AssignmentHeartbeatResponseDto resp =
                dispatchService.renewAssignmentLease(workerId, incarnationId, "asgn-pa", hb);
        assertTrue(resp.isCancellationRequested());
        // Must NOT extend claimExpiresAt or advance lastHeartbeatAt
        assertEquals(t0.plusSeconds(90), exec.getClaimExpiresAt());
        assertEquals(t0, asgn.getLastHeartbeatAt());
        assertEquals(t0.plusSeconds(120), asgn.getCancelAckExpiresAt());
        verify(executionRepository, never()).renewClaimLeaseAtomic(any(), anyLong(), any(), anyInt());
    }

    private LocalAgentCredentialEntity activeCredential() {
        LocalAgentCredentialEntity cred = new LocalAgentCredentialEntity();
        cred.setWorkerId(workerId);
        cred.setOwnerUserId(ownerId);
        cred.setCredentialHash("hash");
        cred.setDisplayName("My Mac");
        return cred;
    }

    private ExecutionWorkerEntity onlinePersonalWorker(Instant heartbeatAt) {
        ExecutionWorkerEntity w = new ExecutionWorkerEntity(workerId, incarnationId, "mac.local", "macOS", "arm64");
        w.setWorkerScope("PERSONAL_AGENT");
        w.setOwnerUserId(ownerId);
        w.setStatus(WorkerStatus.ONLINE);
        w.setLastHeartbeatAt(heartbeatAt);
        w.setMetadata("{\"agentVersion\":\"1.0.0\",\"protocolVersion\":\"1.0\"}");
        return w;
    }

    private static String sha256Hex(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant initial) {
            this.instant = initial;
        }

        void advanceSeconds(long seconds) {
            this.instant = this.instant.plusSeconds(seconds);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
