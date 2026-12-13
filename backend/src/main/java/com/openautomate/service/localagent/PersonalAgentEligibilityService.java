package com.openautomate.service.localagent;

import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.LocalAgentCredentialJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.LocalAgentCredentialEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Evaluates Personal Local Agent eligibility and resolves an eligible online
 * Personal Agent for a user before execution or suite dispatch.
 */
@Service
public class PersonalAgentEligibilityService {

    public static final String PERSONAL_AGENT_SCOPE = "PERSONAL_AGENT";

    private final LocalAgentCredentialJpaRepository credentialRepository;
    private final ExecutionWorkerJpaRepository workerRepository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Value("${openautomate.local-agent.eligibility-heartbeat-window-seconds:30}")
    private long eligibilityHeartbeatWindowSeconds = 30L;

    @Value("${openautomate.local-agent.min-agent-version:1.0.0}")
    private String minSupportedAgentVersion = "1.0.0";

    @Value("${openautomate.local-agent.supported-protocol-version:1.0}")
    private String supportedProtocolVersion = "1.0";

    @Autowired
    public PersonalAgentEligibilityService(
            LocalAgentCredentialJpaRepository credentialRepository,
            ExecutionWorkerJpaRepository workerRepository,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Autowired(required = false) Clock clock) {
        this.credentialRepository = credentialRepository;
        this.workerRepository = workerRepository;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Resolves an eligible ONLINE Personal Agent workerId for the given user.
     * If {@code requestedTargetWorkerId} is non-blank, validates that specific agent;
     * otherwise selects the most recently heartbeating eligible agent owned by the user.
     *
     * @throws ResponseStatusException 409 CONFLICT if no eligible Personal Agent is available
     */
    public String resolveEligibleWorkerId(UUID ownerUserId, String requestedTargetWorkerId) {
        if (ownerUserId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Authenticated user is required to dispatch to a Personal Agent");
        }

        if (requestedTargetWorkerId != null && !requestedTargetWorkerId.isBlank()) {
            String trimmedId = requestedTargetWorkerId.trim();
            if (!isWorkerEligible(ownerUserId, trimmedId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Requested Personal Agent '" + trimmedId + "' is offline, revoked, fenced, or incompatible");
            }
            return trimmedId;
        }

        List<LocalAgentCredentialEntity> activeCredentials =
                credentialRepository.findByOwnerUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(ownerUserId);

        Optional<ExecutionWorkerEntity> best = activeCredentials.stream()
                .flatMap(cred -> findEligibleIncarnation(ownerUserId, cred.getWorkerId()).stream())
                .max(Comparator.comparing(ExecutionWorkerEntity::getLastHeartbeatAt));

        return best.map(ExecutionWorkerEntity::getWorkerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "No online Personal Agent available for your account"));
    }

    /**
     * Checks whether a specific Personal Agent workerId is currently eligible for dispatch:
     * owned by {@code ownerUserId}, non-revoked credential, non-fenced, non-terminated,
     * status ONLINE or BUSY, heartbeat within 30s window, and compatible protocol/agent version.
     */
    public boolean isWorkerEligible(UUID ownerUserId, String workerId) {
        if (ownerUserId == null || workerId == null || workerId.isBlank()) {
            return false;
        }
        Optional<LocalAgentCredentialEntity> credOpt =
                credentialRepository.findByWorkerIdAndOwnerUserId(workerId.trim(), ownerUserId);
        if (credOpt.isEmpty() || credOpt.get().getRevokedAt() != null) {
            return false;
        }
        return findEligibleIncarnation(ownerUserId, workerId.trim()).isPresent();
    }

    public Optional<ExecutionWorkerEntity> findEligibleIncarnation(UUID ownerUserId, String workerId) {
        Instant cutoff = clock.instant().minusSeconds(eligibilityHeartbeatWindowSeconds);
        return workerRepository.findAllByWorkerId(workerId).stream()
                .filter(w -> PERSONAL_AGENT_SCOPE.equals(w.getWorkerScope()))
                .filter(w -> ownerUserId.equals(w.getOwnerUserId()))
                .filter(w -> !w.isFenced())
                .filter(w -> w.getTerminatedAt() == null)
                .filter(w -> w.getStatus() == WorkerStatus.ONLINE || w.getStatus() == WorkerStatus.BUSY)
                .filter(w -> w.getLastHeartbeatAt() != null && !w.getLastHeartbeatAt().isBefore(cutoff))
                .filter(this::isCompatibleVersion)
                .max(Comparator.comparing(ExecutionWorkerEntity::getLastHeartbeatAt));
    }

    @SuppressWarnings("unchecked")
    private boolean isCompatibleVersion(ExecutionWorkerEntity worker) {
        if (worker.getMetadata() == null || worker.getMetadata().isBlank()) {
            return true;
        }
        try {
            Map<String, Object> meta = objectMapper.readValue(worker.getMetadata(), Map.class);
            Object protoObj = meta.get("protocolVersion");
            if (protoObj != null && !supportedProtocolVersion.equals(String.valueOf(protoObj).trim())) {
                return false;
            }
            Object verObj = meta.get("agentVersion");
            if (verObj != null && compareSemver(String.valueOf(verObj), minSupportedAgentVersion) < 0) {
                return false;
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private int compareSemver(String a, String b) {
        String[] pa = (a == null ? "0.0.0" : a.trim()).split("\\.");
        String[] pb = (b == null ? "0.0.0" : b.trim()).split("\\.");
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? parseIntSafe(pa[i]) : 0;
            int vb = i < pb.length ? parseIntSafe(pb[i]) : 0;
            if (va != vb) {
                return Integer.compare(va, vb);
            }
        }
        return 0;
    }

    private int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
