package com.openautomate.service.persistence;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.PlatformBootstrapStateJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.UserPlatformRoleJpaRepository;
import com.openautomate.repository.entity.PlatformBootstrapStateEntity;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.repository.entity.UserPlatformRoleEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import java.util.UUID;

/**
 * Service managing the crash-safe first-user deployment bootstrap protocol and
 * platform ownership state anchored in platform_bootstrap_state.
 */
@Service
public class PlatformBootstrapStateService {

    private static final Logger log = LoggerFactory.getLogger(PlatformBootstrapStateService.class);

    private final PlatformBootstrapStateJpaRepository bootstrapRepository;
    private final UserJpaRepository userRepository;
    private final UserPlatformRoleJpaRepository roleRepository;
    private final SecurityAuditEventJpaRepository auditRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final SecureRandom secureRandom = new SecureRandom();

    public PlatformBootstrapStateService(PlatformBootstrapStateJpaRepository bootstrapRepository,
                                         UserJpaRepository userRepository,
                                         UserPlatformRoleJpaRepository roleRepository,
                                         SecurityAuditEventJpaRepository auditRepository,
                                         PasswordEncoder passwordEncoder,
                                         JdbcTemplate jdbcTemplate) {
        this.bootstrapRepository = bootstrapRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.auditRepository = auditRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Ensures the singleton platform_bootstrap_state record exists.
     */
    @Transactional
    public PlatformBootstrapStateEntity ensureBootstrapAnchor() {
        return bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID)
                .orElseGet(() -> {
                    PlatformBootstrapStateEntity entity = new PlatformBootstrapStateEntity();
                    entity.setId(PlatformBootstrapStateEntity.SINGLETON_ID);
                    entity.setBootstrapped(false);
                    entity.setTokenStatus("UNPROVISIONED");
                    entity.setCreatedAt(Instant.now());
                    return bootstrapRepository.saveAndFlush(entity);
                });
    }

    /**
     * Issues a new one-time bootstrap token.
     * Allowed only when tokenStatus is UNPROVISIONED or REVOKED, and platform is not bootstrapped.
     */
    @Transactional
    public String issueBootstrapToken(String clientIp, String userAgent) {
        // Position 1: Lock platform_bootstrap_state
        PlatformBootstrapStateEntity state = bootstrapRepository.findGlobalStateForUpdate()
                .orElseGet(this::ensureBootstrapAnchor);

        if (state.isBootstrapped()) {
            throw new IllegalStateException("Platform is already bootstrapped. Token generation prohibited.");
        }

        if ("ISSUED".equals(state.getTokenStatus())) {
            throw new IllegalStateException("A bootstrap token is already active. Revoke it before issuing a new one.");
        }

        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256Hex(rawToken);

        state.setBootstrapTokenHash(tokenHash);
        state.setTokenStatus("ISSUED");
        state.setTokenIssuedAt(Instant.now());
        state.setClientIp(clientIp);
        state.setUserAgent(userAgent);
        bootstrapRepository.saveAndFlush(state);

        log.info("Issued fresh platform bootstrap token (status=ISSUED)");
        return rawToken;
    }

    /**
     * Revokes an existing active bootstrap token, transitioning to REVOKED.
     */
    @Transactional
    public void revokeBootstrapToken(String reason, String clientIp) {
        PlatformBootstrapStateEntity state = bootstrapRepository.findGlobalStateForUpdate()
                .orElseThrow(() -> new IllegalStateException("Bootstrap state anchor missing"));

        if (state.isBootstrapped()) {
            throw new IllegalStateException("Cannot revoke bootstrap token: platform is already bootstrapped");
        }

        state.setTokenStatus("REVOKED");
        state.setBootstrapTokenHash(null);
        bootstrapRepository.saveAndFlush(state);

        recordAuditEvent("BOOTSTRAP_TOKEN_REVOKED", null, "system:bootstrap",
                "platform_bootstrap_state", PlatformBootstrapStateEntity.SINGLETON_ID,
                clientIp, "Revoked bootstrap token: " + reason);
    }

