package com.openautomate.service.localagent;

import com.openautomate.dto.localagent.LocalAgentRegisterRequest;
import com.openautomate.dto.localagent.PersonalAgentCancelAckRequestDto;
import com.openautomate.dto.localagent.PersonalAgentCancelAckResponseDto;
import com.openautomate.dto.localagent.PersonalAgentHeartbeatRequestDto;
import com.openautomate.dto.localagent.PersonalAgentHeartbeatResponseDto;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.LocalAgentCredentialJpaRepository;
import com.openautomate.repository.WorkerCapabilityJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.LocalAgentCredentialEntity;
import com.openautomate.repository.entity.WorkerCapabilityEntity;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Control Plane runtime lifecycle service for Personal Local Agents (Phase 3):
 * - 15s worker heartbeat & session lease extension
 * - Graceful deregistration
 * - Single-use, 5-tuple-verified, non-drifting /cancel-ack handling
 */
@Service
public class PersonalAgentLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(PersonalAgentLifecycleService.class);
    private static final String PERSONAL_AGENT_SCOPE = "PERSONAL_AGENT";

    private final ExecutionWorkerJpaRepository workerRepository;
    private final LocalAgentCredentialJpaRepository credentialRepository;
    private final ExecutionJpaRepository executionRepository;
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionDispatchQueueJpaRepository queueRepository;
    private final Clock clock;

    @Autowired(required = false)
    private WorkerCapabilityJpaRepository capabilityRepository;

    @Autowired(required = false)
    private ObjectMapper objectMapper;

    @Value("${openautomate.local-agent.session-ttl-seconds:1800}")
    private long sessionTtlSeconds = 1800L;

    @Value("${openautomate.local-agent.keyset.server-sequence:1}")
    private long serverKeysetSequence = 1L;

    @Value("${openautomate.local-agent.keyset.server-min-sequence:1}")
    private long serverMinKeysetSequence = 1L;

    @Value("${openautomate.local-agent.keyset.server-payload-digest:}")
    private String serverKeysetPayloadDigest = "";

    @Autowired
    public PersonalAgentLifecycleService(
            ExecutionWorkerJpaRepository workerRepository,
            LocalAgentCredentialJpaRepository credentialRepository,
            ExecutionJpaRepository executionRepository,
            ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            ExecutionDispatchQueueJpaRepository queueRepository,
            @Autowired(required = false) Clock clock) {
        this.workerRepository = workerRepository;
        this.credentialRepository = credentialRepository;
        this.executionRepository = executionRepository;
        this.assignmentRepository = assignmentRepository;
        this.queueRepository = queueRepository;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    @Transactional
    public PersonalAgentHeartbeatResponseDto heartbeat(
            String workerId,
            String incarnationId,
            UUID ownerUserId,
            PersonalAgentHeartbeatRequestDto request) {

        LocalAgentCredentialEntity cred = credentialRepository.findByWorkerIdAndOwnerUserId(workerId, ownerUserId)
                .orElseThrow(() -> new BadCredentialsException("Personal Agent credential not found"));
        if (cred.getRevokedAt() != null) {
            throw new BadCredentialsException("Personal Agent has been revoked");
        }

        ExecutionWorkerEntity worker = workerRepository
                .findByWorkerIdAndWorkerIncarnationIdForUpdate(workerId, incarnationId)
                .orElseThrow(() -> new BadCredentialsException("Personal Agent incarnation not found"));

        if (!PERSONAL_AGENT_SCOPE.equals(worker.getWorkerScope())
                || !Objects.equals(ownerUserId, worker.getOwnerUserId())
                || worker.isFenced()
                || worker.getStatus() == WorkerStatus.TERMINATED) {
            throw new BadCredentialsException("Personal Agent incarnation is fenced or terminated");
        }

        Instant now = clock.instant();
        worker.setLastHeartbeatAt(now);
        worker.setUpdatedAt(now);
        worker.setSessionTokenExpiresAt(now.plusSeconds(sessionTtlSeconds));
        if (request != null && request.getActiveConcurrency() != null) {
            int active = Math.max(0, request.getActiveConcurrency());
            worker.setActiveConcurrency(active);
            worker.setStatus(active >= worker.getMaxConcurrency() ? WorkerStatus.BUSY : WorkerStatus.ONLINE);
        } else if (worker.getStatus() == WorkerStatus.REGISTERED || worker.getStatus() == WorkerStatus.OFFLINE) {
            worker.setStatus(worker.getActiveConcurrency() >= worker.getMaxConcurrency()
                    ? WorkerStatus.BUSY : WorkerStatus.ONLINE);
        }
        if (request != null && request.getCapabilities() != null) {
            syncCapabilities(worker, request.getAgentVersion(), request.getProtocolVersion(), request.getCapabilities());
        }
        workerRepository.save(worker);

        PersonalAgentHeartbeatResponseDto resp = new PersonalAgentHeartbeatResponseDto();
        resp.setAcknowledged(true);
        resp.setServerTime(now);
        resp.setSessionExpiresAt(worker.getSessionTokenExpiresAt());
        resp.setHeartbeatIntervalSeconds(15);
        resp.setLeaseTtlSeconds(90);
        resp.setRecoveryWindowSeconds(120);
        resp.setServerKeysetSequence(serverKeysetSequence);
        resp.setServerMinKeysetSequence(serverMinKeysetSequence);
        if (serverKeysetPayloadDigest != null && !serverKeysetPayloadDigest.isBlank()) {
            resp.setServerKeysetPayloadDigest(serverKeysetPayloadDigest);
        }
        return resp;
    }

    @Transactional
    public void deregister(String workerId, String incarnationId, UUID ownerUserId) {
        ExecutionWorkerEntity worker = workerRepository
                .findByWorkerIdAndWorkerIncarnationIdForUpdate(workerId, incarnationId)
                .orElseThrow(() -> new BadCredentialsException("Personal Agent incarnation not found"));

        if (!PERSONAL_AGENT_SCOPE.equals(worker.getWorkerScope())
                || !Objects.equals(ownerUserId, worker.getOwnerUserId())) {
            throw new AccessDeniedException("Worker identity does not match owner");
        }

        Instant now = clock.instant();
        worker.setStatus(WorkerStatus.TERMINATED);
        worker.setTerminatedAt(now);
        worker.setFenced(true);
        worker.setSessionTokenHash(null);
        worker.setSessionTokenExpiresAt(null);
        worker.setActiveConcurrency(0);
        worker.setUpdatedAt(now);
        workerRepository.save(worker);

        String workerIdentity = workerId + ":" + incarnationId;
        List<ExecutionWorkerAssignmentEntity> activeAssignments = assignmentRepository
                .findByWorkerIdAndWorkerIncarnationIdAndStatusIn(
                        workerId, incarnationId,
                        List.of(AssignmentStatus.ASSIGNED, AssignmentStatus.RUNNING));

        for (ExecutionWorkerAssignmentEntity asgn : activeAssignments) {
            executionRepository.findByIdForUpdate(asgn.getExecutionId()).ifPresent(exec -> {
                if (exec.getStatus().isTerminal() || !Objects.equals(exec.getClaimedByWorker(), workerIdentity)) {
                    return;
                }
                if (exec.getStatus() == ExecutionStatus.DISPATCHED && asgn.getStartedAt() == null) {
                    exec.setStatus(ExecutionStatus.CANCELLED);
                    exec.setCleanupStatus("NOT_STARTED");
                    exec.setEndTime(now);
                    exec.setDurationMs(0L);
                    exec.setErrorMessage("Personal Agent deregistered before execution started");
                } else {
                    exec.setStatus(ExecutionStatus.ERROR);
                    exec.setFailureCategory("WORKER_CRASH_OR_TIMEOUT");
                    exec.setCleanupStatus("AGENT_DEREGISTERED");
                    exec.setEndTime(now);
                    exec.setDurationMs(exec.getStartTime() != null
                            ? Math.max(0L, Duration.between(exec.getStartTime(), now).toMillis()) : 0L);
                    exec.setErrorMessage("Personal Agent deregistered during active execution");
                }
                exec.setClaimGeneration(exec.getClaimGeneration() + 1);
                exec.setClaimExpiresAt(null);
                executionRepository.save(exec);

                queueRepository.findByExecutionId(exec.getId()).ifPresent(q -> {
                    q.setStatus(DispatchQueueStatus.DEAD_LETTER);
                    queueRepository.save(q);
                });
            });

            asgn.setStatus(AssignmentStatus.FENCED);
            asgn.setCompletedAt(now);
            asgn.setUploadTokenRevoked(true);
            asgn.setErrorSummary("Personal Agent deregistered");
            assignmentRepository.save(asgn);
        }

        log.info("Personal Agent [{}] incarnation [{}] deregistered gracefully", workerId, incarnationId);
    }

    @Transactional
    public PersonalAgentCancelAckResponseDto acknowledgeCancellation(
            String workerId,
            String incarnationIdFromPrincipal,
            String assignmentId,
            String rawCancelAckTokenHeader,
            PersonalAgentCancelAckRequestDto request) {

        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentIdForUpdate(assignmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Assignment not found: " + assignmentId));

        String effectiveIncarnationId = request.getWorkerIncarnationId() != null
                ? request.getWorkerIncarnationId().trim()
                : incarnationIdFromPrincipal;

        // 5-tuple check: assignmentId, executionId, workerId, workerIncarnationId, claimGeneration
        if (!Objects.equals(workerId, assignment.getWorkerId())
                || !Objects.equals(effectiveIncarnationId, assignment.getWorkerIncarnationId())
                || (incarnationIdFromPrincipal != null && !Objects.equals(incarnationIdFromPrincipal, effectiveIncarnationId))
                || (request.getExecutionId() != null && !request.getExecutionId().isBlank()
                    && !Objects.equals(request.getExecutionId().trim(), assignment.getExecutionId()))) {
            throw new StaleWorkerFencedException(
                    "ASSIGNMENT_FENCED: cancel-ack identity/5-tuple mismatch for assignment " + assignmentId);
        }

        if (rawCancelAckTokenHeader != null && !rawCancelAckTokenHeader.isBlank()) {
            String expectedHash = assignment.getCancelAckTokenHash();
            String actualHash = sha256Hex(rawCancelAckTokenHeader.trim());
            if (expectedHash == null || !MessageDigest.isEqual(
                    expectedHash.getBytes(StandardCharsets.UTF_8),
                    actualHash.getBytes(StandardCharsets.UTF_8))) {
                throw new BadCredentialsException("Invalid X-Cancel-Ack-Token for assignment " + assignmentId);
            }
        }

        ExecutionEntity execution = executionRepository.findByIdForUpdate(assignment.getExecutionId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Execution not found: " + assignment.getExecutionId()));

        String expectedWorkerIdentity = workerId + ":" + effectiveIncarnationId;
        if (execution.getClaimGeneration() != request.getClaimGeneration()
                || !Objects.equals(execution.getClaimedByWorker(), expectedWorkerIdentity)
                || !Objects.equals(assignmentId, execution.getCurrentAssignmentId())) {
            throw new StaleWorkerFencedException(
                    execution.getId(), request.getClaimGeneration(), execution.getClaimGeneration());
        }

        // Idempotent duplicate /cancel-ack after already consumed
        if (assignment.getCancelAckConsumedAt() != null && execution.getStatus().isTerminal()) {
            return new PersonalAgentCancelAckResponseDto(
                    true,
                    true,
                    assignmentId,
                    execution.getId(),
                    execution.getStatus().name(),
                    assignment.getCancelAckConsumedAt(),
                    "Cancellation already acknowledged (idempotent replay)");
        }

        // Already terminal without cancel-ack consumption (e.g., 120s recovery already marked ERROR or PASSED/FAILED)
        if (execution.getStatus().isTerminal()) {
            throw new StaleWorkerFencedException(
                    "ASSIGNMENT_FENCED: execution " + execution.getId()
                            + " already finalized as " + execution.getStatus());
        }

        if (execution.getStatus() != ExecutionStatus.CANCEL_PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Execution " + execution.getId() + " is not in CANCEL_PENDING state (current: "
                            + execution.getStatus() + ")");
        }

        Instant now = clock.instant();
        if (assignment.getCancelAckExpiresAt() != null && !now.isBefore(assignment.getCancelAckExpiresAt())) {
            throw new StaleWorkerFencedException(
                    "ASSIGNMENT_FENCED: cancel-ack window expired at " + assignment.getCancelAckExpiresAt());
        }

        ExecutionStatus targetStatus = resolveCancelAckOutcome(request.getTerminalOutcome());
        execution.setStatus(targetStatus);
        execution.setCleanupStatus(
                request.getCleanupStatus() != null && !request.getCleanupStatus().isBlank()
                        ? request.getCleanupStatus().trim()
                        : "CLEANED");
        execution.setEndTime(now);
        execution.setDurationMs(execution.getStartTime() != null
                ? Math.max(0L, Duration.between(execution.getStartTime(), now).toMillis())
                : 0L);
        if (targetStatus == ExecutionStatus.ERROR) {
            execution.setFailureCategory(
                    request.getFailureCategory() != null && !request.getFailureCategory().isBlank()
                            ? request.getFailureCategory().trim()
                            : "AGENT_EXECUTION_ERROR");
            if (request.getErrorMessage() != null && !request.getErrorMessage().isBlank()) {
                execution.setErrorMessage(request.getErrorMessage());
            }
        } else if (targetStatus == ExecutionStatus.FAILED
                && request.getErrorMessage() != null && !request.getErrorMessage().isBlank()) {
            execution.setErrorMessage(request.getErrorMessage());
        }
        execution.setClaimExpiresAt(null);
        executionRepository.save(execution);

        assignment.setCancelAckConsumedAt(now);
        assignment.setStatus(targetStatus == ExecutionStatus.CANCELLED
                ? AssignmentStatus.CANCELLED
                : AssignmentStatus.FAILED);
        assignment.setCompletedAt(now);
        assignment.setUploadTokenRevoked(true);
        assignmentRepository.save(assignment);

        queueRepository.findByExecutionId(execution.getId()).ifPresent(q -> {
            q.setStatus(targetStatus == ExecutionStatus.CANCELLED
                    ? DispatchQueueStatus.CANCELLED
                    : DispatchQueueStatus.DEAD_LETTER);
            queueRepository.save(q);
        });

        workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, effectiveIncarnationId).ifPresent(w -> {
            w.setActiveConcurrency(Math.max(0, w.getActiveConcurrency() - 1));
            if (w.getStatus() == WorkerStatus.BUSY && w.getActiveConcurrency() < w.getMaxConcurrency()) {
                w.setStatus(WorkerStatus.ONLINE);
            }
            workerRepository.save(w);
        });

        log.info("Personal Agent cancel-ack accepted for execution [{}] assignment [{}] -> {}",
                execution.getId(), assignmentId, targetStatus);

        return new PersonalAgentCancelAckResponseDto(
                true,
                false,
                assignmentId,
                execution.getId(),
                targetStatus.name(),
                now,
                "Cancellation acknowledged");
    }

    private ExecutionStatus resolveCancelAckOutcome(String terminalOutcome) {
        if (terminalOutcome == null || terminalOutcome.isBlank()) {
            return ExecutionStatus.CANCELLED;
        }
        return switch (terminalOutcome.trim().toUpperCase()) {
            case "FAILED" -> ExecutionStatus.FAILED;
            case "ERROR" -> ExecutionStatus.ERROR;
            case "CANCELLED" -> ExecutionStatus.CANCELLED;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unsupported cancel-ack terminalOutcome: " + terminalOutcome);
        };
    }

    private static String sha256Hex(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @SuppressWarnings("unchecked")
    private void syncCapabilities(
            ExecutionWorkerEntity worker,
            String agentVersion,
            String protocolVersion,
            List<LocalAgentRegisterRequest.BrowserCapabilityDto> capabilities) {
        ObjectMapper mapper = objectMapper != null ? objectMapper : JsonMapper.builder().build();
        try {
            java.util.Map<String, Object> meta = new java.util.LinkedHashMap<>();
            if (worker.getMetadata() != null && !worker.getMetadata().isBlank()) {
                java.util.Map<String, Object> existing = mapper.readValue(worker.getMetadata(), java.util.Map.class);
                if (existing != null) {
                    meta.putAll(existing);
                }
            }
            if (agentVersion != null && !agentVersion.isBlank()) {
                meta.put("agentVersion", agentVersion);
            }
            if (protocolVersion != null && !protocolVersion.isBlank()) {
                meta.put("protocolVersion", protocolVersion);
            }
            meta.put("capabilities", capabilities);
            worker.setMetadata(mapper.writeValueAsString(meta));
        } catch (Exception ignored) {
        }

        if (capabilityRepository == null) {
            return;
        }
        java.util.Set<String> incomingKeys = new java.util.LinkedHashSet<>();
        for (LocalAgentRegisterRequest.BrowserCapabilityDto capDto : capabilities) {
            if (capDto == null || capDto.getBrowserEngine() == null || capDto.getBrowserEngine().isBlank()) {
                continue;
            }
            try {
                BrowserEngine engine = BrowserEngine.valueOf(capDto.getBrowserEngine().trim().toUpperCase(java.util.Locale.ROOT));
                String ver = capDto.getBrowserVersion() != null && !capDto.getBrowserVersion().isBlank()
                        ? capDto.getBrowserVersion().trim() : "playwright";
                incomingKeys.add(engine.name() + ":" + ver);
            } catch (IllegalArgumentException ignored) {
            }
        }
        List<WorkerCapabilityEntity> existingCaps =
                capabilityRepository.findByWorkerIdAndWorkerIncarnationId(worker.getWorkerId(), worker.getWorkerIncarnationId());
        java.util.Set<String> existingKeys = new java.util.LinkedHashSet<>();
        for (WorkerCapabilityEntity c : existingCaps) {
            if (c.getBrowserEngine() != null) {
                existingKeys.add(c.getBrowserEngine().name() + ":" + (c.getBrowserVersion() != null ? c.getBrowserVersion() : "playwright"));
            }
        }
        if (incomingKeys.equals(existingKeys)) {
            return;
        }
        capabilityRepository.deleteByWorkerIdAndWorkerIncarnationId(worker.getWorkerId(), worker.getWorkerIncarnationId());
        capabilityRepository.flush();
        for (LocalAgentRegisterRequest.BrowserCapabilityDto capDto : capabilities) {
            if (capDto == null || capDto.getBrowserEngine() == null || capDto.getBrowserEngine().isBlank()) {
                continue;
            }
            try {
                BrowserEngine engine = BrowserEngine.valueOf(capDto.getBrowserEngine().trim().toUpperCase(java.util.Locale.ROOT));
                String ver = capDto.getBrowserVersion() != null && !capDto.getBrowserVersion().isBlank()
                        ? capDto.getBrowserVersion().trim() : "playwright";
                WorkerCapabilityEntity capEntity = new WorkerCapabilityEntity(
                        worker.getWorkerId(),
                        worker.getWorkerIncarnationId(),
                        engine,
                        engine.name().toLowerCase(java.util.Locale.ROOT),
                        ver,
                        "1.49.0"
                );
                capEntity.setSupportsHeadless(true);
                capEntity.setSupportsHeaded(true);
                capabilityRepository.save(capEntity);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }
}
