package com.openautomate.service.auth;

import com.openautomate.dto.auth.UserResponseDto;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.repository.UserPlatformRoleJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.persistence.PlatformBootstrapStateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Controlled initial ROLE_DEV_ADMIN bootstrap coordinator.
 *
 * Supports two strictly single-use, non-hardcoded deployment bootstrap paths:
 * 1. Explicit environment-variable provisioning on clean startup
 *    (OPENAUTOMATE_INITIAL_DEV_ADMIN_EMAIL + OPENAUTOMATE_INITIAL_DEV_ADMIN_PASSWORD, >= 12 chars),
 *    automatically promoting an existing matching initial user or creating a dedicated account.
 * 2. One-time machine secret-gated REST endpoint (POST /api/v1/auth/bootstrap-dev-admin)
 *    authorized exclusively by constant-time comparison against OPENAUTOMATE_DEV_ADMIN_BOOTSTRAP_SECRET
 *    (disabled by default when secret is unset or platform is already bootstrapped).
 */
@Service
public class DevAdminBootstrapService {

    private static final Logger log = LoggerFactory.getLogger(DevAdminBootstrapService.class);
    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MIN_BOOTSTRAP_SECRET_LENGTH = 24;

    private final PlatformBootstrapStateService bootstrapStateService;
    private final UserPlatformRoleJpaRepository roleRepository;

    @Value("${openautomate.dev-admin.bootstrap.email:${OPENAUTOMATE_INITIAL_DEV_ADMIN_EMAIL:}}")
    private String initialDevAdminEmail;

    @Value("${openautomate.dev-admin.bootstrap.password:${OPENAUTOMATE_INITIAL_DEV_ADMIN_PASSWORD:}}")
    private String initialDevAdminPassword;

    @Value("${openautomate.dev-admin.bootstrap.full-name:${OPENAUTOMATE_INITIAL_DEV_ADMIN_NAME:Platform Developer Administrator}}")
    private String initialDevAdminFullName;

    @Value("${openautomate.dev-admin.bootstrap.secret:${OPENAUTOMATE_DEV_ADMIN_BOOTSTRAP_SECRET:}}")
    private String bootstrapSecret;

    @Value("${openautomate.dev-admin.bootstrap.startup-enabled:${OPENAUTOMATE_DEV_ADMIN_STARTUP_BOOTSTRAP_ENABLED:true}}")
    private boolean startupBootstrapEnabled = true;

    public DevAdminBootstrapService(PlatformBootstrapStateService bootstrapStateService,
                                    UserPlatformRoleJpaRepository roleRepository) {
        this.bootstrapStateService = bootstrapStateService;
        this.roleRepository = roleRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(20)
    public void tryStartupBootstrapFromEnvironment() {
        if (!startupBootstrapEnabled) {
            log.debug("Startup env-driven DEV_ADMIN bootstrap disabled by configuration.");
            return;
        }

        if (initialDevAdminEmail == null || initialDevAdminEmail.isBlank()
                || initialDevAdminPassword == null || initialDevAdminPassword.isBlank()) {
            log.info("Startup DEV_ADMIN bootstrap env credentials not configured; platform awaits controlled one-time bootstrap.");
            return;
        }

        if (bootstrapStateService.isBootstrapped() || roleRepository.existsByRole(PlatformRole.ROLE_DEV_ADMIN)) {
            log.debug("Platform already has a committed DEV_ADMIN authority; skipping startup DEV_ADMIN bootstrap.");
            return;
        }

        String normalizedEmail = initialDevAdminEmail.trim().toLowerCase();
        validateEmailAndPassword(normalizedEmail, initialDevAdminPassword);

        UserEntity devAdmin = bootstrapStateService.bootstrapInitialDevAdminDirect(
                normalizedEmail,
                initialDevAdminPassword,
                initialDevAdminFullName,
                "system:bootstrap",
                "127.0.0.1",
                "Startup-Env-Bootstrap"
        );
        log.info("Initialized platform ROLE_DEV_ADMIN ownership for '{}' (id={})",
                devAdmin.getEmail(), devAdmin.getId());
    }

    @Transactional
    public UserResponseDto bootstrapWithSecret(String providedSecret,
                                               String email,
                                               String password,
                                               String fullName,
                                               String clientIp,
                                               String userAgent) {
        if (bootstrapSecret == null || bootstrapSecret.isBlank()
                || bootstrapSecret.trim().length() < MIN_BOOTSTRAP_SECRET_LENGTH) {
            throw new AccessDeniedException("One-time DEV_ADMIN bootstrap endpoint is disabled (bootstrap secret not configured).");
        }

        if (providedSecret == null || providedSecret.isBlank()) {
            throw new AccessDeniedException("Missing required bootstrap secret.");
        }

        byte[] expectedBytes = bootstrapSecret.trim().getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = providedSecret.trim().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            throw new AccessDeniedException("Invalid bootstrap secret.");
        }

        if (bootstrapStateService.isBootstrapped() || roleRepository.existsByRole(PlatformRole.ROLE_DEV_ADMIN)) {
            throw new IllegalStateException("Platform already has a committed ROLE_DEV_ADMIN owner.");
        }

        String normalizedEmail = email != null ? email.trim().toLowerCase() : "";
        validateEmailAndPassword(normalizedEmail, password);

        UserEntity devAdmin = bootstrapStateService.bootstrapInitialDevAdminDirect(
                normalizedEmail,
                password,
                fullName,
                "system:bootstrap",
                clientIp != null && !clientIp.isBlank() ? clientIp : "127.0.0.1",
                userAgent
        );
        log.info("Completed one-time secret-gated ROLE_DEV_ADMIN bootstrap for '{}' (id={})",
                devAdmin.getEmail(), devAdmin.getId());
        return UserResponseDto.fromEntity(devAdmin);
    }

    private void validateEmailAndPassword(String email, String password) {
        if (email == null || email.isBlank() || !email.contains("@") || email.length() > 255) {
            throw new IllegalArgumentException("Valid DEV_ADMIN email is required.");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("DEV_ADMIN password must be at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
    }
}

