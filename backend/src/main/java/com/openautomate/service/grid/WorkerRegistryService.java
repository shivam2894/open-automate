package com.openautomate.service.grid;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.grid.GridWorkerSummaryDto;
import com.openautomate.dto.grid.WorkerCapabilityDto;
import com.openautomate.dto.grid.WorkerDeregisterResponseDto;
import com.openautomate.dto.grid.WorkerHeartbeatRequestDto;
import com.openautomate.dto.grid.WorkerHeartbeatResponseDto;
import com.openautomate.dto.grid.WorkerRegistrationRequestDto;
import com.openautomate.dto.grid.WorkerRegistrationResponseDto;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.WorkerCapabilityJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.WorkerCapabilityEntity;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Service managing Distributed Grid Worker lifecycle, registration, capability advertising,
 * dynamic discovery, heartbeats, and graceful termination.
 */
@Service
public class WorkerRegistryService {

    private static final Logger log = LoggerFactory.getLogger(WorkerRegistryService.class);

    private final ExecutionWorkerJpaRepository workerRepository;
    private final WorkerCapabilityJpaRepository capabilityRepository;
    private final GridSessionTokenService sessionTokenService;
    private final OpenAutomateProperties properties;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper;
    private final org.springframework.amqp.rabbit.core.RabbitAdmin rabbitAdmin;

