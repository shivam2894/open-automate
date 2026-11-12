package com.openautomate.persistence;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.PlatformBootstrapStateJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.UserPlatformRoleJpaRepository;
import com.openautomate.repository.entity.PlatformBootstrapStateEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.repository.entity.UserPlatformRoleEntity;
import com.openautomate.service.persistence.DevAdminTransferService;
import com.openautomate.service.persistence.PlatformBootstrapStateService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class Phase03DevAdminGovernanceIntegrationTest {

    @Autowired
    private PlatformBootstrapStateService bootstrapService;

    @Autowired
    private DevAdminTransferService transferService;

    @Autowired
    private PlatformBootstrapStateJpaRepository bootstrapRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private UserPlatformRoleJpaRepository roleRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
    }

    private UserEntity createTestUser(String email, UserStatus status) {
        UserEntity user = new UserEntity();
        user.setEmail(email);
        user.setFullName("Test User " + email);
        user.setPasswordHash("$2a$12$e80yqVw/jE/lC2hW7.gMueeXh6qO7EPrg5Z/w6k3s0aC");
        user.setStatus(status);
        user.setCreatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        return userRepository.saveAndFlush(user);
    }

    @Test
    @DisplayName("Verify platform_bootstrap_state enforces singleton check constraint")
    void testSingletonCheckConstraint() {
        assertThatThrownBy(() -> {
            tx.execute(status -> {
                jdbcTemplate.update(
                        "INSERT INTO platform_bootstrap_state (id, is_bootstrapped, token_status) VALUES ('INVALID_ID', FALSE, 'UNPROVISIONED')"
                );
                return null;
            });
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Verify crash-safe bootstrap state machine: UNPROVISIONED -> ISSUED -> REVOKED -> ISSUED -> CONSUMED")
    void testBootstrapTokenLifecycle() {
        // Reset bootstrap state to clean unbootstrapped state
        tx.execute(status -> {
            jdbcTemplate.update("DELETE FROM user_platform_roles WHERE role = 'ROLE_DEV_ADMIN'");
            PlatformBootstrapStateEntity state = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID)
                    .orElseGet(() -> {
                        PlatformBootstrapStateEntity s = new PlatformBootstrapStateEntity();
                        s.setId(PlatformBootstrapStateEntity.SINGLETON_ID);
                        return s;
                    });
            state.setBootstrapped(false);
            state.setDevAdminUserId(null);
            state.setTokenStatus("UNPROVISIONED");
            state.setBootstrapTokenHash(null);
            state.setTokenIssuedAt(null);
            bootstrapRepository.saveAndFlush(state);
            return null;
        });

        // 1. Issue token (UNPROVISIONED -> ISSUED)
        String rawToken = bootstrapService.issueBootstrapToken("127.0.0.1", "Test-Agent");
        assertThat(rawToken).isNotBlank();

        PlatformBootstrapStateEntity issuedState = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID).orElseThrow();
        assertThat(issuedState.getTokenStatus()).isEqualTo("ISSUED");
        assertThat(issuedState.isBootstrapped()).isFalse();

        // 2. Revoke token (ISSUED -> REVOKED)
        bootstrapService.revokeBootstrapToken("Security rotation", "127.0.0.1");
        PlatformBootstrapStateEntity revokedState = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID).orElseThrow();
        assertThat(revokedState.getTokenStatus()).isEqualTo("REVOKED");

        // 3. Re-issue fresh token (REVOKED -> ISSUED)
        String freshToken = bootstrapService.issueBootstrapToken("127.0.0.1", "Test-Agent");
        assertThat(freshToken).isNotBlank();

        // 4. Consume token (ISSUED -> CONSUMED)
        UserEntity devAdmin = bootstrapService.consumeBootstrapToken(
                freshToken,
                "devadmin-" + UUID.randomUUID() + "@openautomate.test",
                "SuperSecure123!",
                "Dev Admin User",
                "127.0.0.1",
                "Test-Agent"
        );

        assertThat(devAdmin).isNotNull();
        PlatformBootstrapStateEntity consumedState = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID).orElseThrow();
        assertThat(consumedState.isBootstrapped()).isTrue();
        assertThat(consumedState.getTokenStatus()).isEqualTo("CONSUMED");
        assertThat(consumedState.getDevAdminUserId()).isEqualTo(devAdmin.getId());
        assertThat(roleRepository.existsByUserIdAndRole(devAdmin.getId(), PlatformRole.ROLE_DEV_ADMIN)).isTrue();
    }

    @Test
    @DisplayName("Verify check_dev_admin_invariants() deferred trigger aborts when multiple DEV_ADMINs are attempted")
    void testMultipleDevAdminProhibited() {
        // Ensure there is a bootstrapped DEV_ADMIN
        UserEntity currentAdmin = tx.execute(status -> {
            UserEntity u = createTestUser("admin-" + UUID.randomUUID() + "@test.local", UserStatus.ACTIVE);
            PlatformBootstrapStateEntity s = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID).orElseThrow();
            s.setBootstrapped(true);
            s.setDevAdminUserId(u.getId());
            bootstrapRepository.saveAndFlush(s);

            jdbcTemplate.update("DELETE FROM user_platform_roles WHERE role = 'ROLE_DEV_ADMIN'");
            roleRepository.saveAndFlush(new UserPlatformRoleEntity(u, PlatformRole.ROLE_DEV_ADMIN));
            return u;
        });

        UserEntity intruder = tx.execute(status -> createTestUser("intruder-" + UUID.randomUUID() + "@test.local", UserStatus.ACTIVE));

        // Attempting to add a second ROLE_DEV_ADMIN should violate unique index or deferred check trigger
        assertThatThrownBy(() -> {
            tx.execute(status -> {
                roleRepository.saveAndFlush(new UserPlatformRoleEntity(intruder, PlatformRole.ROLE_DEV_ADMIN));
                return null;
            });
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Verify user-initiated DEV_ADMIN ownership transfer adheres to lock hierarchy")
    void testUserInitiatedOwnershipTransfer() {
        UserEntity admin1 = tx.execute(status -> {
            UserEntity u1 = createTestUser("admin1-" + UUID.randomUUID() + "@test.local", UserStatus.ACTIVE);
            PlatformBootstrapStateEntity s = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID).orElseThrow();
            s.setBootstrapped(true);
            s.setDevAdminUserId(u1.getId());
            bootstrapRepository.saveAndFlush(s);

            jdbcTemplate.update("DELETE FROM user_platform_roles WHERE role = 'ROLE_DEV_ADMIN'");
            roleRepository.saveAndFlush(new UserPlatformRoleEntity(u1, PlatformRole.ROLE_DEV_ADMIN));
            return u1;
        });

        UserEntity admin2 = tx.execute(status -> createTestUser("admin2-" + UUID.randomUUID() + "@test.local", UserStatus.ACTIVE));

        // Execute ownership transfer
        transferService.transferOwnership(admin1.getId(), admin2.getId(), "Planned succession", "127.0.0.1");

        // Verify anchor and roles
        PlatformBootstrapStateEntity state = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID).orElseThrow();
        assertThat(state.getDevAdminUserId()).isEqualTo(admin2.getId());

        assertThat(roleRepository.existsByUserIdAndRole(admin2.getId(), PlatformRole.ROLE_DEV_ADMIN)).isTrue();
        assertThat(roleRepository.existsByUserIdAndRole(admin1.getId(), PlatformRole.ROLE_DEV_ADMIN)).isFalse();
        assertThat(roleRepository.existsByUserIdAndRole(admin1.getId(), PlatformRole.ROLE_ADMIN)).isTrue();
    }

    @Test
    @DisplayName("Verify emergency recovery procedure openautomate_system.emergency_transfer_dev_admin")
    void testEmergencyTransferStoredProcedure() {
        UserEntity initialAdmin = tx.execute(status -> {
            UserEntity u = createTestUser("init-" + UUID.randomUUID() + "@test.local", UserStatus.ACTIVE);
            PlatformBootstrapStateEntity s = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID).orElseThrow();
            s.setBootstrapped(true);
            s.setDevAdminUserId(u.getId());
            bootstrapRepository.saveAndFlush(s);

            jdbcTemplate.update("DELETE FROM user_platform_roles WHERE role = 'ROLE_DEV_ADMIN'");
            roleRepository.saveAndFlush(new UserPlatformRoleEntity(u, PlatformRole.ROLE_DEV_ADMIN));
            return u;
        });

        UserEntity recoveryTarget = tx.execute(status -> createTestUser("recovery-" + UUID.randomUUID() + "@test.local", UserStatus.ACTIVE));

        // Execute recovery stored procedure directly
        transferService.executeEmergencyCliRecovery(
                recoveryTarget.getId(),
                "Primary DEV_ADMIN unavailable, emergency recovery",
                "cli-break-glass-op",
                "10.0.0.5"
        );

        PlatformBootstrapStateEntity state = bootstrapRepository.findById(PlatformBootstrapStateEntity.SINGLETON_ID).orElseThrow();
        assertThat(state.getDevAdminUserId()).isEqualTo(recoveryTarget.getId());
        assertThat(roleRepository.existsByUserIdAndRole(recoveryTarget.getId(), PlatformRole.ROLE_DEV_ADMIN)).isTrue();
    }

    @AfterEach
    void tearDownGovernanceState() {
        tx.executeWithoutResult(status -> {
            jdbcTemplate.update("DELETE FROM dev_admin_transfer_history");
            jdbcTemplate.update("DELETE FROM user_platform_roles WHERE role = 'ROLE_DEV_ADMIN'");
            jdbcTemplate.update("""
                    INSERT INTO platform_bootstrap_state (id, is_bootstrapped, dev_admin_user_id, bootstrap_token_hash, token_status, created_at)
                    VALUES ('GLOBAL_PLATFORM_STATE', FALSE, NULL, NULL, 'UNPROVISIONED', clock_timestamp())
                    ON CONFLICT (id) DO UPDATE SET
                        is_bootstrapped = FALSE,
                        dev_admin_user_id = NULL,
                        bootstrap_token_hash = NULL,
                        token_status = 'UNPROVISIONED',
                        token_issued_at = NULL,
                        bootstrapped_at = NULL
                    """);
        });
    }
}

