package com.openautomate.service.auth;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Service responsible for securely bootstrapping the first platform administrator account.
 *
 * Requirements:
 * 1. Only provisions when no users exist in the database.
 * 2. Uses environment variables OPENAUTOMATE_INITIAL_ADMIN_EMAIL and OPENAUTOMATE_INITIAL_ADMIN_PASSWORD.
 * 3. Generates a cryptographically secure random password if no initial password is provided.
 * 4. Requires password change on first login when using a generated temporary password.
 * 5. Safe against concurrent startup attempts via unique constraints and transaction isolation.
 * 6. Never repeatedly logs or leaks credentials.
 */
@Service
public class AdminBootstrapService {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrapService.class);
    private static final String DEFAULT_ADMIN_EMAIL = "admin@openautomate.local";
    private static final String DEFAULT_ADMIN_NAME = "System Administrator";

    private final UserJpaRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SecureRandom secureRandom = new SecureRandom();

    @Value("${OPENAUTOMATE_INITIAL_ADMIN_EMAIL:${openautomate.initial-admin.email:openautomate_admin@cdac.in}}")
    private String initialAdminEmail;

    @Value("${OPENAUTOMATE_INITIAL_ADMIN_PASSWORD:${openautomate.initial-admin.password:}}")
    private String initialAdminPassword;

    public AdminBootstrapService(UserJpaRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Order(10)
    @Transactional
    public void onApplicationReady() {
        bootstrapInitialAdminIfEmpty();
    }

    @Transactional
    public synchronized Optional<BootstrapResult> bootstrapInitialAdminIfEmpty() {
        if (userRepository.count() > 0) {
            log.debug("User database is already initialized (user count > 0). Skipping administrator bootstrap.");
            return Optional.empty();
        }

        String email = (initialAdminEmail != null && !initialAdminEmail.isBlank())
                ? initialAdminEmail.trim().toLowerCase()
                : DEFAULT_ADMIN_EMAIL;

        boolean isGenerated = false;
        String rawPassword;

        if (initialAdminPassword != null && !initialAdminPassword.isBlank()) {
            rawPassword = initialAdminPassword;
        } else {
            isGenerated = true;
            rawPassword = generateSecureRandomPassword();
        }

        UserEntity admin = new UserEntity();
        admin.setEmail(email);
        admin.setFullName(DEFAULT_ADMIN_NAME);
        admin.setPasswordHash(passwordEncoder.encode(rawPassword));
        admin.setStatus(UserStatus.ACTIVE);
        admin.setMustChangePassword(isGenerated);
        admin.setCreatedAt(Instant.now());
        admin.setUpdatedAt(Instant.now());
        admin.addRole(PlatformRole.ROLE_ADMIN);
        admin.addRole(PlatformRole.ROLE_USER);

        try {
            userRepository.saveAndFlush(admin);
            log.info("Initialized first platform administrator account for '{}'", email);

            if (isGenerated) {
                // Display once to stdout console during bootstrap
                System.out.println("\n" +
                        "================================================================================\n" +
                        "  [OPENAUTOMATE] INITIAL ADMINISTRATOR ACCOUNT PROVISIONED\n" +
                        "  Email:               " + email + "\n" +
                        "  Temporary Password:  " + rawPassword + "\n" +
                        "  Action Required:     Password change is REQUIRED upon first login.\n" +
                        "================================================================================\n");
            }

            return Optional.of(new BootstrapResult(admin.getId(), email, rawPassword, isGenerated));
        } catch (DataIntegrityViolationException ex) {
            log.warn("Concurrent initialization detected; administrator account already created by another thread/node.");
            return Optional.empty();
        }
    }

    private String generateSecureRandomPassword() {
        byte[] bytes = new byte[12];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public record BootstrapResult(UUID userId, String email, String password, boolean mustChangePassword) {}
}
