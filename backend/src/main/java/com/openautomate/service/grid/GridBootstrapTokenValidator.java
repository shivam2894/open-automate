package com.openautomate.service.grid;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.security.GridWorkerAuthenticationToken;
import com.openautomate.security.GridWorkerPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Validates Worker Bootstrap Tokens for Phase 11A and Phase 11B worker registration.
 * Performs constant-time comparison to prevent timing side-channel attacks.
 */
@Service
public class GridBootstrapTokenValidator {

    private static final Logger log = LoggerFactory.getLogger(GridBootstrapTokenValidator.class);
    private final OpenAutomateProperties properties;

    public GridBootstrapTokenValidator(OpenAutomateProperties properties) {
        this.properties = properties;
    }

    /**
     * Authenticates a candidate raw Bearer token presented by an execution worker.
     *
     * @param candidateToken raw Bearer token (e.g. owk_boot_...)
     * @param workerIdHeader optional X-Worker-Id header from request
     * @return authenticated GridWorkerAuthenticationToken with ROLE_GRID_WORKER
     * @throws BadCredentialsException if token is missing, invalid, or mismatched
     * @throws AccessDeniedException   if Grid subsystem is disabled
     */
    public Authentication authenticateBootstrapToken(String candidateToken, String workerIdHeader) {
        OpenAutomateProperties.GridProperties gridProps = properties.getGrid();

        if (gridProps == null || !gridProps.isEnabled()) {
            log.warn("Rejected worker authentication attempt: Distributed Grid subsystem is disabled.");
            throw new AccessDeniedException("Distributed Grid subsystem is disabled on this Control Plane.");
        }

        String configuredBootstrapToken = gridProps.getBootstrapToken();
        if (configuredBootstrapToken == null || configuredBootstrapToken.isBlank()) {
            log.warn("Rejected worker authentication attempt: No grid bootstrap token is configured on Control Plane.");
            throw new BadCredentialsException("Control Plane has no active grid bootstrap token configured.");
        }

        if (candidateToken == null || candidateToken.isBlank()) {
            throw new BadCredentialsException("Worker bootstrap token is missing.");
        }

        byte[] candidateDigest = computeDigest(candidateToken.trim());
        byte[] expectedDigest = computeDigest(configuredBootstrapToken.trim());

        if (!MessageDigest.isEqual(candidateDigest, expectedDigest)) {
            log.warn("Worker bootstrap token validation failed (digest mismatch).");
            throw new BadCredentialsException("Worker bootstrap token verification failed.");
        }

        String effectiveWorkerId = (workerIdHeader != null && !workerIdHeader.isBlank())
                ? workerIdHeader.trim()
                : "grid-worker";

        log.info("Worker '{}' successfully authenticated via bootstrap credential.", effectiveWorkerId);
        GridWorkerPrincipal principal = new GridWorkerPrincipal(effectiveWorkerId, "BOOTSTRAP");
        return new GridWorkerAuthenticationToken(principal);
    }

    private byte[] computeDigest(String secret) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return md.digest(secret.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}

