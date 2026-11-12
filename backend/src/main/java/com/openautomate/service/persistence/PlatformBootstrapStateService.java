package com.openautomate.service.persistence;

import com.openautomate.repository.PlatformBootstrapStateJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.PlatformBootstrapStateEntity;
import com.openautomate.repository.entity.UserEntity;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Service managing the crash-safe first-user deployment bootstrap protocol and
 * platform ownership state anchored in platform_bootstrap_state.
 *
 * Delegates mutations on platform_bootstrap_state to SECURITY DEFINER stored
 * procedures (V9) so the runtime database role (openautomate_app) preserves its
 * V1 least-privilege REVOKE UPDATE, DELETE restrictions while adhering strictly
 * to the Canonical Global Lock Hierarchy and check_dev_admin_invariants().
 */
@Service
public class PlatformBootstrapStateService {

    private static final Logger log = LoggerFactory.getLogger(PlatformBootstrapStateService.class);

    private final PlatformBootstrapStateJpaRepository bootstrapRepository;
    private final UserJpaRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final EntityManager entityManager;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public PlatformBootstrapStateService(PlatformBootstrapStateJpaRepository bootstrapRepository,
                                         UserJpaRepository userRepository,
                                         PasswordEncoder passwordEncoder,
                                         JdbcTemplate jdbcTemplate,
                                         EntityManager entityManager) {
        this.bootstrapRepository = bootstrapRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.entityManager = entityManager;
    }

