package com.openautomate.service.grid;

import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.security.GridWorkerAuthenticationToken;
import com.openautomate.security.GridWorkerPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Service managing cryptographically secure ephemeral session tokens (owk_sess_...) for
 * Distributed Grid Workers.
 */
@Service
public class GridSessionTokenService {

    private static final Logger log = LoggerFactory.getLogger(GridSessionTokenService.class);
    public static final String SESSION_TOKEN_PREFIX = "owk_sess_";

    private final SecureRandom secureRandom = new SecureRandom();
    private final ExecutionWorkerJpaRepository workerRepository;

    public GridSessionTokenService(ExecutionWorkerJpaRepository workerRepository) {
        this.workerRepository = workerRepository;
    }

    /**
     * Generates a new random session token conforming to: owk_sess_<keyId:12>_<secret:43>
     * Provides 256 bits of entropy.
     */
    public String generateSessionToken() {
        byte[] keyIdBytes = new byte[9]; // 12 base64 chars
        byte[] secretBytes = new byte[32]; // ~43 base64 chars
        secureRandom.nextBytes(keyIdBytes);
        secureRandom.nextBytes(secretBytes);

        String keyId = Base64.getUrlEncoder().withoutPadding().encodeToString(keyIdBytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(secretBytes);

        return SESSION_TOKEN_PREFIX + keyId + "_" + secret;
    }

    /**
     * Computes the SHA-256 hex digest of a session token for secure database storage.
     */
    public String hashToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Session token cannot be empty");
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawToken.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    /**
     * Authenticates an incoming session token presented by an execution worker.
     *
     * @param candidateToken raw Bearer token starting with owk_sess_
     * @param workerIdHeader optional X-Worker-Id header from HTTP request
     * @return authenticated GridWorkerAuthenticationToken with ROLE_GRID_WORKER
     */
    @Transactional(readOnly = true)
    public Authentication authenticateSessionToken(String candidateToken, String workerIdHeader) {
        if (candidateToken == null || !candidateToken.startsWith(SESSION_TOKEN_PREFIX)) {
            throw new BadCredentialsException("Invalid worker session token format.");
        }

        String tokenHash = hashToken(candidateToken);
        Optional<ExecutionWorkerEntity> workerOpt = workerRepository.findBySessionTokenHash(tokenHash);

        if (workerOpt.isEmpty()) {
            log.warn("Session token authentication failed: token not found or already invalidated.");
            throw new BadCredentialsException("Worker session token is invalid or does not exist.");
        }

        ExecutionWorkerEntity worker = workerOpt.get();

        if (!"SHARED_GRID".equals(worker.getWorkerScope())) {
            log.warn("Worker [{}] rejected on Grid endpoint: scope is {}.",
                    worker.getWorkerId(), worker.getWorkerScope());
            throw new BadCredentialsException("Personal Agent session cannot authenticate as a Grid worker.");
        }

        if (worker.getStatus() == WorkerStatus.TERMINATED) {
            log.warn("Worker [{}] incarnation [{}] rejected: status is TERMINATED.",
                    worker.getWorkerId(), worker.getWorkerIncarnationId());
            throw new BadCredentialsException("Worker incarnation is terminated.");
        }

        if (worker.getStatus() == WorkerStatus.OFFLINE) {
            log.warn("Worker [{}] rejected: status is OFFLINE.", worker.getWorkerId());
            throw new BadCredentialsException("Worker status is offline; re-registration required.");
        }

        Instant now = Instant.now();
        if (worker.getSessionTokenExpiresAt() != null && worker.getSessionTokenExpiresAt().isBefore(now)) {
            log.warn("Worker [{}] rejected: session token expired at {}.",
                    worker.getWorkerId(), worker.getSessionTokenExpiresAt());
            throw new BadCredentialsException("Worker session token has expired.");
        }

        if (workerIdHeader != null && !workerIdHeader.isBlank() &&
                !workerIdHeader.trim().equalsIgnoreCase(worker.getWorkerId())) {
            log.warn("Worker ID header mismatch: header='{}', authenticated='{}'",
                    workerIdHeader, worker.getWorkerId());
            throw new BadCredentialsException("X-Worker-Id header does not match authenticated session.");
        }

        GridWorkerPrincipal principal = new GridWorkerPrincipal(
                worker.getWorkerId(),
                worker.getWorkerIncarnationId(),
                "SESSION"
        );

        return new GridWorkerAuthenticationToken(principal);
    }
}