    /**
     * Consumes the bootstrap token to initialize the single authoritative DEV_ADMIN user.
     * Adheres to the canonical lock hierarchy:
     * Position 1: platform_bootstrap_state
     * Position 2: users (id ASC)
     * Position 3: user_platform_roles (user_id ASC, role ASC)
     */
    @Transactional
    public UserEntity consumeBootstrapToken(String rawToken, String email, String password, String fullName,
                                            String clientIp, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Bootstrap token cannot be blank");
        }

        // Canonical Position 1: Lock platform_bootstrap_state FOR UPDATE
        PlatformBootstrapStateEntity state = bootstrapRepository.findGlobalStateForUpdate()
                .orElseThrow(() -> new IllegalStateException("Bootstrap state anchor missing"));

        if (state.isBootstrapped()) {
            throw new IllegalStateException("Platform is already bootstrapped");
        }

        if (!"ISSUED".equals(state.getTokenStatus())) {
            throw new IllegalStateException("No active bootstrap token available (status=" + state.getTokenStatus() + ")");
        }

        String providedHash = sha256Hex(rawToken.trim());
        if (!providedHash.equalsIgnoreCase(state.getBootstrapTokenHash())) {
            throw new IllegalArgumentException("Invalid bootstrap token");
        }

        String sanitizedEmail = email.trim().toLowerCase();

        // Canonical Position 2: Create and persist user (users)
        UserEntity devAdmin = new UserEntity();
        devAdmin.setEmail(sanitizedEmail);
        devAdmin.setFullName(fullName != null ? fullName.trim() : "Primary Developer Administrator");
        devAdmin.setPasswordHash(passwordEncoder.encode(password));
        devAdmin.setStatus(UserStatus.ACTIVE);
        devAdmin.setSessionRevocationEpoch(1L);
        devAdmin.setCreatedAt(Instant.now());
        devAdmin.setUpdatedAt(Instant.now());

        devAdmin = userRepository.saveAndFlush(devAdmin);

        // Canonical Position 3: Grant ROLE_DEV_ADMIN, ROLE_ADMIN, ROLE_USER
        UserPlatformRoleEntity roleDevAdmin = new UserPlatformRoleEntity(devAdmin, PlatformRole.ROLE_DEV_ADMIN);
        UserPlatformRoleEntity roleAdmin = new UserPlatformRoleEntity(devAdmin, PlatformRole.ROLE_ADMIN);
        UserPlatformRoleEntity roleUser = new UserPlatformRoleEntity(devAdmin, PlatformRole.ROLE_USER);

        roleRepository.save(roleDevAdmin);
        roleRepository.save(roleAdmin);
        roleRepository.save(roleUser);
        roleRepository.flush();

        // Update platform_bootstrap_state anchor
        state.setBootstrapped(true);
        state.setDevAdminUserId(devAdmin.getId());
        state.setTokenStatus("CONSUMED");
        state.setBootstrappedAt(Instant.now());
        state.setClientIp(clientIp);
        state.setUserAgent(userAgent);
        bootstrapRepository.saveAndFlush(state);

        recordAuditEvent("PLATFORM_BOOTSTRAP_SUCCESS", devAdmin.getId(), sanitizedEmail,
                "users", devAdmin.getId().toString(), clientIp,
                "Initial platform deployment bootstrap complete. DEV_ADMIN assigned to " + sanitizedEmail);

        return devAdmin;
    }

    private void recordAuditEvent(String eventType, UUID actorId, String actorUsername,
                                  String targetResource, String targetId, String clientIp, String description) {
        SecurityAuditEventEntity event = new SecurityAuditEventEntity();
        event.setEventType(eventType);
        event.setUserId(actorId);
        event.setUserEmail(actorUsername != null ? actorUsername : "system:bootstrap");
        event.setTargetResource(targetResource);
        event.setProjectId(targetId);
        event.setIpAddress(clientIp);
        event.setDescription(description);
        event.setCreatedAt(Instant.now());
        auditRepository.save(event);
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }
}