    public WorkerRegistryService(ExecutionWorkerJpaRepository workerRepository,
                                 WorkerCapabilityJpaRepository capabilityRepository,
                                 GridSessionTokenService sessionTokenService,
                                 OpenAutomateProperties properties,
                                 SecurityAuditService auditService,
                                 ObjectMapper objectMapper) {
        this(workerRepository, capabilityRepository, sessionTokenService, properties, auditService, objectMapper, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WorkerRegistryService(ExecutionWorkerJpaRepository workerRepository,
                                 WorkerCapabilityJpaRepository capabilityRepository,
                                 GridSessionTokenService sessionTokenService,
                                 OpenAutomateProperties properties,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) SecurityAuditService auditService,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) ObjectMapper objectMapper,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) org.springframework.amqp.rabbit.core.RabbitAdmin rabbitAdmin) {
        this.workerRepository = workerRepository;
        this.capabilityRepository = capabilityRepository;
        this.sessionTokenService = sessionTokenService;
        this.properties = properties;
        this.auditService = auditService;
        this.objectMapper = objectMapper != null ? objectMapper : JsonMapper.builder().findAndAddModules().build();
        this.rabbitAdmin = rabbitAdmin;
    }

    /**
     * Registers a new worker process incarnation.
     * Atomically marks any prior active incarnation of the same workerId as TERMINATED (fencing it),
     * registers hardware & browser capabilities, and issues an ephemeral session token.
     */
    @Transactional
    public WorkerRegistrationResponseDto registerWorker(WorkerRegistrationRequestDto request, String remoteIp) {
        OpenAutomateProperties.GridProperties gridProps = properties.getGrid();
        if (gridProps == null || !gridProps.isEnabled()) {
            log.warn("Rejected worker registration attempt: Distributed Grid subsystem is disabled.");
            throw new AccessDeniedException("Distributed Grid subsystem is disabled on this Control Plane.");
        }

        String workerId = request.getWorkerId().trim();
        String incarnationId = request.getWorkerIncarnationId().trim();
        Instant now = Instant.now();

        // 1. Fencing: Terminate all prior incarnations of this workerId
        int terminatedCount = workerRepository.terminatePriorIncarnations(
                workerId,
                WorkerStatus.TERMINATED,
                now,
                List.of(WorkerStatus.TERMINATED)
        );
        if (terminatedCount > 0) {
            log.info("Fenced {} previous incarnation(s) of worker [{}] upon new registration (incarnation [{}])",
                    terminatedCount, workerId, incarnationId);
        }

        // 2. Generate and hash dynamic session token
        String rawSessionToken = sessionTokenService.generateSessionToken();
        String sessionTokenHash = sessionTokenService.hashToken(rawSessionToken);
        int ttlSeconds = gridProps.getSessionTokenTtlSeconds();
        Instant sessionTokenExpiresAt = now.plusSeconds(ttlSeconds);

        // 3. Persist ExecutionWorkerEntity
        ExecutionWorkerEntity workerEntity = new ExecutionWorkerEntity(
                workerId,
                incarnationId,
                request.getHostname(),
                request.getOs().toUpperCase(Locale.ROOT),
                request.getArchitecture()
        );

        String ipAddress = (request.getIpAddress() != null && !request.getIpAddress().isBlank())
                ? request.getIpAddress().trim()
                : (remoteIp != null ? remoteIp.trim() : null);
        workerEntity.setIpAddress(ipAddress);
        workerEntity.setOsVersion(request.getOsVersion());
        workerEntity.setCpuCores(Math.max(1, request.getCpuCores()));
        workerEntity.setMemoryMb(Math.max(128, request.getMemoryMb()));
        workerEntity.setMaxConcurrency(Math.max(1, Math.min(64, request.getMaxConcurrency())));
        workerEntity.setActiveConcurrency(0);
        workerEntity.setStatus(WorkerStatus.REGISTERED);
        workerEntity.setSessionTokenHash(sessionTokenHash);
        workerEntity.setSessionTokenExpiresAt(sessionTokenExpiresAt);
        workerEntity.setRegisteredAt(now);
        workerEntity.setLastHeartbeatAt(now);

        try {
            if (request.getLabels() != null && !request.getLabels().isEmpty()) {
                workerEntity.setLabels(objectMapper.writeValueAsString(request.getLabels()));
            } else {
                workerEntity.setLabels("[]");
            }
            if (request.getMetadata() != null && !request.getMetadata().isEmpty()) {
                workerEntity.setMetadata(objectMapper.writeValueAsString(request.getMetadata()));
            }
        } catch (JacksonException e) {
            log.warn("Failed to serialize labels/metadata for worker [{}]", workerId, e);
        }

        workerRepository.saveAndFlush(workerEntity);

        // 4. Persist advertised browser capabilities (flush delete before insert to avoid Hibernate ActionQueue ordering conflict)
        capabilityRepository.deleteByWorkerIdAndWorkerIncarnationId(workerId, incarnationId);
        capabilityRepository.flush();
        if (request.getCapabilities() != null) {
            for (WorkerCapabilityDto capDto : request.getCapabilities()) {
                try {
                    BrowserEngine engine = BrowserEngine.valueOf(capDto.getBrowserEngine().trim().toUpperCase(Locale.ROOT));
                    WorkerCapabilityEntity capEntity = new WorkerCapabilityEntity(
                            workerId,
                            incarnationId,
                            engine,
                            capDto.getBrowserChannel(),
                            capDto.getBrowserVersion(),
                            capDto.getPlaywrightRevision()
                    );
                    capEntity.setSupportsHeadless(capDto.isSupportsHeadless());
                    capEntity.setSupportsHeaded(capDto.isSupportsHeaded());
                    capEntity.setExecutablePath(capDto.getExecutablePath());
                    capabilityRepository.save(capEntity);
                } catch (IllegalArgumentException e) {
                    log.warn("Ignored unsupported browser engine [{}] advertised by worker [{}]",
                            capDto.getBrowserEngine(), workerId);
                }
            }
        }

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "GRID_WORKER_REGISTERED",
                    null,
                    "worker:" + workerId,
                    ipAddress,
                    "worker-agent",
                    Map.of(
                            "workerId", workerId,
                            "workerIncarnationId", incarnationId,
                            "hostname", request.getHostname(),
                            "cpuCores", workerEntity.getCpuCores(),
                            "memoryMb", workerEntity.getMemoryMb(),
                            "maxConcurrency", workerEntity.getMaxConcurrency()
                    )
            );
        }

        log.info("Worker [{}] incarnation [{}] successfully registered with {} capabilities. Concurrency: {}",
                workerId, incarnationId,
                request.getCapabilities() != null ? request.getCapabilities().size() : 0,
                workerEntity.getMaxConcurrency());

        if (rabbitAdmin != null) {
            try {
                com.openautomate.config.messaging.RabbitMqTopologyConfiguration.declareWorkerQueues(rabbitAdmin, workerId);
                log.info("Declared dedicated worker queues on RabbitMQ for [{}]", workerId);
            } catch (Exception ex) {
                log.warn("Failed to declare RabbitMQ queues for worker [{}]: {}", workerId, ex.getMessage());
            }
        }

        return new WorkerRegistrationResponseDto(
                workerId,
                incarnationId,
                rawSessionToken,
                sessionTokenExpiresAt,
                gridProps.getHeartbeatIntervalSeconds(),
                workerEntity.getStatus().name(),
                now
        );
    }

    /**
     * Records a periodic heartbeat from an active worker incarnation.
     * Transitions status to ONLINE, updates concurrency and metrics, and extends session token lease.
     */
    @Transactional
    public WorkerHeartbeatResponseDto recordHeartbeat(String workerId, String incarnationId,
                                                      WorkerHeartbeatRequestDto request) {
        Optional<ExecutionWorkerEntity> workerOpt = workerRepository
                .findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId);

        if (workerOpt.isEmpty()) {
            log.warn("Heartbeat rejected: worker [{}] incarnation [{}] not found.", workerId, incarnationId);
            throw new StaleWorkerFencedException("Worker incarnation [" + workerId + ":" + incarnationId + "] not found or fenced.");
        }

        ExecutionWorkerEntity worker = workerOpt.get();
        if (worker.getStatus() == WorkerStatus.TERMINATED) {
            log.warn("Heartbeat rejected: worker [{}] incarnation [{}] is terminated.", workerId, incarnationId);
            throw new StaleWorkerFencedException("Worker incarnation [" + workerId + ":" + incarnationId + "] is terminated.");
        }

        Instant now = Instant.now();
        boolean drainRequested = worker.getStatus() == WorkerStatus.DRAINING;

        if (worker.getStatus() == WorkerStatus.REGISTERED) {
            worker.setStatus(WorkerStatus.ONLINE);
            log.info("Worker [{}] incarnation [{}] transitioned from REGISTERED to ONLINE", workerId, incarnationId);
        }

        int activeConcurrency = request != null ? Math.max(0, request.getActiveConcurrency()) : 0;
        worker.setActiveConcurrency(activeConcurrency);
        if (worker.getStatus() == WorkerStatus.ONLINE && activeConcurrency >= worker.getMaxConcurrency()) {
            worker.setStatus(WorkerStatus.BUSY);
        } else if (worker.getStatus() == WorkerStatus.BUSY && activeConcurrency < worker.getMaxConcurrency()) {
            worker.setStatus(WorkerStatus.ONLINE);
        }

        worker.setLastHeartbeatAt(now);

        int ttlSeconds = properties.getGrid() != null ? properties.getGrid().getSessionTokenTtlSeconds() : 30;
        Instant newExpiresAt = now.plusSeconds(ttlSeconds);
        worker.setSessionTokenExpiresAt(newExpiresAt);

        if (request != null && request.getMetrics() != null && !request.getMetrics().isEmpty()) {
            try {
                worker.setMetadata(objectMapper.writeValueAsString(request.getMetrics()));
            } catch (JacksonException e) {
                log.debug("Failed to serialize metrics for worker [{}]", workerId, e);
            }
        }

        workerRepository.save(worker);

        return new WorkerHeartbeatResponseDto(
                workerId,
                incarnationId,
                worker.getStatus().name(),
                now,
                newExpiresAt,
                drainRequested
        );
    }

    /**
     * Gracefully terminates a worker process incarnation on shutdown.
     */
    @Transactional
    public WorkerDeregisterResponseDto deregisterWorker(String workerId, String incarnationId) {
        Instant now = Instant.now();
        Optional<ExecutionWorkerEntity> workerOpt = workerRepository
                .findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId);

        if (workerOpt.isPresent()) {
            ExecutionWorkerEntity worker = workerOpt.get();
            worker.setStatus(WorkerStatus.TERMINATED);
            worker.setTerminatedAt(now);
            worker.setSessionTokenHash(null);
            workerRepository.save(worker);
            log.info("Worker [{}] incarnation [{}] gracefully deregistered and TERMINATED.",
                    workerId, incarnationId);
        }

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "GRID_WORKER_DEREGISTERED",
                    null,
                    "worker:" + workerId,
                    null,
                    "worker-agent",
                    Map.of("workerId", workerId, "workerIncarnationId", incarnationId)
            );
        }

        return new WorkerDeregisterResponseDto(
                workerId,
                incarnationId,
                WorkerStatus.TERMINATED.name(),
                now
        );
    }

    /**
     * Retrieves all active (non-terminated) grid workers for administrative monitoring.
     */
    @Transactional(readOnly = true)
    public List<GridWorkerSummaryDto> getActiveWorkers() {
        return getWorkers(false);
    }

    /**
     * Retrieves grid workers with optional inclusion of terminated workers.
     */
    @Transactional(readOnly = true)
    public List<GridWorkerSummaryDto> getWorkers(boolean includeTerminated) {
        List<ExecutionWorkerEntity> workers = includeTerminated
                ? workerRepository.findAll()
                : workerRepository.findAllByStatusNotIn(List.of(WorkerStatus.TERMINATED));
        return workers.stream().map(this::toSummaryDto).collect(Collectors.toList());
    }

    /**
     * Retrieves details for a specific active worker by its workerId.
     */
    @Transactional(readOnly = true)
    public GridWorkerSummaryDto getWorker(String workerId) {
        List<ExecutionWorkerEntity> activeWorkers = workerRepository.findAllByWorkerIdAndStatusNotIn(
                workerId, List.of(WorkerStatus.TERMINATED)
        );

        if (activeWorkers.isEmpty()) {
            throw new IllegalArgumentException("No active worker found with workerId: " + workerId);
        }

        return toSummaryDto(activeWorkers.get(0));
    }

    /**
     * Administratively requests a worker to enter DRAINING status.
     */
    @Transactional
    public GridWorkerSummaryDto drainWorker(String workerId) {
        return drainWorker(workerId, null);
    }

    /**
     * Fenced administrative worker drain initiation conditional on exact worker incarnation.
     */
    @Transactional
    public GridWorkerSummaryDto drainWorker(String workerId, String workerIncarnationId) {
        ExecutionWorkerEntity worker;
        if (workerIncarnationId != null && !workerIncarnationId.isBlank()) {
            worker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, workerIncarnationId)
                    .orElseThrow(() -> new IllegalArgumentException("No worker found with workerId: " + workerId + " and incarnation: " + workerIncarnationId));
        } else {
            List<ExecutionWorkerEntity> activeWorkers = workerRepository.findAllByWorkerIdAndStatusNotIn(
                    workerId, List.of(WorkerStatus.TERMINATED, WorkerStatus.OFFLINE)
            );
            if (activeWorkers.isEmpty()) {
                activeWorkers = workerRepository.findAllByWorkerIdAndStatusNotIn(
                        workerId, List.of(WorkerStatus.TERMINATED)
                );
            }
            if (activeWorkers.isEmpty()) {
                throw new IllegalArgumentException("No active worker found with workerId: " + workerId);
            }
            worker = activeWorkers.get(0);
        }

        int rowsUpdated = workerRepository.initiateDrainDbClock(worker.getWorkerId(), worker.getWorkerIncarnationId());
        if (rowsUpdated == 0) {
            throw new IllegalStateException("Worker [" + workerId + "] incarnation [" + worker.getWorkerIncarnationId()
                    + "] cannot be drained: current status is " + worker.getStatus() + " or worker is fenced");
        }

        worker = workerRepository.findByWorkerIdAndWorkerIncarnationId(worker.getWorkerId(), worker.getWorkerIncarnationId())
                .orElse(worker);

        log.info("Worker [{}] incarnation [{}] marked as DRAINING by administrator (drainStartedAt={})",
                workerId, worker.getWorkerIncarnationId(), worker.getDrainStartedAt());

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "WORKER_DRAIN_INITIATED",
                    null,
                    "system:grid-admin",
                    null,
                    null,
                    Map.of("workerId", workerId, "workerIncarnationId", worker.getWorkerIncarnationId())
            );
            // Backward-compatible alias
            auditService.recordAuditEvent(
                    "GRID_WORKER_DRAINED",
                    null,
                    "system:grid-admin",
                    null,
                    null,
                    Map.of("workerId", workerId, "workerIncarnationId", worker.getWorkerIncarnationId())
            );
        }

        return toSummaryDto(worker);
    }

    /**
     * Administratively resumes a worker from DRAINING status back to active duty.
     */
    @Transactional
    public GridWorkerSummaryDto resumeWorker(String workerId) {
        return resumeWorker(workerId, null);
    }

    /**
     * Fenced administrative worker resume conditional on exact worker incarnation.
     */
    @Transactional
    public GridWorkerSummaryDto resumeWorker(String workerId, String workerIncarnationId) {
        ExecutionWorkerEntity worker;
        if (workerIncarnationId != null && !workerIncarnationId.isBlank()) {
            worker = workerRepository.findByWorkerIdAndWorkerIncarnationId(workerId, workerIncarnationId)
                    .orElseThrow(() -> new IllegalArgumentException("No worker found with workerId: " + workerId + " and incarnation: " + workerIncarnationId));
        } else {
            List<ExecutionWorkerEntity> activeWorkers = workerRepository.findAllByWorkerIdAndStatusNotIn(
                    workerId, List.of(WorkerStatus.TERMINATED)
            );
            if (activeWorkers.isEmpty()) {
                throw new IllegalArgumentException("No active worker found with workerId: " + workerId);
            }
            worker = activeWorkers.get(0);
        }

        int rowsUpdated = workerRepository.resumeDrainDbClock(worker.getWorkerId(), worker.getWorkerIncarnationId());
        if (rowsUpdated == 0) {
            throw new IllegalStateException("Worker [" + workerId + "] incarnation [" + worker.getWorkerIncarnationId()
                    + "] cannot be resumed: worker is not in DRAINING status or is fenced");
        }

        worker = workerRepository.findByWorkerIdAndWorkerIncarnationId(worker.getWorkerId(), worker.getWorkerIncarnationId())
                .orElse(worker);
        log.info("Worker [{}] incarnation [{}] resumed from DRAINING to {}", workerId, worker.getWorkerIncarnationId(), worker.getStatus());

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "GRID_WORKER_RESUMED",
                    null,
                    "system:grid-admin",
                    null,
                    null,
                    Map.of("workerId", workerId, "workerIncarnationId", worker.getWorkerIncarnationId())
            );
        }

        return toSummaryDto(worker);
    }

    /**
     * Completes a graceful drain upon receiving a verified completion event from the worker daemon.
     * Enforces conditional CAS: WHERE worker_id = :workerId AND worker_incarnation_id = :incarnationId AND status = 'DRAINING'.
     * Sets status = 'OFFLINE', drained_at = clock_timestamp().
     * Emits WORKER_DRAIN_COMPLETED exactly once if rowsUpdated == 1.
     */
    @Transactional
    public boolean completeDrain(String workerId, String workerIncarnationId) {
        if (workerId == null || workerIncarnationId == null) {
            return false;
        }

        int rowsUpdated = workerRepository.completeDrainDbClock(
                workerId, workerIncarnationId, WorkerStatus.DRAINING.name(), WorkerStatus.OFFLINE.name()
        );

        if (rowsUpdated == 1) {
            log.info("Worker [{}] incarnation [{}] completed graceful drain -> OFFLINE", workerId, workerIncarnationId);
            if (auditService != null) {
                auditService.recordAuditEvent(
                        "WORKER_DRAIN_COMPLETED",
                        null,
                        "system:worker-grid",
                        null,
                        null,
                        Map.of("workerId", workerId, "workerIncarnationId", workerIncarnationId)
                );
            }
            return true;
        } else {
            log.debug("Worker [{}] incarnation [{}] drain completion ignored: worker not in DRAINING status (rowsUpdated=0)",
                    workerId, workerIncarnationId);
            return false;
        }
    }

    /**
     * Administratively terminates an active worker process incarnation.
     */
    @Transactional
    public GridWorkerSummaryDto terminateWorker(String workerId) {
        List<ExecutionWorkerEntity> activeWorkers = workerRepository.findAllByWorkerIdAndStatusNotIn(
                workerId, List.of(WorkerStatus.TERMINATED)
        );

        if (activeWorkers.isEmpty()) {
            throw new IllegalArgumentException("No active worker found with workerId: " + workerId);
        }

        ExecutionWorkerEntity worker = activeWorkers.get(0);
        worker.setStatus(WorkerStatus.TERMINATED);
        worker.setTerminatedAt(Instant.now());
        worker.setSessionTokenHash(null);
        workerRepository.save(worker);
        log.info("Worker [{}] administratively TERMINATED by administrator", workerId);

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "GRID_WORKER_TERMINATED_ADMIN",
                    null,
                    "system:grid-admin",
                    null,
                    "admin-console",
                    Map.of("workerId", workerId, "workerIncarnationId", worker.getWorkerIncarnationId())
            );
        }

        return toSummaryDto(worker);
    }

    private GridWorkerSummaryDto toSummaryDto(ExecutionWorkerEntity entity) {
        GridWorkerSummaryDto dto = new GridWorkerSummaryDto();
        dto.setWorkerId(entity.getWorkerId());
        dto.setWorkerIncarnationId(entity.getWorkerIncarnationId());
        dto.setHostname(entity.getHostname());
        dto.setIpAddress(entity.getIpAddress());
        dto.setOs(entity.getOs());
        dto.setOsVersion(entity.getOsVersion());
        dto.setArchitecture(entity.getArchitecture());
        dto.setCpuCores(entity.getCpuCores());
        dto.setMemoryMb(entity.getMemoryMb());
        dto.setMaxConcurrency(entity.getMaxConcurrency());
        dto.setActiveConcurrency(entity.getActiveConcurrency());
        dto.setStatus(entity.getStatus().name());
        dto.setRegisteredAt(entity.getRegisteredAt());
        dto.setLastHeartbeatAt(entity.getLastHeartbeatAt());

        if (entity.getLabels() != null && !entity.getLabels().isBlank()) {
            try {
                List<String> labels = objectMapper.readValue(entity.getLabels(), new TypeReference<List<String>>() {});
                dto.setLabels(labels);
            } catch (Exception e) {
                dto.setLabels(Collections.emptyList());
            }
        }

        List<WorkerCapabilityEntity> capabilities = capabilityRepository
                .findByWorkerIdAndWorkerIncarnationId(entity.getWorkerId(), entity.getWorkerIncarnationId());

        List<WorkerCapabilityDto> capDtos = capabilities.stream().map(c -> new WorkerCapabilityDto(
                c.getBrowserEngine().name(),
                c.getBrowserChannel(),
                c.getBrowserVersion(),
                c.getPlaywrightRevision(),
                c.isSupportsHeadless(),
                c.isSupportsHeaded(),
                c.getExecutablePath()
        )).collect(Collectors.toList());

        dto.setCapabilities(capDtos);
        return dto;
    }
}

