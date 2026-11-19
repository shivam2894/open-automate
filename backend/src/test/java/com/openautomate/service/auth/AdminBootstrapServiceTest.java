package com.openautomate.service.auth;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AdminBootstrapServiceTest {

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private com.openautomate.service.ProjectRegistryService projectRegistryService;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AdminBootstrapService bootstrapService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(bootstrapService, "initialAdminEmail", null);
        ReflectionTestUtils.setField(bootstrapService, "initialAdminPassword", null);
        if (jdbcTemplate != null) {
            jdbcTemplate.execute("UPDATE public.platform_bootstrap_state SET is_bootstrapped = FALSE, dev_admin_user_id = NULL, token_status = 'UNPROVISIONED'");
            jdbcTemplate.execute("TRUNCATE public.dev_admin_transfer_history CASCADE");
        }
        projectRegistryService.clear();
        userRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.setField(bootstrapService, "initialAdminEmail", null);
        ReflectionTestUtils.setField(bootstrapService, "initialAdminPassword", null);
        if (jdbcTemplate != null) {
            jdbcTemplate.execute("UPDATE public.platform_bootstrap_state SET is_bootstrapped = FALSE, dev_admin_user_id = NULL, token_status = 'UNPROVISIONED'");
            jdbcTemplate.execute("TRUNCATE public.dev_admin_transfer_history CASCADE");
        }
        projectRegistryService.clear();
        userRepository.deleteAll();
    }

    @Test
    void shouldBootstrapAdminWhenDatabaseIsEmpty() {
        // Clear any environment overrides
        ReflectionTestUtils.setField(bootstrapService, "initialAdminEmail", null);
        ReflectionTestUtils.setField(bootstrapService, "initialAdminPassword", null);

        Optional<AdminBootstrapService.BootstrapResult> result = bootstrapService.bootstrapInitialAdminIfEmpty();

        assertThat(result).isPresent();
        AdminBootstrapService.BootstrapResult admin = result.get();
        assertThat(admin.email()).isEqualTo("admin@openautomate.local");
        assertThat(admin.password()).isNotBlank().hasSize(16);
        assertThat(admin.mustChangePassword()).isTrue();

        UserEntity user = userRepository.findByEmailIgnoreCase("admin@openautomate.local").orElseThrow();
        assertThat(user.hasRole(PlatformRole.ROLE_ADMIN)).isTrue();
        assertThat(user.hasRole(PlatformRole.ROLE_USER)).isTrue();
        assertThat(user.isMustChangePassword()).isTrue();
        assertThat(passwordEncoder.matches(admin.password(), user.getPasswordHash())).isTrue();
    }

    @Test
    void shouldNotRebootstrapWhenUsersAlreadyExist() {
        UserEntity existing = new UserEntity("existing@openautomate.local", passwordEncoder.encode("Pass1!"), "Existing");
        userRepository.saveAndFlush(existing);

        Optional<AdminBootstrapService.BootstrapResult> result = bootstrapService.bootstrapInitialAdminIfEmpty();

        assertThat(result).isEmpty();
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void shouldBootstrapWithExplicitPasswordFromEnvironment() {
        ReflectionTestUtils.setField(bootstrapService, "initialAdminEmail", "custom-admin@openautomate.local");
        ReflectionTestUtils.setField(bootstrapService, "initialAdminPassword", "ExplicitStrongAdminPassword123!");

        Optional<AdminBootstrapService.BootstrapResult> result = bootstrapService.bootstrapInitialAdminIfEmpty();

        assertThat(result).isPresent();
        AdminBootstrapService.BootstrapResult admin = result.get();
        assertThat(admin.email()).isEqualTo("custom-admin@openautomate.local");
        assertThat(admin.password()).isEqualTo("ExplicitStrongAdminPassword123!");
        assertThat(admin.mustChangePassword()).isFalse();

        UserEntity user = userRepository.findByEmailIgnoreCase("custom-admin@openautomate.local").orElseThrow();
        assertThat(user.isMustChangePassword()).isFalse();
        assertThat(passwordEncoder.matches("ExplicitStrongAdminPassword123!", user.getPasswordHash())).isTrue();
    }

    @Test
    void shouldHandleConcurrentBootstrapGracefully() throws InterruptedException {
        int threads = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    Optional<AdminBootstrapService.BootstrapResult> res = bootstrapService.bootstrapInitialAdminIfEmpty();
                    if (res.isPresent()) {
                        successCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    // Ignore expected constraint collisions
                }
            });
        }

        readyLatch.await();
        startLatch.countDown();
        executor.shutdown();
        executor.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);

        assertThat(successCount.get()).isEqualTo(1);
        assertThat(userRepository.count()).isEqualTo(1);
    }
}
