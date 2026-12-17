package com.openautomate.service.localagent;

import com.openautomate.dto.localagent.*;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.LocalAgentCredentialJpaRepository;
import com.openautomate.repository.LocalAgentPairingTokenJpaRepository;
import com.openautomate.repository.WorkerCapabilityJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.LocalAgentCredentialEntity;
import com.openautomate.repository.entity.LocalAgentPairingTokenEntity;
import com.openautomate.repository.entity.WorkerCapabilityEntity;
import com.openautomate.security.LocalAgentAuthenticationToken;
import com.openautomate.security.LocalAgentPrincipal;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class LocalAgentAuthService {

    private static final Logger log = LoggerFactory.getLogger(LocalAgentAuthService.class);

    public static final String PAIRING_TOKEN_PREFIX = "oap_";
    public static final String AGENT_CREDENTIAL_PREFIX = "oat_pa_";
    public static final String SESSION_TOKEN_PREFIX = "owk_sess_";
    public static final int PAIRING_TTL_SECONDS = 300;
    public static final int SESSION_TTL_SECONDS = 300;
    public static final String PERSONAL_AGENT_SCOPE = "PERSONAL_AGENT";

    private final SecureRandom secureRandom = new SecureRandom();
    private final LocalAgentPairingTokenJpaRepository pairingTokenRepository;
    private final LocalAgentCredentialJpaRepository credentialRepository;
    private final ExecutionWorkerJpaRepository workerRepository;
    private final WorkerCapabilityJpaRepository capabilityRepository;
    private final JdbcTemplate jdbcTemplate;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper;

    private final Map<UUID, Deque<Instant>> pairingRateWindows = new ConcurrentHashMap<>();

    @Value("${openautomate.local-agent.min-supported-agent-version:1.0.0}")
    private String minSupportedAgentVersion = "1.0.0";

    @Value("${openautomate.local-agent.supported-protocol-version:1.0}")
    private String supportedProtocolVersion = "1.0";

    @Value("${openautomate.local-agent.keyset-sequence:1}")
    private long serverKeysetSequence = 1L;

    @Value("${openautomate.local-agent.keyset-payload-digest:}")
    private String serverKeysetPayloadDigest = "";

    @Value("${openautomate.local-agent.min-keyset-sequence:1}")
    private long serverMinKeysetSequence = 1L;

    @Value("${openautomate.local-agent.pairing-rate-limit-per-minute:10}")
    private int pairingRateLimitPerMinute = 10;

    public LocalAgentAuthService(
            LocalAgentPairingTokenJpaRepository pairingTokenRepository,
            LocalAgentCredentialJpaRepository credentialRepository,
            ExecutionWorkerJpaRepository workerRepository,
            JdbcTemplate jdbcTemplate,
            SecurityAuditService auditService,
            ObjectMapper objectMapper) {
        this(pairingTokenRepository, credentialRepository, workerRepository, null, jdbcTemplate, auditService, objectMapper);
    }

    @Autowired
    public LocalAgentAuthService(
            LocalAgentPairingTokenJpaRepository pairingTokenRepository,
            LocalAgentCredentialJpaRepository credentialRepository,
            ExecutionWorkerJpaRepository workerRepository,
            @Autowired(required = false) WorkerCapabilityJpaRepository capabilityRepository,
            JdbcTemplate jdbcTemplate,
            @Autowired(required = false) SecurityAuditService auditService,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.pairingTokenRepository = pairingTokenRepository;
        this.credentialRepository = credentialRepository;
        this.workerRepository = workerRepository;
        this.capabilityRepository = capabilityRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.auditService = auditService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    @Transactional
    public PairingTokenResponse generatePairingToken(UUID userId, String userEmail, CreatePairingTokenRequest request) {
        if (userId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated user is required");
        }
        enforcePairingRateLimit(userId);

        String rawCode = PAIRING_TOKEN_PREFIX + randomTokenSegment(24);
        String tokenHash = hashToken(rawCode);
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(PAIRING_TTL_SECONDS);

        LocalAgentPairingTokenEntity entity = new LocalAgentPairingTokenEntity();
        entity.setUserId(userId);
        entity.setTokenHash(tokenHash);
        if (request != null && request.getSuggestedDisplayName() != null && !request.getSuggestedDisplayName().isBlank()) {
            entity.setSuggestedDisplayName(request.getSuggestedDisplayName().trim());
        }
        entity.setExpiresAt(expiresAt);
        entity.setCreatedAt(now);
        pairingTokenRepository.save(entity);

        recordAudit("LOCAL_AGENT_PAIRING_TOKEN_CREATED", userId, userEmail, entity.getId().toString(),
                Map.of("ttlSeconds", PAIRING_TTL_SECONDS));

        return new PairingTokenResponse(rawCode, expiresAt.toString(), PAIRING_TTL_SECONDS);
    }

    @Transactional
    public LocalAgentRegisterResponse registerAgent(LocalAgentRegisterRequest req) {
        validateAgentCompatibility(req.getAgentVersion(), req.getProtocolVersion());
        if (req.getPairingCode() == null || !req.getPairingCode().startsWith(PAIRING_TOKEN_PREFIX)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid pairing code format");
        }

        String tokenHash = hashToken(req.getPairingCode());
        String normalizedWorkerId = req.getWorkerId().trim();

        // Atomic PostgreSQL single-use consumption
        List<Map<String, Object>> consumed = jdbcTemplate.queryForList("""
            UPDATE public.local_agent_pairing_tokens
            SET consumed_at = clock_timestamp(),
                consumed_by_worker_id = ?
            WHERE token_hash = ?
              AND consumed_at IS NULL
              AND expires_at > clock_timestamp()
            RETURNING id, user_id, suggested_display_name
            """, normalizedWorkerId, tokenHash);

        if (consumed.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Pairing code is invalid, expired, or already consumed");
        }

        Map<String, Object> row = consumed.get(0);
        UUID ownerUserId = (UUID) row.get("user_id");
        String suggestedName = (String) row.get("suggested_display_name");

        Optional<LocalAgentCredentialEntity> existingCred = credentialRepository.findById(normalizedWorkerId);
        if (existingCred.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    existingCred.get().getRevokedAt() != null
                            ? "Worker ID was previously revoked; generate a new worker ID"
                            : "Worker ID is already registered");
        }

        String rawCredential = AGENT_CREDENTIAL_PREFIX + randomTokenSegment(9) + "_" + randomTokenSegment(32);
        String credentialHash = hashToken(rawCredential);
        String displayName = (req.getDisplayName() != null && !req.getDisplayName().isBlank())
                ? req.getDisplayName().trim()
                : (suggestedName != null && !suggestedName.isBlank() ? suggestedName : normalizedWorkerId);

        Instant now = Instant.now();
        LocalAgentCredentialEntity cred = new LocalAgentCredentialEntity();
        cred.setWorkerId(normalizedWorkerId);
        cred.setOwnerUserId(ownerUserId);
        cred.setCredentialHash(credentialHash);
        cred.setDisplayName(displayName);
        cred.setCreatedAt(now);
        cred.setUpdatedAt(now);
        credentialRepository.save(cred);

        String rawSessionToken = SESSION_TOKEN_PREFIX + randomTokenSegment(9) + "_" + randomTokenSegment(32);
        String sessionHash = hashToken(rawSessionToken);

        terminatePreviousIncarnations(normalizedWorkerId, req.getWorkerIncarnationId().trim(), now);
        upsertPersonalWorkerIncarnation(
                normalizedWorkerId,
                req.getWorkerIncarnationId().trim(),
                ownerUserId,
                req.getOs(),
                req.getArch(),
                req.getAgentVersion(),
                req.getProtocolVersion(),
                req.getCapabilities(),
                sessionHash,
                now);

        recordAudit("LOCAL_AGENT_PAIRED", ownerUserId, null, normalizedWorkerId,
                Map.of("workerIncarnationId", req.getWorkerIncarnationId().trim(),
                        "os", req.getOs(),
                        "arch", req.getArch(),
                        "agentVersion", req.getAgentVersion()));

        LocalAgentRegisterResponse resp = new LocalAgentRegisterResponse();
        resp.setWorkerId(normalizedWorkerId);
        resp.setWorkerIncarnationId(req.getWorkerIncarnationId().trim());
        resp.setAgentCredential(rawCredential);
        resp.setSessionToken(rawSessionToken);
        resp.setSessionExpiresInSeconds(SESSION_TTL_SECONDS);
        resp.setServerKeysetSequence(serverKeysetSequence);
        resp.setServerKeysetPayloadDigest(serverKeysetPayloadDigest);
        resp.setServerMinKeysetSequence(serverMinKeysetSequence);
        return resp;
    }

    @Transactional
    public LocalAgentSessionResponse establishSession(LocalAgentPrincipal principal, LocalAgentSessionRequest req) {
        if (principal == null || !"AGENT_CREDENTIAL".equals(principal.getTokenType())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Long-lived Personal Agent credential required");
        }
        String normalizedWorkerId = req.getWorkerId().trim();
        if (!normalizedWorkerId.equals(principal.getWorkerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Worker ID does not match authenticated credential");
        }
        validateAgentCompatibility(req.getAgentVersion(), req.getProtocolVersion());

        LocalAgentCredentialEntity cred = credentialRepository.findById(normalizedWorkerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Unknown Personal Agent"));
        if (cred.getRevokedAt() != null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Personal Agent credential has been revoked");
        }

        Instant now = Instant.now();
        String incarnationId = req.getWorkerIncarnationId().trim();
        terminatePreviousIncarnations(normalizedWorkerId, incarnationId, now);

        String rawSessionToken = SESSION_TOKEN_PREFIX + randomTokenSegment(9) + "_" + randomTokenSegment(32);
        String sessionHash = hashToken(rawSessionToken);
        upsertPersonalWorkerIncarnation(
                normalizedWorkerId,
                incarnationId,
                cred.getOwnerUserId(),
                req.getOs(),
                req.getArch(),
                req.getAgentVersion(),
                req.getProtocolVersion(),
                req.getCapabilities(),
                sessionHash,
                now);

        recordAudit("LOCAL_AGENT_SESSION_STARTED", cred.getOwnerUserId(), null, normalizedWorkerId,
                Map.of("workerIncarnationId", incarnationId, "agentVersion", req.getAgentVersion()));

        LocalAgentSessionResponse resp = new LocalAgentSessionResponse();
        resp.setSessionToken(rawSessionToken);
        resp.setSessionExpiresInSeconds(SESSION_TTL_SECONDS);
        resp.setServerKeysetSequence(serverKeysetSequence);
        resp.setServerKeysetPayloadDigest(serverKeysetPayloadDigest);
        resp.setServerMinKeysetSequence(serverMinKeysetSequence);
        return resp;
    }

    @Transactional(readOnly = true)
    public Authentication authenticateLongLivedCredential(String rawCredential, String workerIdHeader) {
        if (rawCredential == null || !rawCredential.startsWith(AGENT_CREDENTIAL_PREFIX)) {
            throw new BadCredentialsException("Invalid Personal Agent credential format");
        }
        String hash = hashToken(rawCredential);
        LocalAgentCredentialEntity cred = credentialRepository.findByCredentialHashAndRevokedAtIsNull(hash)
                .orElseThrow(() -> new BadCredentialsException("Personal Agent credential is invalid or revoked"));

        if (workerIdHeader != null && !workerIdHeader.isBlank()
                && !workerIdHeader.trim().equals(cred.getWorkerId())) {
            throw new BadCredentialsException("X-Worker-Id header does not match credential");
        }

        LocalAgentPrincipal principal = new LocalAgentPrincipal(
                cred.getWorkerId(), null, cred.getOwnerUserId(), "AGENT_CREDENTIAL");
        return new LocalAgentAuthenticationToken(principal);
    }

    @Autowired(required = false)
    private com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Transactional(readOnly = true)
    public Authentication authenticateCancelAckToken(
            String rawCancelAckToken,
            String workerId,
            String assignmentId,
            String incarnationIdHeader) {
        if (rawCancelAckToken == null || rawCancelAckToken.isBlank()
                || workerId == null || workerId.isBlank()
                || assignmentId == null || assignmentId.isBlank()
                || assignmentRepository == null) {
            throw new BadCredentialsException("Invalid cancel-ack token or assignment target");
        }
        com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity assignment =
                assignmentRepository.findByAssignmentId(assignmentId)
                        .orElseThrow(() -> new BadCredentialsException("Assignment not found for cancel-ack token"));
        if (!workerId.equals(assignment.getWorkerId())) {
            throw new BadCredentialsException("Cancel-ack token workerId mismatch");
        }
        if (incarnationIdHeader != null && !incarnationIdHeader.isBlank()
                && !incarnationIdHeader.equals(assignment.getWorkerIncarnationId())) {
            throw new BadCredentialsException("Cancel-ack token incarnationId mismatch");
        }
        String storedHash = assignment.getCancelAckTokenHash();
        String presentedHash = hashToken(rawCancelAckToken);
        if (storedHash == null || !MessageDigest.isEqual(
                storedHash.getBytes(StandardCharsets.UTF_8),
                presentedHash.getBytes(StandardCharsets.UTF_8))) {
            throw new BadCredentialsException("Invalid cancel-ack token");
        }
        Instant now = Instant.now();
        if (assignment.getCancelAckExpiresAt() != null && !now.isBefore(assignment.getCancelAckExpiresAt())) {
            throw new BadCredentialsException("Cancel-ack token grace window expired");
        }
        UUID ownerUserId = credentialRepository.findById(workerId)
                .map(LocalAgentCredentialEntity::getOwnerUserId)
                .orElse(null);
        return new LocalAgentAuthenticationToken(
                new LocalAgentPrincipal(workerId, assignment.getWorkerIncarnationId(), ownerUserId, "CANCEL_ACK_TOKEN"));
    }

    @Transactional(readOnly = true)
    public Authentication authenticateSessionToken(String rawSessionToken, String workerIdHeader, String incarnationHeader) {
        if (rawSessionToken == null || !rawSessionToken.startsWith(SESSION_TOKEN_PREFIX)) {
            throw new BadCredentialsException("Invalid Personal Agent session token format");
        }
        String hash = hashToken(rawSessionToken);
        ExecutionWorkerEntity worker = workerRepository.findBySessionTokenHash(hash)
                .orElseThrow(() -> new BadCredentialsException("Personal Agent session token is invalid"));

        if (!PERSONAL_AGENT_SCOPE.equals(worker.getWorkerScope())) {
            throw new BadCredentialsException("Grid worker session cannot access Personal Agent endpoints");
        }
        if (worker.isFenced() || worker.getStatus() == WorkerStatus.TERMINATED || worker.getStatus() == WorkerStatus.OFFLINE) {
            throw new BadCredentialsException("Personal Agent incarnation is terminated or offline");
        }
        if (worker.getSessionTokenExpiresAt() != null && worker.getSessionTokenExpiresAt().isBefore(Instant.now())) {
            throw new BadCredentialsException("Personal Agent session token expired");
        }

        LocalAgentCredentialEntity cred = credentialRepository.findById(worker.getWorkerId())
                .orElseThrow(() -> new BadCredentialsException("Personal Agent credential record missing"));
        if (cred.getRevokedAt() != null) {
            throw new BadCredentialsException("Personal Agent credential has been revoked");
        }

        if (workerIdHeader != null && !workerIdHeader.isBlank()
                && !workerIdHeader.trim().equals(worker.getWorkerId())) {
            throw new BadCredentialsException("X-Worker-Id header mismatch");
        }
        if (incarnationHeader != null && !incarnationHeader.isBlank()
                && !incarnationHeader.trim().equals(worker.getWorkerIncarnationId())) {
            throw new BadCredentialsException("X-Worker-Incarnation-Id header mismatch");
        }

        LocalAgentPrincipal principal = new LocalAgentPrincipal(
                worker.getWorkerId(), worker.getWorkerIncarnationId(), cred.getOwnerUserId(), "SESSION");
        return new LocalAgentAuthenticationToken(principal);
    }

    @Transactional(readOnly = true)
    public List<LocalAgentSummaryDto> listOwnedAgents(UUID ownerUserId) {
        List<LocalAgentCredentialEntity> creds =
                credentialRepository.findByOwnerUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(ownerUserId);
        List<LocalAgentSummaryDto> result = new ArrayList<>();
        for (LocalAgentCredentialEntity cred : creds) {
            List<ExecutionWorkerEntity> workers = workerRepository.findAllByWorkerId(cred.getWorkerId());
            ExecutionWorkerEntity latest = workers.stream()
                    .max(Comparator.comparing(ExecutionWorkerEntity::getRegisteredAt))
                    .orElse(null);

            LocalAgentSummaryDto dto = new LocalAgentSummaryDto();
            dto.setWorkerId(cred.getWorkerId());
            dto.setDisplayName(cred.getDisplayName());
            dto.setPairedAt(cred.getCreatedAt() != null ? cred.getCreatedAt().toString() : null);
            dto.setServerTime(Instant.now().toString());
            if (latest != null) {
                dto.setStatus(latest.getStatus() != null ? latest.getStatus().name() : "OFFLINE");
                dto.setOs(latest.getOs());
                dto.setArch(latest.getArchitecture());
                dto.setLastHeartbeatAt(latest.getLastHeartbeatAt() != null ? latest.getLastHeartbeatAt().toString() : null);
                extractMetadataFields(latest.getMetadata(), dto);
            } else {
                dto.setStatus("OFFLINE");
            }
            result.add(dto);
        }
        return result;
    }

    @Transactional
    public LocalAgentSummaryDto renameOwnedAgent(UUID ownerUserId, String workerId, String newDisplayName) {
        LocalAgentCredentialEntity cred = credentialRepository.findById(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Local Agent not found"));
        if (!ownerUserId.equals(cred.getOwnerUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not own this Local Agent");
        }
        if (cred.getRevokedAt() != null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Local Agent has been revoked");
        }

        String trimmed = newDisplayName != null ? newDisplayName.trim() : "";
        if (trimmed.isEmpty() || trimmed.length() > 80) {
            throw new IllegalArgumentException("displayName must be between 1 and 80 characters");
        }
        if (!trimmed.equals(cred.getDisplayName())) {
            cred.setDisplayName(trimmed);
            cred.setUpdatedAt(Instant.now());
            credentialRepository.save(cred);
        }

        return listOwnedAgents(ownerUserId).stream()
                .filter(a -> a.getWorkerId().equals(workerId))
                .findFirst()
                .orElseThrow();
    }

    @Transactional
    public void revokeAgent(UUID ownerUserId, String userEmail, String workerId) {
        LocalAgentCredentialEntity cred = credentialRepository.findById(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Local Agent not found"));
        if (!ownerUserId.equals(cred.getOwnerUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not own this Local Agent");
        }

        Instant now = Instant.now();
        if (cred.getRevokedAt() == null) {
            cred.setRevokedAt(now);
            cred.setUpdatedAt(now);
            credentialRepository.save(cred);
        }

        // Invalidate all runtime sessions and terminate active incarnations
        jdbcTemplate.update("""
            UPDATE public.execution_workers
            SET status = 'TERMINATED',
                is_fenced = TRUE,
                session_token_hash = NULL,
                session_token_expires_at = NULL,
                terminated_at = COALESCE(terminated_at, clock_timestamp()),
                updated_at = clock_timestamp()
            WHERE worker_id = ?
              AND worker_scope = 'PERSONAL_AGENT'
            """, workerId);

        // 1. Cancel QUEUED executions targeting this agent
        jdbcTemplate.update("""
            UPDATE public.executions
            SET status = 'CANCELLED',
                cancellation_reason = 'AGENT_REVOKED',
                cancellation_requested_at = COALESCE(cancellation_requested_at, clock_timestamp()),
                end_time = COALESCE(end_time, clock_timestamp())
            WHERE target_worker_id = ?
              AND execution_target = 'PERSONAL_AGENT'
              AND status = 'QUEUED'
            """, workerId);

        jdbcTemplate.update("""
            UPDATE public.execution_dispatch_queue
            SET status = 'CANCELLED'
            WHERE target_worker_id = ?
              AND target_scope = 'PERSONAL_AGENT'
              AND status = 'QUEUED'
            """, workerId);

        // 2. Cancel unstarted DISPATCHED executions (started_at IS NULL) and fence assignments
        jdbcTemplate.update("""
            UPDATE public.executions e
            SET status = 'CANCELLED',
                cancellation_reason = 'AGENT_REVOKED_BEFORE_START',
                cancellation_requested_at = COALESCE(e.cancellation_requested_at, clock_timestamp()),
                end_time = COALESCE(e.end_time, clock_timestamp())
            FROM public.execution_worker_assignments ewa
            WHERE e.current_assignment_id = ewa.assignment_id
              AND ewa.worker_id = ?
              AND e.execution_target = 'PERSONAL_AGENT'
              AND e.status = 'DISPATCHED'
              AND ewa.started_at IS NULL
            """, workerId);

        jdbcTemplate.update("""
            UPDATE public.execution_worker_assignments
            SET status = 'FENCED'
            WHERE worker_id = ?
              AND started_at IS NULL
              AND status = 'ASSIGNED'
            """, workerId);

        // 3. Transition started RUNNING / WAITING_FOR_USER executions to CANCEL_PENDING and pin cancel_ack_expires_at
        jdbcTemplate.update("""
            UPDATE public.execution_worker_assignments ewa
            SET cancel_ack_expires_at = COALESCE(ewa.cancel_ack_expires_at,
                    COALESCE(e.last_heartbeat_at, clock_timestamp()) + INTERVAL '120 seconds')
            FROM public.executions e
            WHERE e.current_assignment_id = ewa.assignment_id
              AND ewa.worker_id = ?
              AND e.execution_target = 'PERSONAL_AGENT'
              AND e.status IN ('RUNNING', 'WAITING_FOR_USER', 'CANCEL_PENDING')
              AND ewa.started_at IS NOT NULL
            """, workerId);

        jdbcTemplate.update("""
            UPDATE public.executions e
            SET status = 'CANCEL_PENDING',
                cancellation_reason = COALESCE(e.cancellation_reason, 'AGENT_REVOKED'),
                cancellation_requested_at = COALESCE(e.cancellation_requested_at, clock_timestamp())
            FROM public.execution_worker_assignments ewa
            WHERE e.current_assignment_id = ewa.assignment_id
              AND ewa.worker_id = ?
              AND e.execution_target = 'PERSONAL_AGENT'
              AND e.status IN ('RUNNING', 'WAITING_FOR_USER')
              AND ewa.started_at IS NOT NULL
            """, workerId);

        recordAudit("LOCAL_AGENT_REVOKED", ownerUserId, userEmail, workerId, Map.of("revoked", true));
    }

    private void terminatePreviousIncarnations(String workerId, String newIncarnationId, Instant now) {
        List<ExecutionWorkerEntity> existing = workerRepository.findAllByWorkerId(workerId);
        for (ExecutionWorkerEntity w : existing) {
            if (!newIncarnationId.equals(w.getWorkerIncarnationId()) && w.getStatus() != WorkerStatus.TERMINATED) {
                w.setStatus(WorkerStatus.TERMINATED);
                w.setFenced(true);
                w.setSessionTokenHash(null);
                w.setSessionTokenExpiresAt(null);
                w.setTerminatedAt(now);
                w.setUpdatedAt(now);
                workerRepository.save(w);
            }
        }
    }

    private void upsertPersonalWorkerIncarnation(
            String workerId,
            String incarnationId,
            UUID ownerUserId,
            String os,
            String arch,
            String agentVersion,
            String protocolVersion,
            List<LocalAgentRegisterRequest.BrowserCapabilityDto> capabilities,
            String sessionTokenHash,
            Instant now) {
        ExecutionWorkerEntity worker = workerRepository
                .findByWorkerIdAndWorkerIncarnationId(workerId, incarnationId)
                .orElseGet(ExecutionWorkerEntity::new);
        worker.setWorkerId(workerId);
        worker.setWorkerIncarnationId(incarnationId);
        worker.setHostname(workerId);
        worker.setOs(os != null ? os.trim() : "unknown");
        worker.setArchitecture(arch != null ? arch.trim() : "unknown");
        worker.setOwnerUserId(ownerUserId);
        worker.setWorkerScope(PERSONAL_AGENT_SCOPE);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setFenced(false);
        worker.setSessionTokenHash(sessionTokenHash);
        worker.setSessionTokenExpiresAt(now.plusSeconds(SESSION_TTL_SECONDS));
        worker.setLastHeartbeatAt(now);
        worker.setUpdatedAt(now);
        if (worker.getRegisteredAt() == null) {
            worker.setRegisteredAt(now);
        }
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("agentVersion", agentVersion);
            meta.put("protocolVersion", protocolVersion);
            if (capabilities != null) {
                meta.put("capabilities", capabilities);
            }
            worker.setMetadata(objectMapper.writeValueAsString(meta));
        } catch (Exception ignored) {
            worker.setMetadata("{}");
        }
        workerRepository.save(worker);

        if (capabilityRepository != null) {
            capabilityRepository.deleteByWorkerIdAndWorkerIncarnationId(workerId, incarnationId);
            capabilityRepository.flush();
            if (capabilities != null) {
                for (LocalAgentRegisterRequest.BrowserCapabilityDto capDto : capabilities) {
                    if (capDto == null || capDto.getBrowserEngine() == null || capDto.getBrowserEngine().isBlank()) {
                        continue;
                    }
                    try {
                        BrowserEngine engine = BrowserEngine.valueOf(capDto.getBrowserEngine().trim().toUpperCase(Locale.ROOT));
                        WorkerCapabilityEntity capEntity = new WorkerCapabilityEntity(
                                workerId,
                                incarnationId,
                                engine,
                                engine.name().toLowerCase(Locale.ROOT),
                                capDto.getBrowserVersion() != null && !capDto.getBrowserVersion().isBlank()
                                        ? capDto.getBrowserVersion() : "playwright",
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
    }

    private void extractMetadataFields(String metadataJson, LocalAgentSummaryDto dto) {
        if (metadataJson == null || metadataJson.isBlank()) {
            return;
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = objectMapper.readValue(metadataJson, Map.class);
            if (map.get("agentVersion") != null) {
                dto.setAgentVersion(String.valueOf(map.get("agentVersion")));
            }
            if (map.get("capabilities") instanceof List<?> rawList) {
                List<LocalAgentRegisterRequest.BrowserCapabilityDto> caps = new ArrayList<>();
                for (Object item : rawList) {
                    if (item instanceof Map<?, ?> m) {
                        var cap = new LocalAgentRegisterRequest.BrowserCapabilityDto();
                        cap.setBrowserEngine(m.get("browserEngine") != null ? String.valueOf(m.get("browserEngine")) : null);
                        cap.setBrowserVersion(m.get("browserVersion") != null ? String.valueOf(m.get("browserVersion")) : null);
                        caps.add(cap);
                    }
                }
                dto.setBrowserCapabilities(caps);
            }
        } catch (Exception ignored) {
        }
    }

    private void validateAgentCompatibility(String agentVersion, String protocolVersion) {
        if (!supportedProtocolVersion.equals(protocolVersion != null ? protocolVersion.trim() : "")) {
            throw new ResponseStatusException(HttpStatus.UPGRADE_REQUIRED,
                    "Unsupported protocolVersion; expected " + supportedProtocolVersion);
        }
        if (compareSemver(agentVersion, minSupportedAgentVersion) < 0) {
            throw new ResponseStatusException(HttpStatus.UPGRADE_REQUIRED,
                    "Agent version " + agentVersion + " is below minimum supported " + minSupportedAgentVersion);
        }
    }

    static int compareSemver(String actual, String minimum) {
        int[] a = parseSemver(actual);
        int[] m = parseSemver(minimum);
        for (int i = 0; i < 3; i++) {
            if (a[i] != m[i]) {
                return Integer.compare(a[i], m[i]);
            }
        }
        return 0;
    }

    private static int[] parseSemver(String v) {
        int[] parts = new int[]{0, 0, 0};
        if (v == null || v.isBlank()) {
            return parts;
        }
        String[] raw = v.trim().split("\\.");
        for (int i = 0; i < Math.min(3, raw.length); i++) {
            try {
                parts[i] = Integer.parseInt(raw[i].replaceAll("[^0-9].*$", ""));
            } catch (NumberFormatException ignored) {
            }
        }
        return parts;
    }

    private synchronized void enforcePairingRateLimit(UUID userId) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(60);
        Deque<Instant> window = pairingRateWindows.computeIfAbsent(userId, k -> new ArrayDeque<>());
        while (!window.isEmpty() && window.peekFirst().isBefore(cutoff)) {
            window.pollFirst();
        }
        if (window.size() >= pairingRateLimitPerMinute) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Pairing token generation rate limit exceeded; please wait a minute");
        }
        window.addLast(now);
    }

    public String hashToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Token cannot be blank");
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawToken.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String randomTokenSegment(int byteLength) {
        byte[] bytes = new byte[byteLength];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void recordAudit(String action, UUID userId, String email, String targetId, Map<String, Object> metadata) {
        if (auditService == null) {
            return;
        }
        try {
            auditService.recordAuditEvent(
                    action,
                    userId,
                    email != null ? email : "local-agent",
                    targetId,
                    "local-agent-auth",
                    metadata);
        } catch (Exception ex) {
            log.warn("Audit persistence failed for {}: {}", action, ex.getMessage());
        }
    }
}
