package com.openautomate.service.grid;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.grid.*;
import com.openautomate.exception.DatabaseClockUnavailableException;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.exception.StaleWorkerFencedException;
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
import com.openautomate.repository.entity.WorkerCapabilityEntity;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.repository.StepExecutionResultJpaRepository;
import com.openautomate.repository.entity.StepExecutionResultEntity;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service managing decentralized execution queue dispatching, atomic task claiming via
 * PostgreSQL SELECT ... FOR UPDATE SKIP LOCKED, assignment acknowledgment, and claim lease renewal.
 */
@Service
public class ExecutionDispatchService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionDispatchService.class);

    private final ExecutionDispatchQueueJpaRepository queueRepository;
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionWorkerJpaRepository workerRepository;
    private final WorkerCapabilityJpaRepository capabilityRepository;
    private final ExecutionJpaRepository executionRepository;
    private final StepExecutionResultJpaRepository stepResultRepository;
    private final OpenAutomateProperties properties;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.execution.ExecutionReportFilesystemService reportFilesystemService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.telemetry.PlaywrightStepMetricsService stepMetricsService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.telemetry.PlatformExecutionMetricsService platformExecutionMetricsService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.websocket.ExecutionPubSubBridge executionPubSubBridge;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.repository.ExecutionArtifactJpaRepository artifactRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.storage.ArtifactStorageService artifactStorageService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.repository.ElementFingerprintJpaRepository elementFingerprintRepository;

    public void setElementFingerprintRepository(
            com.openautomate.repository.ElementFingerprintJpaRepository elementFingerprintRepository) {
        this.elementFingerprintRepository = elementFingerprintRepository;
    }

    public ExecutionDispatchService(ExecutionDispatchQueueJpaRepository queueRepository,
                                    ExecutionWorkerAssignmentJpaRepository assignmentRepository,
                                    ExecutionWorkerJpaRepository workerRepository,
                                    WorkerCapabilityJpaRepository capabilityRepository,
                                    ExecutionJpaRepository executionRepository,
                                    @org.springframework.beans.factory.annotation.Autowired(required = false) StepExecutionResultJpaRepository stepResultRepository,
                                    OpenAutomateProperties properties,
                                    @org.springframework.beans.factory.annotation.Autowired(required = false) SecurityAuditService auditService,
                                    @org.springframework.beans.factory.annotation.Autowired(required = false) ObjectMapper objectMapper) {
        this.queueRepository = queueRepository;
        this.assignmentRepository = assignmentRepository;
        this.workerRepository = workerRepository;
        this.capabilityRepository = capabilityRepository;
        this.executionRepository = executionRepository;
        this.stepResultRepository = stepResultRepository;
        this.properties = properties;
        this.auditService = auditService;
        this.objectMapper = objectMapper != null ? objectMapper : JsonMapper.builder().findAndAddModules().build();
    }

    /**
     * Checks if there are active (ONLINE or BUSY) workers currently connected to the cluster.
     */
    public boolean hasActiveWorkers() {
        if (properties != null && properties.getGrid() != null && !properties.getGrid().isEnabled()) {
            return false;
        }
        if (workerRepository == null) {
            return false;
        }
        java.time.Instant cutoff = java.time.Instant.now().minusSeconds(30);
        List<ExecutionWorkerEntity> online = workerRepository.findAllByStatus(WorkerStatus.ONLINE);
        if (online != null && online.stream().anyMatch(w -> !w.isFenced() && (w.getLastHeartbeatAt() != null && w.getLastHeartbeatAt().isAfter(cutoff)))) {
            return true;
        }
        List<ExecutionWorkerEntity> busy = workerRepository.findAllByStatus(WorkerStatus.BUSY);
        return busy != null && busy.stream().anyMatch(w -> !w.isFenced() && (w.getLastHeartbeatAt() != null && w.getLastHeartbeatAt().isAfter(cutoff)));
    }

    void setEntityManager(jakarta.persistence.EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * Enqueues an execution for distributed grid dispatch.
     * Guaranteed idempotent: if already enqueued, returns the existing record.
     */
    @Transactional
    public ExecutionDispatchQueueEntity enqueueExecution(String executionId, String projectId, String suiteExecutionId,
                                                          int priority, BrowserEngine requiredEngine, String channel,
                                                          ExecutionAssignmentPackage payload) {
        return enqueueExecution(
                executionId,
                projectId,
                suiteExecutionId,
                priority,
                requiredEngine,
                channel,
                payload,
                "SHARED_GRID",
                null,
                null);
    }

    @Transactional
    public ExecutionDispatchQueueEntity enqueueExecution(String executionId, String projectId, String suiteExecutionId,
                                                          int priority, BrowserEngine requiredEngine, String channel,
                                                          ExecutionAssignmentPackage payload,
                                                          String targetScope, java.util.UUID targetOwnerUserId,
                                                          String targetWorkerId) {
        Optional<ExecutionDispatchQueueEntity> existingOpt = queueRepository.findByExecutionId(executionId);
        if (existingOpt.isPresent()) {
            return existingOpt.get();
        }

        ExecutionAssignmentPackage effectivePayload = payload != null ? payload : new ExecutionAssignmentPackage();
        if (effectivePayload.getTraceparent() == null || effectivePayload.getTraceparent().isBlank()) {
            io.opentelemetry.api.trace.SpanContext currentCtx = io.opentelemetry.api.trace.Span.current().getSpanContext();
            if (currentCtx.isValid()) {
                effectivePayload.setTraceparent(com.openautomate.telemetry.W3cTraceContext.format(
                        currentCtx.getTraceId(), currentCtx.getSpanId(), currentCtx.isSampled()));
            }
        }

        String serializedPayload;
        try {
            serializedPayload = objectMapper.writeValueAsString(effectivePayload);
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Failed to serialize execution assignment payload", e);
        }

        ExecutionDispatchQueueEntity queueEntity = new ExecutionDispatchQueueEntity(
                executionId,
                projectId,
                requiredEngine != null ? requiredEngine : BrowserEngine.CHROMIUM,
                serializedPayload
        );
        String effectiveScope = (targetScope != null && !targetScope.isBlank()) ? targetScope : "SHARED_GRID";
        queueEntity.setSuiteExecutionId(suiteExecutionId);
        queueEntity.setPriority(priority);
        queueEntity.setRequiredBrowserChannel(channel);
        queueEntity.setStatus(DispatchQueueStatus.QUEUED);
        queueEntity.setTargetScope(effectiveScope);
        queueEntity.setTargetOwnerUserId(targetOwnerUserId);
        queueEntity.setTargetWorkerId(targetWorkerId);
        queueEntity.setAttempts(0);
        queueEntity.setMaxAttempts("PERSONAL_AGENT".equals(effectiveScope) ? 1 : 3);
        queueEntity.setEnqueuedAt(Instant.now());
        queueEntity.setNextVisibleAt(Instant.now());

        ExecutionDispatchQueueEntity saved = queueRepository.save(queueEntity);

        // Ensure execution record reflects QUEUED status
        executionRepository.findById(executionId).ifPresent(exec -> {
            exec.setStatus(ExecutionStatus.QUEUED);
            executionRepository.save(exec);
        });

        log.info("Execution [{}] enqueued for grid dispatch with priority {} (engine: {})",
                executionId, priority, requiredEngine);

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "GRID_TASK_ENQUEUED",
                    null,
                    "system:worker-grid",
                    null,
                    "execution-dispatcher",
                    Map.of("executionId", executionId, "projectId", projectId, "queueId", saved.getQueueId(), "engine", String.valueOf(requiredEngine))
            );
        }

        return saved;
    }

    /**
     * Polls the dispatch queue and atomically claims the highest-priority eligible execution task
     * using PostgreSQL SELECT ... FOR UPDATE SKIP LOCKED.
     */
    @Transactional
    public WorkerAssignmentPollResponseDto pollAndClaimAssignment(String workerId, String workerIncarnationId,
                                                                   WorkerAssignmentPollRequestDto request) {
        return pollAndClaimAssignmentInternal(workerId, workerIncarnationId, request, false, null);
    }

    @Transactional
    public WorkerAssignmentPollResponseDto pollAndClaimPersonalAgentAssignment(
            String workerId, String workerIncarnationId, UUID ownerUserId,
            WorkerAssignmentPollRequestDto request) {
        return pollAndClaimAssignmentInternal(workerId, workerIncarnationId, request, true, ownerUserId);
    }

    private WorkerAssignmentPollResponseDto pollAndClaimAssignmentInternal(
            String workerId, String workerIncarnationId,
            WorkerAssignmentPollRequestDto request, boolean personalAgent, UUID ownerUserId) {
        // 1. Validate worker registry status
        Optional<ExecutionWorkerEntity> workerOpt = workerRepository
                .findByWorkerIdAndWorkerIncarnationId(workerId, workerIncarnationId);

        if (workerOpt.isEmpty()) {
            log.warn("Poll rejected: worker [{}] incarnation [{}] not found in registry.", workerId, workerIncarnationId);
            throw new BadCredentialsException("Worker incarnation not registered or invalidated.");
        }

        ExecutionWorkerEntity worker = workerOpt.get();
        if (personalAgent) {
            if (!"PERSONAL_AGENT".equals(worker.getWorkerScope())
                    || ownerUserId == null
                    || !ownerUserId.equals(worker.getOwnerUserId())
                    || worker.isFenced()) {
                throw new AccessDeniedException("Worker is not an eligible Personal Agent for this owner.");
            }
        }
        if (worker.getStatus() == WorkerStatus.TERMINATED) {
            log.warn("Poll rejected: worker [{}] incarnation [{}] is TERMINATED.", workerId, workerIncarnationId);
            throw new BadCredentialsException("Worker incarnation has been terminated.");
        }

        if (worker.getStatus() == WorkerStatus.OFFLINE) {
            log.warn("Poll rejected: worker [{}] is OFFLINE.", workerId);
            throw new BadCredentialsException("Worker status is offline; re-registration required.");
        }

        if (worker.getStatus() == WorkerStatus.DRAINING) {
            log.info("Worker [{}] is DRAINING; returning empty poll with drain indication.", workerId);
            return WorkerAssignmentPollResponseDto.empty(10, true);
        }

        // 2. Concurrency accounting check
        int activeConcurrency = worker.getActiveConcurrency();
        int maxConcurrency = worker.getMaxConcurrency();
        if (activeConcurrency >= maxConcurrency) {
            log.debug("Worker [{}] at maximum capacity ({}/{}); skipping claim.", workerId, activeConcurrency, maxConcurrency);
            return WorkerAssignmentPollResponseDto.empty(5, false);
        }

        // 3. Resolve eligible browser engines
        List<WorkerCapabilityEntity> capabilities = capabilityRepository
                .findByWorkerIdAndWorkerIncarnationId(workerId, workerIncarnationId);

        Set<String> supportedEngines = capabilities.stream()
                .map(c -> c.getBrowserEngine().name().toUpperCase(Locale.ROOT))
                .collect(Collectors.toSet());

        if (request != null && request.getSupportedEngines() != null && !request.getSupportedEngines().isEmpty()) {
            Set<String> reqEngines = request.getSupportedEngines().stream()
                    .map(e -> e.trim().toUpperCase(Locale.ROOT))
                    .collect(Collectors.toSet());
            supportedEngines.retainAll(reqEngines);
        }

        if (supportedEngines.isEmpty()) {
            // Default to CHROMIUM if capabilities query returned empty
            supportedEngines = Set.of(BrowserEngine.CHROMIUM.name());
        }

        // 4. Atomic PostgreSQL SKIP LOCKED query
        Optional<ExecutionDispatchQueueEntity> claimedQueueItemOpt = personalAgent
                ? queueRepository.claimNextPersonalAgentTask(ownerUserId, workerId, supportedEngines)
                : queueRepository.claimNextEligibleTask(supportedEngines);

        if (claimedQueueItemOpt.isEmpty()) {
            return WorkerAssignmentPollResponseDto.empty(2, false);
        }

        ExecutionDispatchQueueEntity queueItem = claimedQueueItemOpt.get();
        String executionId = queueItem.getExecutionId();

        // 5. Verify and update ExecutionEntity ownership under pessimistic row lock
        Optional<ExecutionEntity> execOpt = executionRepository.findByIdForUpdate(executionId);
        if (execOpt.isEmpty()) {
            log.error("Corrupt queue state: execution [{}] not found for queue item [{}]", executionId, queueItem.getQueueId());
            queueItem.setStatus(DispatchQueueStatus.DEAD_LETTER);
            queueRepository.save(queueItem);
            return WorkerAssignmentPollResponseDto.empty(1, false);
        }

        ExecutionEntity execution = execOpt.get();

        // Check if execution was cancelled while in queue
        if (execution.getStatus() == ExecutionStatus.CANCELLED || execution.getCancellationRequestedAt() != null) {
            log.info("Execution [{}] was cancelled before claim; marking queue item as CANCELLED.", executionId);
            queueItem.setStatus(DispatchQueueStatus.CANCELLED);
            queueRepository.save(queueItem);
            return WorkerAssignmentPollResponseDto.empty(1, false);
        }

        Instant now = getAuthoritativeDatabaseTime();
        int leaseSeconds = personalAgent
                ? 90
                : (properties.getGrid() != null ? properties.getGrid().getSessionTokenTtlSeconds() : 30);
        Instant leaseExpiresAt = now.plusSeconds(leaseSeconds);

        long newGeneration = execution.getClaimGeneration() + 1;
        String workerIdentity = workerId + ":" + workerIncarnationId;
        String assignmentId = "asgn-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);

        execution.setClaimGeneration(newGeneration);
        execution.setClaimedByWorker(workerIdentity);
        execution.setCurrentAssignmentId(assignmentId);
        execution.setStatus(personalAgent ? ExecutionStatus.DISPATCHED : ExecutionStatus.RUNNING);
        execution.setClaimExpiresAt(leaseExpiresAt);
        execution.setLastHeartbeatAt(now);
        executionRepository.save(execution);

        // 6. Update Queue Record
        queueItem.setStatus(DispatchQueueStatus.CLAIMED);
        queueItem.setAttempts(queueItem.getAttempts() + 1);
        queueItem.setAssignedWorkerId(workerId);
        queueItem.setAssignedWorkerIncarnationId(workerIncarnationId);
        queueItem.setAssignedAt(now);
        queueRepository.save(queueItem);

        // 7. Create Historical Assignment Ledger Record & bind Artifact Upload Token
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity(
                executionId,
                workerId,
                workerIncarnationId,
                newGeneration,
                queueItem.getAttempts()
        );
        assignment.setAssignmentId(assignmentId);
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        assignment.setAssignedAt(now);
        assignment.setLastHeartbeatAt(now);

        String artifactUploadToken = "aut_" + assignmentId + "_" + UUID.randomUUID().toString().replace("-", "");
        String tokenHash = computeSha256Hex(artifactUploadToken);
        assignment.setUploadTokenHash(tokenHash);
        assignment.setUploadTokenExpiresAt(leaseExpiresAt.plusSeconds(300));
        assignment.setUploadTokenRevoked(false);

        String cancelAckToken = null;
        if (personalAgent) {
            cancelAckToken = "cat_" + assignmentId + "_" + UUID.randomUUID().toString().replace("-", "");
            assignment.setCancelAckTokenHash(computeSha256Hex(cancelAckToken));
        }
        assignmentRepository.save(assignment);

        // 8. Update Worker Active Concurrency
        worker.setActiveConcurrency(activeConcurrency + 1);
        if (worker.getActiveConcurrency() >= worker.getMaxConcurrency() && worker.getStatus() == WorkerStatus.ONLINE) {
            worker.setStatus(WorkerStatus.BUSY);
        }
        workerRepository.save(worker);

        // 9. Construct Assignment Package

        ExecutionAssignmentPackage assignmentPackage;
        try {
            assignmentPackage = objectMapper.readValue(queueItem.getPayload(), ExecutionAssignmentPackage.class);
        } catch (Exception e) {
            log.warn("Failed to deserialize original payload for execution [{}], creating empty package: {}", executionId, e.getMessage());
            assignmentPackage = new ExecutionAssignmentPackage();
        }

        assignmentPackage.setAssignmentId(assignmentId);
        assignmentPackage.setExecutionId(executionId);
        assignmentPackage.setSuiteExecutionId(queueItem.getSuiteExecutionId());
        assignmentPackage.setProjectId(queueItem.getProjectId());
        assignmentPackage.setClaimGeneration(newGeneration);
        assignmentPackage.setLeaseExpiresAt(leaseExpiresAt);
        assignmentPackage.setArtifactUploadToken(artifactUploadToken);
        if (cancelAckToken != null) {
            assignmentPackage.setCancelAckToken(cancelAckToken);
        }
        if (elementFingerprintRepository != null && assignmentPackage.getTestObjects() != null
                && !assignmentPackage.getTestObjects().isEmpty()) {
            java.util.Map<String, com.openautomate.model.healing.ElementFingerprint> fpMap = new java.util.HashMap<>();
            java.util.Map<String, java.util.UUID> fpIdMap = new java.util.HashMap<>();
            for (String objId : assignmentPackage.getTestObjects().keySet()) {
                try {
                    elementFingerprintRepository
                            .findFirstByProjectIdAndObjectIdAndStatusOrderByCreatedAtDesc(
                                    queueItem.getProjectId(), objId, "ACTIVE")
                            .ifPresent(entity -> {
                                try {
                                    if (entity.getFingerprintJson() != null && objectMapper != null) {
                                        var fp = objectMapper.readValue(
                                                entity.getFingerprintJson(),
                                                com.openautomate.model.healing.ElementFingerprint.class);
                                        fpMap.put(objId, fp);
                                        if (entity.getId() != null) {
                                            fpIdMap.put(objId, entity.getId());
                                        }
                                    }
                                } catch (Exception ignored) {}
                            });
                } catch (Exception ignored) {}
            }
            if (!fpMap.isEmpty()) {
                assignmentPackage.setReferenceFingerprints(fpMap);
                assignmentPackage.setReferenceFingerprintIds(fpIdMap);
            }
        }

        log.info("Atomically claimed assignment [{}] for execution [{}] to worker [{}] (attempt {}, gen {})",
                assignmentId, executionId, workerIdentity, queueItem.getAttempts(), newGeneration);

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "GRID_TASK_CLAIMED",
                    null,
                    "worker:" + workerId,
                    null,
                    "worker-execution-claim",
                    Map.of(
                            "projectId", queueItem.getProjectId(),
                            "executionId", executionId,
                            "assignmentId", assignmentId,
                            "workerId", workerId,
                            "workerIncarnationId", workerIncarnationId,
                            "claimGeneration", newGeneration,
                            "attempt", queueItem.getAttempts()
                    )
            );
        }

        return WorkerAssignmentPollResponseDto.assigned(assignmentPackage);
    }

    /**
     * Acknowledges an assigned execution task from an active worker incarnation.
     * Transitions queue to ASSIGNED and assignment to RUNNING.
     */
    @Transactional
    public AssignmentAckResponseDto acknowledgeAssignment(String workerId, String incarnationId,
                                                          String assignmentId, AssignmentAckRequestDto request) {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment record not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            log.warn("Acknowledgment denied: worker [{}:{}] does not match assignment owner [{}:{}]",
                    workerId, incarnationId, assignment.getWorkerId(), assignment.getWorkerIncarnationId());
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        ExecutionEntity execution = executionRepository.findByIdForUpdate(request.getExecutionId())
                .orElseThrow(() -> new ExecutionNotFoundException(request.getExecutionId()));

        String expectedWorkerIdentity = workerId + ":" + incarnationId;
        if (execution.getClaimGeneration() != request.getClaimGeneration() ||
                !Objects.equals(execution.getClaimedByWorker(), expectedWorkerIdentity)) {
            log.warn("Acknowledgment fenced: worker [{}] with gen {} rejected. Current execution owner: [{}], gen {}.",
                    expectedWorkerIdentity, request.getClaimGeneration(), execution.getClaimedByWorker(), execution.getClaimGeneration());
            throw new StaleWorkerFencedException(execution.getId(), request.getClaimGeneration(), execution.getClaimGeneration());
        }

        // Anti-resurrection guard: evaluate lease validity using PostgreSQL database time under row lock
        if (!isExecutionLeaseValid(execution)) {
            log.warn("Acknowledgment rejected: execution claim lease expired or null under Policy A for [{}] (claimExpiresAt: {})",
                    execution.getId(), execution.getClaimExpiresAt());
            throw new StaleWorkerFencedException("Execution claim lease has expired under Policy A.");
        }

        Instant now = getAuthoritativeDatabaseTime();

        // Update Assignment status
        // Phase 06 Revision 06M: In the decoupled two-way handshake, acknowledgment confirms the claim.
        // started_at remains NULL until start confirmation is executed (§4.2, §4.3).
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        assignment.setAcknowledgedAt(now);
        assignment.setLastHeartbeatAt(now);
        assignmentRepository.save(assignment);

        // Update Execution status: transition to DISPATCHED if QUEUED (start_time remains null until confirmExecutionStart)
        if (execution.getStatus() == ExecutionStatus.QUEUED) {
            execution.setStatus(ExecutionStatus.DISPATCHED);
            executionRepository.save(execution);
        }

        // Update Queue status
        queueRepository.findByExecutionId(execution.getId()).ifPresent(q -> {
            q.setStatus(DispatchQueueStatus.ASSIGNED);
            queueRepository.save(q);
        });

        log.info("Assignment [{}] acknowledged/claimed by worker [{}] (status: ASSIGNED, gen: {})",
                assignmentId, expectedWorkerIdentity, execution.getClaimGeneration());

        return new AssignmentAckResponseDto(true, "ASSIGNED", false, execution.getClaimGeneration(), assignmentId, "Acknowledged successfully");
    }

    /**
     * Extends the claim lease of an actively executing assignment (claim heartbeat).
     */
    @Transactional
    public AssignmentHeartbeatResponseDto renewAssignmentLease(String workerId, String incarnationId,
                                                               String assignmentId, AssignmentHeartbeatRequestDto request) {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment record not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        // Reject lease renewal on already terminal assignment
        if (assignment.getStatus() == AssignmentStatus.FAILED ||
                assignment.getStatus() == AssignmentStatus.COMPLETED ||
                assignment.getStatus() == AssignmentStatus.CANCELLED ||
                assignment.getStatus() == AssignmentStatus.FENCED) {
            log.warn("Lease renewal rejected: assignment [{}] is already terminal ({})", assignmentId, assignment.getStatus());
            throw new StaleWorkerFencedException("Assignment " + assignmentId + " is already in terminal state " + assignment.getStatus());
        }

        ExecutionEntity execution = executionRepository.findByIdForUpdate(request.getExecutionId())
                .orElseThrow(() -> new ExecutionNotFoundException(request.getExecutionId()));

        String expectedWorkerIdentity = workerId + ":" + incarnationId;
        if (execution.getClaimGeneration() != request.getClaimGeneration() ||
                !Objects.equals(execution.getClaimedByWorker(), expectedWorkerIdentity)) {
            log.warn("Lease renewal fenced: worker [{}] with gen {} rejected. Current owner: [{}], gen {}.",
                    expectedWorkerIdentity, request.getClaimGeneration(), execution.getClaimedByWorker(), execution.getClaimGeneration());
            throw new StaleWorkerFencedException(execution.getId(), request.getClaimGeneration(), execution.getClaimGeneration());
        }

        // Anti-resurrection guard: evaluate lease validity using PostgreSQL database time under row lock
        if (!isExecutionLeaseValid(execution)) {
            log.warn("Lease renewal rejected: execution claim lease expired or null under Policy A for execution [{}] (claimExpiresAt: {}).",
                    execution.getId(), execution.getClaimExpiresAt());
            throw new StaleWorkerFencedException("Worker claim lease has expired under Policy A for execution " + execution.getId());
        }

        boolean isPersonalAgent = execution.getExecutionTarget() == com.openautomate.model.execution.ExecutionTarget.PERSONAL_AGENT;

        // Handle already-cancelled or cancel-pending Personal Agent execution:
        // Do NOT extend claimExpiresAt or advance lastHeartbeatAt once CANCEL_PENDING begins
        // so the fixed 120s cancelAckExpiresAt / recoveryDeadline cannot drift.
        if (execution.getStatus() == ExecutionStatus.CANCELLED
                || (isPersonalAgent && (execution.getStatus() == ExecutionStatus.CANCEL_PENDING
                || execution.getCancellationRequestedAt() != null))) {
            log.info("Heartbeat on cancelling/cancelled execution [{}]: informing worker [{}] without lease renewal.",
                    execution.getId(), expectedWorkerIdentity);
            if (!isPersonalAgent) {
                Instant dbNow = getAuthoritativeDatabaseTime();
                assignment.setLastHeartbeatAt(dbNow);
                assignmentRepository.save(assignment);
            }
            AssignmentHeartbeatResponseDto resp = new AssignmentHeartbeatResponseDto(true, execution.getClaimExpiresAt(), true);
            resp.setAssignmentId(assignmentId);
            resp.setCurrentGeneration(execution.getClaimGeneration());
            return resp;
        }

        int leaseSeconds = isPersonalAgent
                ? 90
                : (properties.getGrid() != null ? properties.getGrid().getSessionTokenTtlSeconds() : 30);

        // TOCTOU defense: atomically renew claim lease conditional on generation and non-expired lease at mutation time
        int updatedRows = executionRepository.renewClaimLeaseAtomic(
                execution.getId(),
                request.getClaimGeneration(),
                expectedWorkerIdentity,
                leaseSeconds
        );
        if (updatedRows == 0) {
            log.warn("Lease renewal atomic mutation updated 0 rows: execution [{}] claim lease expired or was fenced at mutation time.",
                    execution.getId());
            throw new StaleWorkerFencedException("Worker claim lease expired or was fenced at mutation time for execution " + execution.getId());
        }

        // JPA Persistence Context synchronization: refresh entity from PostgreSQL to eliminate stale entity overwrite on commit
        if (entityManager != null) {
            entityManager.refresh(execution);
        }

        Instant dbNow = execution.getLastHeartbeatAt() != null ? execution.getLastHeartbeatAt() : getAuthoritativeDatabaseTime();
        Instant newExpiresAt = execution.getClaimExpiresAt() != null ? execution.getClaimExpiresAt() : dbNow.plusSeconds(leaseSeconds);

        if (entityManager == null) {
            execution.setClaimExpiresAt(newExpiresAt);
            execution.setLastHeartbeatAt(dbNow);
        }

        assignment.setLastHeartbeatAt(dbNow);
        if (assignment.getUploadTokenExpiresAt() != null) {
            assignment.setUploadTokenExpiresAt(newExpiresAt.plusSeconds(300));
        }
        assignmentRepository.save(assignment);

        boolean cancellationRequested = execution.getCancellationRequestedAt() != null ||
                execution.getStatus() == ExecutionStatus.CANCEL_PENDING ||
                execution.getStatus() == ExecutionStatus.CANCELLED;

        String pauseTimeoutMessage = null;
        if (execution.getStatus() == ExecutionStatus.WAITING_FOR_USER
                && execution.getPauseExpiresAt() != null
                && dbNow.isAfter(execution.getPauseExpiresAt())) {
            cancellationRequested = true;
            pauseTimeoutMessage = "TIMED_OUT_WAITING_FOR_USER";
        }

        AssignmentHeartbeatResponseDto resp = new AssignmentHeartbeatResponseDto(true, newExpiresAt, cancellationRequested);
        resp.setAssignmentId(assignmentId);
        resp.setCurrentGeneration(execution.getClaimGeneration());
        resp.setExecutionStatus(execution.getStatus() != null ? execution.getStatus().name() : null);
        if (pauseTimeoutMessage != null) {
            resp.setMessage(pauseTimeoutMessage);
        }
        if (execution.getResumedAt() != null && execution.getStatus() == ExecutionStatus.RUNNING) {
            resp.setResumed(true);
            resp.setResumeVariableName(execution.getPauseVariableName());
            if (execution.getResumeArtifactId() != null && artifactRepository != null) {
                resp.setResumeArtifactId(execution.getResumeArtifactId());
                artifactRepository.findById(execution.getResumeArtifactId())
                        .ifPresent(art -> resp.setResumeFileName(art.getFilename()));
            }
        }
        return resp;
    }

    @Transactional
    public AssignmentHeartbeatResponseDto pauseAssignment(String workerId, String incarnationId,
                                                          String assignmentId, AssignmentPauseRequestDto request) {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment record not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        ExecutionEntity execution = executionRepository.findByIdForUpdate(request.getExecutionId())
                .orElseThrow(() -> new ExecutionNotFoundException(request.getExecutionId()));

        String expectedWorkerIdentity = workerId + ":" + incarnationId;
        if (execution.getClaimGeneration() != request.getClaimGeneration() ||
                !Objects.equals(execution.getClaimedByWorker(), expectedWorkerIdentity)) {
            throw new StaleWorkerFencedException(execution.getId(), request.getClaimGeneration(), execution.getClaimGeneration());
        }

        if (execution.getStatus() == ExecutionStatus.CANCEL_PENDING || execution.getStatus() == ExecutionStatus.CANCELLED) {
            AssignmentHeartbeatResponseDto cancelledResp = new AssignmentHeartbeatResponseDto(true, execution.getClaimExpiresAt(), true);
            cancelledResp.setAssignmentId(assignmentId);
            cancelledResp.setCurrentGeneration(execution.getClaimGeneration());
            cancelledResp.setExecutionStatus(execution.getStatus().name());
            return cancelledResp;
        }

        int timeoutSecs = Math.max(30, Math.min(3600, request.getTimeoutSeconds()));
        Instant dbNow = getAuthoritativeDatabaseTime();
        Instant pauseExpiresAt = dbNow.plusSeconds(timeoutSecs);
        int leaseSeconds = properties.getGrid() != null ? properties.getGrid().getSessionTokenTtlSeconds() : 30;
        Instant newClaimExpiresAt = dbNow.plusSeconds(leaseSeconds);

        execution.setStatus(ExecutionStatus.WAITING_FOR_USER);
        execution.setPauseInstruction(request.getInstruction());
        execution.setPauseVariableName(request.getOutputVariable());
        execution.setPauseStepIndex(request.getStepIndex());
        execution.setPauseExpiresAt(pauseExpiresAt);
        execution.setResumeArtifactId(null);
        execution.setResumedAt(null);
        execution.setClaimExpiresAt(newClaimExpiresAt);
        execution.setLastHeartbeatAt(dbNow);
        executionRepository.saveAndFlush(execution);

        assignment.setLastHeartbeatAt(dbNow);
        assignmentRepository.save(assignment);

        if (executionPubSubBridge != null) {
            executionPubSubBridge.publishEvent(execution.getId(), java.util.Map.of(
                    "type", "EXECUTION_PAUSED",
                    "executionId", execution.getId(),
                    "status", ExecutionStatus.WAITING_FOR_USER.name(),
                    "stepIndex", request.getStepIndex(),
                    "instruction", request.getInstruction() != null ? request.getInstruction() : "",
                    "pauseExpiresAt", pauseExpiresAt.toString()
            ));
        }

        AssignmentHeartbeatResponseDto resp = new AssignmentHeartbeatResponseDto(true, newClaimExpiresAt, false);
        resp.setAssignmentId(assignmentId);
        resp.setCurrentGeneration(execution.getClaimGeneration());
        resp.setExecutionStatus(ExecutionStatus.WAITING_FOR_USER.name());
        return resp;
    }

    public record ResumeFilePayload(org.springframework.core.io.Resource resource, String filename, String contentType) {}

    @Transactional(readOnly = true)
    public ResumeFilePayload loadResumeFileForAssignment(String workerId, String incarnationId, String assignmentId) {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment record not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        ExecutionEntity execution = executionRepository.findById(assignment.getExecutionId())
                .orElseThrow(() -> new ExecutionNotFoundException(assignment.getExecutionId()));

        if (execution.getResumeArtifactId() == null || artifactRepository == null || artifactStorageService == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No resume file available for assignment.");
        }

        com.openautomate.repository.entity.ExecutionArtifactEntity art = artifactRepository
                .findById(execution.getResumeArtifactId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resume artifact not found."));

        String projectId = execution.getProject() != null ? execution.getProject().getId() : null;
        java.nio.file.Path projectPath = execution.getProject() != null && execution.getProject().getFilesystemPath() != null
                ? java.nio.file.Paths.get(execution.getProject().getFilesystemPath())
                : null;

        org.springframework.core.io.Resource res = artifactStorageService.loadExecutionArtifact(
                projectPath, projectId, execution.getId(), art.getStorageKey());
        if (res == null || !res.exists()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resume artifact file does not exist on storage.");
        }
        String ct = (art.getContentType() != null && !art.getContentType().isBlank())
                ? art.getContentType() : "application/octet-stream";
        return new ResumeFilePayload(res, art.getFilename(), ct);
    }

    /**
     * Rejects an assigned task (e.g., local resource exhaustion or unsupported browser binary).
     * Retries with exponential backoff if attempts < maxAttempts, else dead-letters.
     */
    @Transactional
    public AssignmentRejectResponseDto rejectAssignment(String workerId, String incarnationId,
                                                        String assignmentId, AssignmentRejectRequestDto request) {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment record not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        // Idempotent duplicate check: if assignment is already terminal, return success without duplicate capacity decrement
        if (assignment.getStatus() == AssignmentStatus.FAILED ||
                assignment.getStatus() == AssignmentStatus.COMPLETED ||
                assignment.getStatus() == AssignmentStatus.CANCELLED ||
                assignment.getStatus() == AssignmentStatus.FENCED) {
            log.warn("Assignment [{}] is already terminal ({}); skipping duplicate capacity decrement.", assignmentId, assignment.getStatus());
            return new AssignmentRejectResponseDto(true, "Assignment already in terminal state " + assignment.getStatus());
        }

        ExecutionEntity execution = executionRepository.findByIdForUpdate(request.getExecutionId())
                .orElseThrow(() -> new ExecutionNotFoundException(request.getExecutionId()));

        if (execution.getClaimGeneration() != request.getClaimGeneration()) {
            throw new StaleWorkerFencedException("Worker claim generation is fenced.");
        }

        Instant now = getAuthoritativeDatabaseTime();
        assignment.setStatus(AssignmentStatus.FAILED);
        assignment.setErrorSummary(request.getReason());
        assignment.setCompletedAt(now);
        assignment.setUploadTokenRevoked(true);
        assignmentRepository.save(assignment);

        // Decrement worker active concurrency
        workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).ifPresent(w -> {
            w.setActiveConcurrency(Math.max(0, w.getActiveConcurrency() - 1));
            if (w.getStatus() == WorkerStatus.BUSY && w.getActiveConcurrency() < w.getMaxConcurrency()) {
                w.setStatus(WorkerStatus.ONLINE);
            }
            workerRepository.save(w);
        });

        ExecutionDispatchQueueEntity queue = queueRepository.findByExecutionId(execution.getId()).orElse(null);
        if (queue != null) {
            if (request.isRetryable() && queue.getAttempts() < queue.getMaxAttempts()) {
                // Exponential backoff: attempt 1 -> 5s, attempt 2 -> 15s, attempt 3 -> 45s
                int delaySeconds = (int) (5 * Math.pow(3, Math.max(0, queue.getAttempts() - 1)));
                queue.setStatus(DispatchQueueStatus.QUEUED);
                queue.setNextVisibleAt(now.plusSeconds(delaySeconds));
                queue.setAssignedWorkerId(null);
                queue.setAssignedWorkerIncarnationId(null);
                queueRepository.save(queue);

                execution.setStatus(ExecutionStatus.QUEUED);
                execution.setClaimedByWorker(null);
                execution.setClaimExpiresAt(null);
                executionRepository.save(execution);

                log.info("Assignment [{}] rejected (retryable: true). Requeued with {}s backoff (attempt {}/{})",
                        assignmentId, delaySeconds, queue.getAttempts(), queue.getMaxAttempts());

                return new AssignmentRejectResponseDto(true, DispatchQueueStatus.QUEUED.name());
            } else {
                queue.setStatus(DispatchQueueStatus.DEAD_LETTER);
                queueRepository.save(queue);

                execution.setStatus(ExecutionStatus.ERROR);
                execution.setErrorMessage("Assignment rejected after " + queue.getAttempts() + " attempt(s): " + request.getReason());
                execution.setEndTime(now);
                executionRepository.save(execution);

                log.warn("Assignment [{}] dead-lettered after {} attempt(s): {}", assignmentId, queue.getAttempts(), request.getReason());
                return new AssignmentRejectResponseDto(true, DispatchQueueStatus.DEAD_LETTER.name());
            }
        }

        return new AssignmentRejectResponseDto(true, "REJECTED");
    }

    /**
     * Records step-level progress telemetry from an executing worker.
     * Enforces claim generation fencing and extends execution lease window.
     */
    @Transactional
    public AssignmentProgressResponseDto recordAssignmentProgress(String workerId, String incarnationId,
                                                                  String assignmentId, AssignmentProgressRequestDto request) {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment record not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        // Reject lease renewal on already terminal assignment
        if (assignment.getStatus() == AssignmentStatus.FAILED ||
                assignment.getStatus() == AssignmentStatus.COMPLETED ||
                assignment.getStatus() == AssignmentStatus.CANCELLED ||
                assignment.getStatus() == AssignmentStatus.FENCED) {
            log.warn("Lease renewal rejected: assignment [{}] is already terminal ({})", assignmentId, assignment.getStatus());
            throw new StaleWorkerFencedException("Assignment " + assignmentId + " is already in terminal state " + assignment.getStatus());
        }

        ExecutionEntity execution = executionRepository.findByIdForUpdate(request.getExecutionId())
                .orElseThrow(() -> new ExecutionNotFoundException(request.getExecutionId()));

        String expectedWorkerIdentity = workerId + ":" + incarnationId;
        if (execution.getClaimGeneration() != request.getClaimGeneration() ||
                !Objects.equals(execution.getClaimedByWorker(), expectedWorkerIdentity)) {
            log.warn("Progress update fenced: worker [{}] with gen {} rejected. Current owner: [{}], gen {}.",
                    expectedWorkerIdentity, request.getClaimGeneration(), execution.getClaimedByWorker(), execution.getClaimGeneration());
            throw new StaleWorkerFencedException(execution.getId(), request.getClaimGeneration(), execution.getClaimGeneration());
        }

        // Anti-resurrection guard: evaluate lease validity using PostgreSQL database time under row lock
        if (!isExecutionLeaseValid(execution)) {
            log.warn("Progress update rejected: lease expired or null under Policy A for execution [{}] (claimExpiresAt: {}).",
                    execution.getId(), execution.getClaimExpiresAt());
            throw new StaleWorkerFencedException("Worker claim lease expired under Policy A for execution " + execution.getId());
        }

        Instant dbNow = getAuthoritativeDatabaseTime();
        int leaseSeconds = properties.getGrid() != null ? properties.getGrid().getSessionTokenTtlSeconds() : 30;
        Instant newExpiresAt = dbNow.plusSeconds(leaseSeconds);

        execution.setClaimExpiresAt(newExpiresAt);
        execution.setLastHeartbeatAt(dbNow);
        if (execution.getStatus() == ExecutionStatus.QUEUED) {
            execution.setStatus(ExecutionStatus.RUNNING);
        }
        if (execution.getStartTime() == null) {
            execution.setStartTime(dbNow);
        }
        executionRepository.save(execution);

        assignment.setLastHeartbeatAt(dbNow);
        if (assignment.getUploadTokenExpiresAt() != null) {
            assignment.setUploadTokenExpiresAt(newExpiresAt.plusSeconds(300));
        }
        assignmentRepository.save(assignment);

        int iterationIndex = (request.getDataIterationIndex() > 0)
                ? request.getDataIterationIndex()
                : (execution.getDataIterationIndex() != null ? execution.getDataIterationIndex() : 1);

        int executionSeq = (request.getExecutionSeq() != null && request.getExecutionSeq() > 0)
                ? request.getExecutionSeq()
                : request.getStepIndex();
        String invocationId = (request.getInvocationId() != null && !request.getInvocationId().isBlank())
                ? request.getInvocationId().trim()
                : (execution.getId() + ":" + request.getClaimGeneration() + ":" + iterationIndex + ":" + executionSeq);
        long incomingRev = (request.getInvocationRevision() != null && request.getInvocationRevision() >= 1L)
                ? request.getInvocationRevision()
                : 1L;
        StepExecutionStatus incomingStatus = request.getStatus() != null
                ? StepExecutionStatus.valueOf(request.getStatus().trim().toUpperCase(Locale.ROOT))
                : StepExecutionStatus.PASSED;
        ActionType incomingAction = (request.getAction() != null && !request.getAction().isBlank())
                ? ActionType.valueOf(request.getAction().trim().toUpperCase(Locale.ROOT))
                : null;
        com.openautomate.model.flow.NodeType incomingNodeType = com.openautomate.model.flow.NodeType.ACTION;
        if (request.getNodeType() != null && !request.getNodeType().isBlank()) {
            incomingNodeType = com.openautomate.model.flow.NodeType.valueOf(request.getNodeType().trim().toUpperCase(Locale.ROOT));
        }

        boolean persistedChange = true;

        // Deterministic invocation-centric lifecycle & idempotency state machine
        if (stepResultRepository != null) {
            Optional<StepExecutionResultEntity> existingOpt = stepResultRepository.findByInvocationId(invocationId);
            if (existingOpt.isEmpty()) {
                existingOpt = stepResultRepository
                        .findByExecutionIdAndClaimGenerationAndDataIterationIndexAndExecutionSeq(
                                execution.getId(), request.getClaimGeneration(), iterationIndex, executionSeq);
            }

            if (existingOpt.isPresent()) {
                StepExecutionResultEntity existing = existingOpt.get();
                long existingRev = existing.getInvocationRevision();
                int existingRank = existing.getStatus() != null ? existing.getStatus().lifecycleRank() : 0;
                int incomingRank = incomingStatus.lifecycleRank();

                boolean sameEventId = request.getEventId() != null
                        && request.getEventId().equals(existing.getLastEventId());
                boolean sameStatus = existing.getStatus() == incomingStatus;
                boolean sameAction = incomingAction == null || Objects.equals(existing.getAction(), incomingAction);

                if (incomingRev == existingRev) {
                    if (sameEventId || (sameStatus && sameAction)) {
                        log.info("Idempotent progress event for execution [{}] invocation [{}] rev {} (status={}). Ignoring duplicate.",
                                execution.getId(), invocationId, incomingRev, incomingStatus);
                        persistedChange = false;
                    } else {
                        log.warn("Conflicting duplicate progress event at same revision {} for execution [{}] invocation [{}]: existing=({}, {}) vs incoming=({}, {})",
                                incomingRev, execution.getId(), invocationId, existing.getStatus(), existing.getAction(), incomingStatus, incomingAction);
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Conflicting invocation telemetry for invocation " + invocationId + " at revision " + incomingRev);
                    }
                } else if (incomingRev < existingRev || incomingRank < existingRank) {
                    log.info("Ignoring stale out-of-order progress event for execution [{}] invocation [{}]: incoming (rev={}, status={}) behind existing (rev={}, status={})",
                            execution.getId(), invocationId, incomingRev, incomingStatus, existingRev, existing.getStatus());
                    persistedChange = false;
                } else if (existing.getStatus() != null && existing.getStatus().isTerminal()) {
                    if (existing.getStatus() == incomingStatus && sameAction) {
                        log.info("Duplicate terminal telemetry for invocation [{}] (rev {} -> {}); treating as idempotent.",
                                invocationId, existingRev, incomingRev);
                        persistedChange = false;
                    } else {
                        log.warn("Conflicting transition after terminal state for execution [{}] invocation [{}]: existing={} vs incoming={}",
                                execution.getId(), invocationId, existing.getStatus(), incomingStatus);
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Conflicting transition on already terminal invocation " + invocationId);
                    }
                } else {
                    // Valid monotonic forward lifecycle transition (e.g. QUEUED -> RUNNING -> PASSED)
                    existing.setStatus(incomingStatus);
                    existing.setInvocationRevision(incomingRev);
                    existing.setLastEventId(request.getEventId());
                    existing.setDurationMs(request.getDurationMs());
                    if (incomingAction != null) {
                        existing.setAction(incomingAction);
                    }
                    if (request.getResolvedObjectId() != null) {
                        existing.setResolvedObjectId(request.getResolvedObjectId());
                    }
                    if (request.getResolvedObjectName() != null) {
                        existing.setResolvedObjectName(request.getResolvedObjectName());
                    }
                    if (request.getMatchedLocatorStrategy() != null && !request.getMatchedLocatorStrategy().isBlank()) {
                        try {
                            existing.setMatchedLocatorStrategy(LocatorStrategy.valueOf(request.getMatchedLocatorStrategy()));
                        } catch (Exception ignored) {
                        }
                    }
                    if (request.getMatchedLocatorValue() != null) {
                        existing.setMatchedLocatorValue(request.getMatchedLocatorValue());
                    }
                    existing.setErrorCode(request.getErrorCode());
                    existing.setErrorMessage(request.getErrorMessage());
                    existing.setDiagnostic(request.getDiagnostic());
                    existing.setSkipReason(request.getSkipReason());
                    if (request.getBranchKey() != null) {
                        existing.setBranchKey(request.getBranchKey());
                    }
                    if (request.getLoopIteration() != null) {
                        existing.setLoopIteration(request.getLoopIteration());
                    }
                    if (request.getAttemptNumber() != null) {
                        existing.setAttemptNumber(request.getAttemptNumber());
                    }
                    existing.setConditionOutcome(request.getConditionOutcome());
                    existing.setConditionSummary(request.getConditionSummary());
                    existing.setUpdatedAt(dbNow);
                    stepResultRepository.save(existing);
                }
            } else {
                StepExecutionResultEntity stepEntity = new StepExecutionResultEntity();
                stepEntity.setInvocationId(invocationId);
                stepEntity.setExecution(execution);
                stepEntity.setAuthoredNodeId(request.getAuthoredNodeId() != null ? request.getAuthoredNodeId() : request.getStepId());
                stepEntity.setParentInvocationId(request.getParentInvocationId());
                stepEntity.setComponentId(request.getComponentId());
                stepEntity.setExecutionPath(request.getExecutionPath());
                stepEntity.setDepth(request.getDepth() != null ? request.getDepth() : 0);
                stepEntity.setNodeType(incomingNodeType);
                stepEntity.setBranchKey(request.getBranchKey());
                stepEntity.setLoopIteration(request.getLoopIteration());
                stepEntity.setAttemptNumber(request.getAttemptNumber());
                stepEntity.setExecutionSeq(executionSeq);
                stepEntity.setStepIndex(executionSeq);
                stepEntity.setStepId(request.getStepId() != null ? request.getStepId() : stepEntity.getAuthoredNodeId());
                stepEntity.setStepName(request.getStepName() != null ? request.getStepName() : ("Step " + executionSeq));
                stepEntity.setAction(incomingAction);
                stepEntity.setStatus(incomingStatus);
                stepEntity.setSkipReason(request.getSkipReason());
                stepEntity.setConditionOutcome(request.getConditionOutcome());
                stepEntity.setConditionSummary(request.getConditionSummary());
                stepEntity.setInvocationRevision(incomingRev);
                stepEntity.setLastEventId(request.getEventId());
                stepEntity.setDurationMs(request.getDurationMs());
                stepEntity.setResolvedObjectId(request.getResolvedObjectId());
                stepEntity.setResolvedObjectName(request.getResolvedObjectName());
                if (request.getMatchedLocatorStrategy() != null && !request.getMatchedLocatorStrategy().isBlank()) {
                    try {
                        stepEntity.setMatchedLocatorStrategy(LocatorStrategy.valueOf(request.getMatchedLocatorStrategy()));
                    } catch (Exception ignored) {
                    }
                }
                stepEntity.setMatchedLocatorValue(request.getMatchedLocatorValue());
                stepEntity.setErrorCode(request.getErrorCode());
                stepEntity.setErrorMessage(request.getErrorMessage());
                stepEntity.setDiagnostic(request.getDiagnostic());
                stepEntity.setClaimGeneration(request.getClaimGeneration());
                stepEntity.setDataIterationIndex(iterationIndex);
                stepEntity.setCreatedAt(dbNow);
                stepEntity.setUpdatedAt(dbNow);
                stepResultRepository.save(stepEntity);
            }
        }

        if (persistedChange && stepMetricsService != null && incomingStatus.isTerminal()) {
            LocatorStrategy matchedStrat = null;
            if (request.getMatchedLocatorStrategy() != null && !request.getMatchedLocatorStrategy().isBlank()) {
                try {
                    matchedStrat = LocatorStrategy.valueOf(request.getMatchedLocatorStrategy());
                } catch (Exception ignored) {
                }
            }
            stepMetricsService.recordInvocation(
                    incomingNodeType,
                    incomingAction,
                    incomingStatus,
                    request.getDurationMs(),
                    matchedStrat != null ? matchedStrat.name() : null,
                    request.getSkipReason(),
                    request.getConditionOutcome(),
                    request.getAttemptNumber(),
                    request.getLoopIteration()
            );
        }

        if (persistedChange && executionPubSubBridge != null) {
            Map<String, Object> wsEvent = new LinkedHashMap<>();
            wsEvent.put("type", "STEP_PROGRESS");
            wsEvent.put("executionId", execution.getId());
            wsEvent.put("invocationId", invocationId);
            wsEvent.put("invocationRevision", incomingRev);
            wsEvent.put("eventId", request.getEventId());
            wsEvent.put("authoredNodeId", request.getAuthoredNodeId() != null ? request.getAuthoredNodeId() : request.getStepId());
            wsEvent.put("parentInvocationId", request.getParentInvocationId());
            wsEvent.put("executionPath", request.getExecutionPath());
            wsEvent.put("nodeType", incomingNodeType.name());
            wsEvent.put("executionSeq", executionSeq);
            wsEvent.put("stepIndex", executionSeq);
            wsEvent.put("stepId", request.getStepId());
            wsEvent.put("stepName", request.getStepName());
            wsEvent.put("action", incomingAction != null ? incomingAction.name() : null);
            wsEvent.put("status", incomingStatus.name());
            wsEvent.put("durationMs", request.getDurationMs());
            wsEvent.put("skipReason", request.getSkipReason());
            wsEvent.put("errorCode", request.getErrorCode());
            wsEvent.put("errorMessage", request.getErrorMessage());
            wsEvent.put("diagnostic", request.getDiagnostic());
            executionPubSubBridge.publishEvent(execution.getId(), wsEvent);
        }

        boolean cancellationRequested = execution.getCancellationRequestedAt() != null ||
                execution.getStatus() == ExecutionStatus.CANCEL_PENDING ||
                execution.getStatus() == ExecutionStatus.CANCELLED;

        return new AssignmentProgressResponseDto(true, cancellationRequested);
    }

    /**
     * Finalizes execution completion from a worker, enforcing claim generation fencing.
     */
    @Transactional
    public AssignmentCompleteResponseDto completeAssignment(String workerId, String incarnationId,
                                                            String assignmentId, AssignmentCompleteRequestDto request) {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new IllegalArgumentException("Assignment record not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        ExecutionEntity execution = executionRepository.findByIdForUpdate(request.getExecutionId())
                .orElseThrow(() -> new ExecutionNotFoundException(request.getExecutionId()));

        String expectedWorkerIdentity = workerId + ":" + incarnationId;

        // Idempotency: If assignment is already terminal, return idempotent success without duplicate decrements
        if (assignment.getStatus() == AssignmentStatus.COMPLETED ||
                assignment.getStatus() == AssignmentStatus.FAILED ||
                assignment.getStatus() == AssignmentStatus.CANCELLED) {
            if (execution.getClaimGeneration() != request.getClaimGeneration()) {
                log.warn("Completion fenced on already terminal assignment [{}]: stale gen {} vs current {}.",
                        assignmentId, request.getClaimGeneration(), execution.getClaimGeneration());
                throw new StaleWorkerFencedException(execution.getId(), request.getClaimGeneration(), execution.getClaimGeneration());
            }
            log.info("Assignment [{}] was already completed with status [{}]. Returning idempotent completion response.",
                    assignmentId, assignment.getStatus());
            return new AssignmentCompleteResponseDto(true, execution.getId(), execution.getStatus() != null ? execution.getStatus().name() : "COMPLETED");
        }

        if (execution.getClaimGeneration() != request.getClaimGeneration() ||
                !Objects.equals(execution.getClaimedByWorker(), expectedWorkerIdentity)) {
            log.warn("Completion fenced: worker [{}] with gen {} rejected. Current owner: [{}], gen {}.",
                    expectedWorkerIdentity, request.getClaimGeneration(), execution.getClaimedByWorker(), execution.getClaimGeneration());
            throw new StaleWorkerFencedException(execution.getId(), request.getClaimGeneration(), execution.getClaimGeneration());
        }

        // Policy A check: evaluate lease validity using PostgreSQL database time under row lock
        if (!isExecutionLeaseValid(execution)) {
            log.warn("Completion rejected: execution claim lease expired or null under Policy A for execution [{}] (claimExpiresAt: {}).",
                    execution.getId(), execution.getClaimExpiresAt());
            throw new StaleWorkerFencedException("Worker claim lease has expired under Policy A for execution " + execution.getId());
        }

        Instant now = getAuthoritativeDatabaseTime();

        // If execution is already CANCELLED, do not invoke completeExecutionAtomic to overwrite the terminal record
        if (execution.getStatus() == ExecutionStatus.CANCELLED) {
            log.info("Execution [{}] is already CANCELLED. Finalizing assignment [{}] and preserving cancellation.",
                    execution.getId(), assignmentId);
            assignment.setStatus(AssignmentStatus.CANCELLED);
            assignment.setCompletedAt(now);
            assignment.setErrorSummary(request.getErrorMessage());
            int graceSeconds = properties.getGrid() != null ? properties.getGrid().getUploadGracePeriodSeconds() : 300;
            assignment.setUploadTokenExpiresAt(now.plusSeconds(graceSeconds));
            assignmentRepository.save(assignment);

            workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).ifPresent(w -> {
                w.setActiveConcurrency(Math.max(0, w.getActiveConcurrency() - 1));
                if (w.getStatus() == WorkerStatus.BUSY && w.getActiveConcurrency() < w.getMaxConcurrency()) {
                    w.setStatus(WorkerStatus.ONLINE);
                }
                workerRepository.save(w);
            });

            queueRepository.findByExecutionId(execution.getId()).ifPresent(q -> {
                q.setStatus(DispatchQueueStatus.CANCELLED);
                queueRepository.save(q);
            });

            return new AssignmentCompleteResponseDto(true, execution.getId(), ExecutionStatus.CANCELLED.name());
        }

        ExecutionStatus finalStatus;
        if (execution.getStatus() == ExecutionStatus.CANCEL_PENDING) {
            finalStatus = ExecutionStatus.CANCELLED;
        } else {
            finalStatus = request.getStatus() != null ? ExecutionStatus.valueOf(request.getStatus()) : ExecutionStatus.PASSED;
        }

        String cleanupStatus = request.getCleanupStatus() != null ? request.getCleanupStatus() : "CLEAN_EXIT";
        Instant completedTime = request.getEndTime() != null ? request.getEndTime() : now;

        // TOCTOU defense: atomically complete execution conditional on generation and non-expired lease at mutation time
        int updatedRows = (request.getFailedInvocationId() != null && !request.getFailedInvocationId().isBlank())
                ? executionRepository.completeExecutionAtomicWithInvocation(
                        execution.getId(),
                        request.getClaimGeneration(),
                        expectedWorkerIdentity,
                        finalStatus.name(),
                        cleanupStatus,
                        completedTime,
                        request.getDurationMs(),
                        request.getErrorMessage(),
                        request.getFailedStepIndex(),
                        request.getFailedInvocationId())
                : executionRepository.completeExecutionAtomic(
                        execution.getId(),
                        request.getClaimGeneration(),
                        expectedWorkerIdentity,
                        finalStatus.name(),
                        cleanupStatus,
                        completedTime,
                        request.getDurationMs(),
                        request.getErrorMessage(),
                        request.getFailedStepIndex());
        if (updatedRows == 0) {
            log.warn("Completion atomic mutation updated 0 rows: execution [{}] claim lease expired, fenced, or already terminal at mutation time.",
                    execution.getId());
            throw new StaleWorkerFencedException("Worker claim lease expired or was fenced at mutation time for execution " + execution.getId());
        }

        // JPA Persistence Context synchronization: refresh entity from PostgreSQL then ensure in-memory state is synchronized
        if (entityManager != null) {
            entityManager.refresh(execution);
        }
        execution.setStatus(finalStatus);
        execution.setCleanupStatus(cleanupStatus);
        execution.setEndTime(completedTime);
        execution.setDurationMs(request.getDurationMs());
        execution.setErrorMessage(request.getErrorMessage());
        execution.setFailedStepIndex(request.getFailedStepIndex());
        execution.setFailedInvocationId(request.getFailedInvocationId());

        // Update Assignment status
        AssignmentStatus assignStatus = (finalStatus == ExecutionStatus.PASSED)
                ? AssignmentStatus.COMPLETED
                : ((finalStatus == ExecutionStatus.CANCELLED) ? AssignmentStatus.CANCELLED : AssignmentStatus.FAILED);
        assignment.setStatus(assignStatus);
        assignment.setCompletedAt(completedTime);
        assignment.setErrorSummary(request.getErrorMessage());
        int graceSeconds = properties.getGrid() != null ? properties.getGrid().getUploadGracePeriodSeconds() : 300;
        assignment.setUploadTokenExpiresAt(now.plusSeconds(graceSeconds));
        assignmentRepository.save(assignment);

        // Decrement worker active concurrency exactly once
        workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId).ifPresent(w -> {
            w.setActiveConcurrency(Math.max(0, w.getActiveConcurrency() - 1));
            if (w.getStatus() == WorkerStatus.BUSY && w.getActiveConcurrency() < w.getMaxConcurrency()) {
                w.setStatus(WorkerStatus.ONLINE);
            }
            workerRepository.save(w);
        });

        // Update Queue status
        queueRepository.findByExecutionId(execution.getId()).ifPresent(q -> {
            q.setStatus(finalStatus == ExecutionStatus.CANCELLED ? DispatchQueueStatus.CANCELLED : DispatchQueueStatus.COMPLETED);
            queueRepository.save(q);
        });

        // Save any final step results if present and not already recorded for this generation
        if (stepResultRepository != null && request.getStepResults() != null && !request.getStepResults().isEmpty()) {
            int iterationIndex = execution.getDataIterationIndex() != null ? execution.getDataIterationIndex() : 1;
            List<StepExecutionResultEntity> existing = stepResultRepository.findByExecutionIdOrderByExecutionSeqAsc(execution.getId());
            Map<Integer, StepExecutionResultEntity> existingBySeq = new HashMap<>();
            Map<String, StepExecutionResultEntity> existingByInv = new HashMap<>();
            for (StepExecutionResultEntity s : existing) {
                if (s.getClaimGeneration() == request.getClaimGeneration()
                        && Objects.equals(s.getDataIterationIndex(), iterationIndex)) {
                    int sSeq = s.getExecutionSeq() > 0 ? s.getExecutionSeq() : s.getStepIndex();
                    existingBySeq.put(sSeq, s);
                    existingByInv.put(s.getInvocationId(), s);
                }
            }
            for (StepExecutionResult r : request.getStepResults()) {
                int rSeq = r.getExecutionSeq() > 0 ? r.getExecutionSeq() : r.getStepIndex();
                StepExecutionResultEntity existingEntity = r.getInvocationId() != null
                        ? existingByInv.get(r.getInvocationId())
                        : existingBySeq.get(rSeq);
                if (existingEntity == null) {
                    StepExecutionResultEntity se = StepExecutionResultEntity.fromModel(r, execution);
                    se.setClaimGeneration(request.getClaimGeneration());
                    se.setDataIterationIndex(iterationIndex);
                    stepResultRepository.save(se);
                    if (stepMetricsService != null && r.getStatus() != null && r.getStatus().isTerminal()) {
                        stepMetricsService.recordInvocation(r);
                    }
                } else if (existingEntity.getStatus() != null && existingEntity.getStatus().isNonTerminal()
                        && r.getStatus() != null && r.getStatus().isTerminal()) {
                    existingEntity.setStatus(r.getStatus());
                    existingEntity.setInvocationRevision(Math.max(existingEntity.getInvocationRevision() + 1, r.getInvocationRevision()));
                    existingEntity.setLastEventId(r.getEventId());
                    existingEntity.setDurationMs(r.getDurationMs());
                    existingEntity.setErrorCode(r.getErrorCode());
                    existingEntity.setErrorMessage(r.getErrorMessage());
                    existingEntity.setDiagnostic(r.getDiagnostic());
                    existingEntity.setUpdatedAt(now);
                    stepResultRepository.save(existingEntity);
                    if (stepMetricsService != null) {
                        stepMetricsService.recordInvocation(r);
                    }
                }
            }
        }

        if (executionPubSubBridge != null) {
            Map<String, Object> completionEvent = new LinkedHashMap<>();
            completionEvent.put("type", "EXECUTION_COMPLETED");
            completionEvent.put("executionId", execution.getId());
            completionEvent.put("status", finalStatus.name());
            completionEvent.put("durationMs", request.getDurationMs());
            completionEvent.put("errorMessage", request.getErrorMessage());
            completionEvent.put("failedStepIndex", request.getFailedStepIndex());
            completionEvent.put("failedInvocationId", request.getFailedInvocationId());
            executionPubSubBridge.publishEvent(execution.getId(), completionEvent);
        }

        // Re-export terminal execution reports (report.html, report.json, report.yaml)
        if (reportFilesystemService != null && execution.getProject() != null && execution.getProject().toModel().getPath() != null) {
            try {
                java.nio.file.Path projectPath = java.nio.file.Paths.get(execution.getProject().toModel().getPath());
                com.openautomate.model.execution.ExecutionResult fullResult = reportFilesystemService.getExecution(projectPath, execution.getProject().getId(), execution.getId());
                reportFilesystemService.saveExecutionReport(projectPath, fullResult);
            } catch (Exception ex) {
                log.warn("Failed to generate terminal execution report on completeAssignment for {}: {}", execution.getId(), ex.getMessage());
            }
        }

        if (platformExecutionMetricsService != null) {
            platformExecutionMetricsService.recordTerminalExecution(finalStatus);
        }
        log.info("Assignment [{}] completed by worker [{}] with final status: {}", assignmentId, expectedWorkerIdentity, finalStatus);
        return new AssignmentCompleteResponseDto(true, execution.getId(), finalStatus.name());
    }

    /**
     * Administratively cancels any queued, retry-pending, or in-flight execution,
     * maintaining strict transactional synchronization between the dispatch queue
     * and the parent execution record.
     *
     * Lock ordering:
     * 1. execution_dispatch_queue row locked via findByExecutionIdForUpdate
     * 2. executions row locked via findByIdForUpdate
     * (Matches pollAndClaimAssignment lock ordering to eliminate deadlock risk).
     */
    @Transactional
    public int cancelQueuedExecution(String executionId) {
        if (executionId == null || executionId.isBlank()) {
            return 0;
        }

        Instant now = getAuthoritativeDatabaseTime();

        // 1. Lock dispatch queue row first
        Optional<ExecutionDispatchQueueEntity> queueOpt = queueRepository.findByExecutionIdForUpdate(executionId);

        // 2. Lock parent execution row second
        Optional<ExecutionEntity> execOpt = executionRepository.findByIdForUpdate(executionId);

        if (execOpt.isEmpty() && queueOpt.isEmpty()) {
            log.warn("Cannot cancel non-existent execution and queue task: [{}]", executionId);
            return 0;
        }

        int affected = 0;

        // If parent execution exists, evaluate state machine
        if (execOpt.isPresent()) {
            ExecutionEntity execution = execOpt.get();

            // Scenario E: Terminal states (PASSED, FAILED, ERROR, CANCELLED) cannot be overwritten
            if (execution.getStatus().isTerminal()) {
                log.info("Execution [{}] is already terminal ({}). Preservation invariant enforced: cancellation is a no-op.",
                        executionId, execution.getStatus());
                if (queueOpt.isPresent()) {
                    ExecutionDispatchQueueEntity queue = queueOpt.get();
                    if (queue.getStatus() != DispatchQueueStatus.CANCELLED && queue.getStatus() != DispatchQueueStatus.COMPLETED) {
                        queue.setStatus(DispatchQueueStatus.CANCELLED);
                        queueRepository.save(queue);
                    }
                }
                return 0;
            }

            // Scenario A & B: QUEUED or RETRY_PENDING (unassigned, waiting in queue)
            if (execution.getStatus() == ExecutionStatus.QUEUED) {
                log.info("Administratively cancelling QUEUED execution [{}] and associated queue record.", executionId);
                long newGen = execution.getClaimGeneration() + 1;
                execution.setStatus(ExecutionStatus.CANCELLED);
                execution.setClaimGeneration(newGen);
                execution.setClaimedByWorker(null);
                execution.setClaimExpiresAt(null);
                execution.setEndTime(now);
                execution.setDurationMs(0L);
                execution.setCleanupStatus("NOT_APPLICABLE");
                execution.setCancellationRequestedAt(now);
                if (execution.getCancellationReason() == null || execution.getCancellationReason().isBlank()) {
                    execution.setCancellationReason("Administratively cancelled from dispatch queue");
                }
                executionRepository.save(execution);
                affected++;

                if (queueOpt.isPresent()) {
                    ExecutionDispatchQueueEntity queue = queueOpt.get();
                    queue.setStatus(DispatchQueueStatus.CANCELLED);
                    queueRepository.save(queue);
                }
                return affected;
            }

            // Scenario C & D: DISPATCHED, RUNNING, WAITING_FOR_USER, or CANCEL_PENDING (assigned to worker)
            if (execution.getStatus() == ExecutionStatus.DISPATCHED
                    || execution.getStatus() == ExecutionStatus.RUNNING
                    || execution.getStatus() == ExecutionStatus.WAITING_FOR_USER
                    || execution.getStatus() == ExecutionStatus.CANCEL_PENDING) {
                log.info("Requesting cancellation for in-flight execution [{}] (status: {}). Worker will be notified via lease/progress protocol.",
                        executionId, execution.getStatus());
                if (execution.getStatus() != ExecutionStatus.CANCEL_PENDING) {
                    execution.setStatus(ExecutionStatus.CANCEL_PENDING);
                    execution.setCancellationRequestedAt(now);
                    if (execution.getCancellationReason() == null || execution.getCancellationReason().isBlank()) {
                        execution.setCancellationReason("Administratively cancelled from dispatch queue");
                    }
                    executionRepository.save(execution);
                    affected++;
                }

                if (execution.getExecutionTarget() == com.openautomate.model.execution.ExecutionTarget.PERSONAL_AGENT
                        && execution.getCurrentAssignmentId() != null) {
                    assignmentRepository.findByAssignmentId(execution.getCurrentAssignmentId()).ifPresent(asgn -> {
                        if (asgn.getCancelAckExpiresAt() == null) {
                            Instant anchor = asgn.getLastHeartbeatAt() != null ? asgn.getLastHeartbeatAt()
                                    : (execution.getLastHeartbeatAt() != null ? execution.getLastHeartbeatAt() : now);
                            asgn.setCancelAckExpiresAt(anchor.plusSeconds(120));
                            assignmentRepository.save(asgn);
                        }
                    });
                }

                if (queueOpt.isPresent()) {
                    ExecutionDispatchQueueEntity queue = queueOpt.get();
                    queue.setStatus(DispatchQueueStatus.CANCELLED);
                    queueRepository.save(queue);
                }
                return affected;
            }
        } else {
            // Orphaned queue item without parent execution row
            if (queueOpt.isPresent()) {
                ExecutionDispatchQueueEntity queue = queueOpt.get();
                queue.setStatus(DispatchQueueStatus.CANCELLED);
                queueRepository.save(queue);
                affected++;
            }
        }

        return affected;
    }

    /**
     * Retrieves all items currently in the dispatch queue for administrative monitoring.
     */
    @Transactional(readOnly = true)
    public List<GridQueueItemDto> getQueueItems() {
        List<ExecutionDispatchQueueEntity> entities = queueRepository.findAll(
                org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Order.asc("priority"),
                        org.springframework.data.domain.Sort.Order.asc("enqueuedAt")
                )
        );
        Instant now = Instant.now();
        return entities.stream().map(e -> {
            GridQueueItemDto dto = new GridQueueItemDto();
            dto.setQueueId(e.getQueueId());
            dto.setExecutionId(e.getExecutionId());
            dto.setSuiteExecutionId(e.getSuiteExecutionId());
            dto.setProjectId(e.getProjectId());
            dto.setPriority(e.getPriority());
            dto.setRequiredBrowserEngine(e.getRequiredBrowserEngine() != null ? e.getRequiredBrowserEngine().name() : null);
            dto.setRequiredBrowserChannel(e.getRequiredBrowserChannel());
            dto.setRequiredBrowserVersion(e.getRequiredBrowserVersion());
            dto.setStatus(e.getStatus() != null ? e.getStatus().name() : null);
            dto.setAttempts(e.getAttempts());
            dto.setMaxAttempts(e.getMaxAttempts());
            dto.setEnqueuedAt(e.getEnqueuedAt());
            dto.setNextVisibleAt(e.getNextVisibleAt());
            dto.setAssignedAt(e.getAssignedAt());
            dto.setAssignedWorkerId(e.getAssignedWorkerId());
            dto.setAssignedWorkerIncarnationId(e.getAssignedWorkerIncarnationId());
            if (e.getEnqueuedAt() != null) {
                dto.setQueuedDurationMs(Math.max(0, Duration.between(e.getEnqueuedAt(), now).toMillis()));
            }
            return dto;
        }).collect(Collectors.toList());
    }

    private boolean isExecutionLeaseValid(ExecutionEntity execution) {
        if (execution == null || execution.getId() == null) {
            return false;
        }
        Boolean valid;
        try {
            valid = executionRepository.isClaimLeaseValid(execution.getId());
        } catch (Exception ex) {
            log.error("Database clock lease check query failed for execution [{}]: {}",
                    execution.getId(), ex.getMessage());
            throw new DatabaseClockUnavailableException("Authoritative database clock is unavailable for lease validation", ex);
        }
        if (valid == null) {
            log.error("Database clock query returned null for lease validity on execution [{}]", execution.getId());
            throw new DatabaseClockUnavailableException("Authoritative database clock returned null for lease validation");
        }
        return valid;
    }

    private Instant getAuthoritativeDatabaseTime() {
        Instant dbTime;
        try {
            dbTime = executionRepository.getCurrentDatabaseTime();
        } catch (Exception ex) {
            log.error("Failed to retrieve authoritative database clock timestamp: {}", ex.getMessage());
            throw new DatabaseClockUnavailableException("Authoritative database clock is unavailable", ex);
        }
        if (dbTime == null) {
            log.error("Authoritative database clock query returned null");
            throw new DatabaseClockUnavailableException("Authoritative database clock returned null");
        }
        return dbTime;
    }

    private String computeSha256Hex(String input) {
        if (input == null) return null;
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