    /**
     * Checks whether the platform has completed authoritative DEV_ADMIN bootstrap.
     */
    @Transactional(readOnly = true)
    public boolean isBootstrapped() {
        return bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID)
                .map(PlatformBootstrapStateEntity::isBootstrapped)
                .orElse(false);
    }

    /**
     * Issues a new one-time bootstrap token via SECURITY DEFINER procedure.
     * Allowed only when tokenStatus is UNPROVISIONED or REVOKED, and platform is not bootstrapped.
     */
    @Transactional
    public String issueBootstrapToken(String clientIp, String userAgent) {
        byte[] randomBytes = new byte[32];
        secureRandom.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        String tokenHash = sha256Hex(rawToken);

        flushAndClearPersistenceContext();
        executeBootstrapCall(
                "CALL openautomate_system.issue_bootstrap_token(?::varchar, ?::varchar, ?::varchar)",
                tokenHash, clientIp, userAgent
        );
        flushAndClearPersistenceContext();

        log.info("Issued fresh platform bootstrap token (status=ISSUED)");
        return rawToken;
    }

    /**
     * Revokes an existing active bootstrap token, transitioning to REVOKED.
     */
    @Transactional
    public void revokeBootstrapToken(String reason, String clientIp) {
        flushAndClearPersistenceContext();
        executeBootstrapCall(
                "CALL openautomate_system.revoke_bootstrap_token(?::text, ?::varchar)",
                reason, clientIp
        );
        flushAndClearPersistenceContext();
    }

    /**
     * Consumes the one-time issued bootstrap token to initialize the single authoritative DEV_ADMIN user.
     */
    @Transactional
    public UserEntity consumeBootstrapToken(String rawToken, String email, String password, String fullName,
                                            String clientIp, String userAgent) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Bootstrap token cannot be blank");
        }

        PlatformBootstrapStateEntity state = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("Bootstrap state anchor missing"));

        if (state.isBootstrapped()) {
            throw new IllegalStateException("Platform is already bootstrapped");
        }

        if (!"ISSUED".equals(state.getTokenStatus())) {
            throw new IllegalStateException("No active bootstrap token available (status=" + state.getTokenStatus() + ")");
        }

        String providedHash = sha256Hex(rawToken.trim());
        UserEntity devAdmin = createActiveUser(email, password, fullName, "Primary Developer Administrator");

        flushAndClearPersistenceContext();
        executeBootstrapCall(
                "CALL openautomate_system.complete_initial_dev_admin_bootstrap(?::uuid, ?::varchar, ?::boolean, ?::varchar, ?::varchar, ?::varchar)",
                devAdmin.getId(),
                providedHash,
                Boolean.TRUE,
                devAdmin.getEmail(),
                clientIp,
                userAgent
        );
        flushAndClearPersistenceContext();

        return userRepository.findById(devAdmin.getId()).orElse(devAdmin);
    }

    /**
     * Completes controlled initial ROLE_DEV_ADMIN bootstrap for an explicitly provisioned or
     * secret-authorized initial operator account without an interactive pre-issued token.
     * Single-use enforced atomically inside PostgreSQL SECURITY DEFINER procedure & deferred triggers.
     */
    @Transactional
    public UserEntity bootstrapInitialDevAdminDirect(String email, String password, String fullName,
                                                     String actorUsername, String clientIp, String userAgent) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("DEV_ADMIN email must be provided");
        }

        String sanitizedEmail = email.trim().toLowerCase();
        UserEntity devAdmin = userRepository.findByEmailIgnoreCase(sanitizedEmail).orElse(null);

        if (devAdmin == null) {
            if (password == null || password.isBlank()) {
                throw new IllegalArgumentException("DEV_ADMIN password must be provided for new user creation");
            }
            devAdmin = createActiveUser(sanitizedEmail, password, fullName, "Platform Developer Administrator");
        } else {
            devAdmin.setStatus(com.openautomate.model.auth.UserStatus.ACTIVE);
            devAdmin.setUpdatedAt(Instant.now());
            devAdmin = userRepository.saveAndFlush(devAdmin);
        }

        flushAndClearPersistenceContext();
        executeBootstrapCall(
                "CALL openautomate_system.complete_initial_dev_admin_bootstrap(?::uuid, ?::varchar, ?::boolean, ?::varchar, ?::varchar, ?::varchar)",
                devAdmin.getId(),
                null,
                Boolean.FALSE,
                actorUsername != null && !actorUsername.isBlank() ? actorUsername : "system:bootstrap",
                clientIp,
                userAgent
        );
        flushAndClearPersistenceContext();

        return userRepository.findById(devAdmin.getId()).orElse(devAdmin);
    }

    private UserEntity createActiveUser(String email, String password, String fullName, String defaultName) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email must not be blank");
        }
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Password must not be blank");
        }
        String sanitizedEmail = email.trim().toLowerCase();

        UserEntity user = new UserEntity();
        user.setEmail(sanitizedEmail);
        user.setFullName(fullName != null && !fullName.isBlank() ? fullName.trim() : defaultName);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setStatus(com.openautomate.model.auth.UserStatus.ACTIVE);
        user.setMustChangePassword(false);
        user.setSessionRevocationEpoch(1L);
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());

        return userRepository.saveAndFlush(user);
    }

    private void executeBootstrapCall(String sql, Object... args) {
        try {
            jdbcTemplate.update(sql, args);
        } catch (DataAccessException ex) {
            RuntimeException translated = translateBootstrapProcedureException(ex);
            throw translated;
        }
    }

    private RuntimeException translateBootstrapProcedureException(DataAccessException ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SQLException sqlEx) {
                String state = sqlEx.getSQLState();
                String message = sqlEx.getMessage() != null ? sqlEx.getMessage() : ex.getMessage();
                if ("22023".equals(state)) {
                    return new IllegalArgumentException(message, ex);
                }
                if ("55000".equals(state) || "23001".equals(state)) {
                    return new IllegalStateException(message, ex);
                }
            }
            cursor = cursor.getCause();
        }
        return new IllegalStateException(ex.getMostSpecificCause().getMessage(), ex);
    }

    private void flushAndClearPersistenceContext() {
        if (entityManager != null) {
            entityManager.flush();
            entityManager.clear();
        }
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
