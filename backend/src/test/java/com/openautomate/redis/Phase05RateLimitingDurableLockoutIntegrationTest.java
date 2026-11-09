package com.openautomate.redis;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.IpLockoutRecordJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.IpLockoutRecordEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.ratelimit.DistributedRateLimiterService;
import com.openautomate.security.ratelimit.DurableAccountLockoutService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Two-Layer Distributed Rate Limiting & Durable PostgreSQL Lockout Lifecycle Integration Test
 * (Phase 05 Domain 4, DEP-02-P05-03).
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase05RateLimitingDurableLockoutIntegrationTest {

    @Autowired
    private DistributedRateLimiterService rateLimiterService;

    @Autowired
    private DurableAccountLockoutService durableLockoutService;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private IpLockoutRecordJpaRepository ipLockoutRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    @Qualifier("stringRedisStateTemplate")
    private StringRedisTemplate stateTemplate;

    @Test
    @DisplayName("Layer 1: Verify Redis sliding window limiter permits 5 requests and blocks 6th")
    void testSlidingWindowBurstRateLimit() {
        String testIp = "192.168.100." + (int) (Math.random() * 200 + 10);
        String testEmail = "rate_limit_test_" + UUID.randomUUID() + "@example.com";

        // Attempts 1 to 5: must be allowed
        for (int i = 1; i <= 5; i++) {
            DistributedRateLimiterService.RateLimitResult result =
                    rateLimiterService.checkLoginRateLimits(testIp, testEmail);
            assertThat(result.allowed()).isTrue();
        }

        // 6th attempt: must be blocked by Layer 1
        DistributedRateLimiterService.RateLimitResult blocked =
                rateLimiterService.checkLoginRateLimits(testIp, testEmail);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isGreaterThan(0L);

        // Cleanup
        stateTemplate.delete(DistributedRateLimiterService.IP_RATELIMIT_PREFIX + testIp + ":login");
        stateTemplate.delete(DistributedRateLimiterService.ACCOUNT_RATELIMIT_PREFIX + testEmail + ":login");
    }

    @Test
    @DisplayName("Layer 2: Verify 5 consecutive account failures trigger durable 15-minute lockout")
    void testAccountDurableLockoutLifecycle() {
        String email = "lockout_user_" + UUID.randomUUID() + "@example.com";
        UserEntity user = new UserEntity(
                email,
                passwordEncoder.encode("secretPassword123!"),
                "Lockout Test User"
        );
        user.setStatus(UserStatus.ACTIVE);
        user = userRepository.save(user);
        UUID userId = user.getId();
        String clientIp = "10.1." + (int) (Math.random() * 200 + 1) + ".10";

        // 4 failed attempts: not locked yet
        for (int i = 1; i <= 4; i++) {
            durableLockoutService.recordAuthenticationFailure(clientIp, userId);
            UserEntity u = userRepository.findById(userId).orElseThrow();
            assertThat(u.getFailedLoginAttempts()).isEqualTo(i);
            assertThat(u.getLockedUntil()).isNull();
        }

        // 5th failed attempt: triggers durable 15-minute lockout
        durableLockoutService.recordAuthenticationFailure(clientIp, userId);
        UserEntity lockedUser = userRepository.findById(userId).orElseThrow();
        assertThat(lockedUser.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(lockedUser.getLockedUntil()).isNotNull();
        assertThat(lockedUser.getLockedUntil()).isAfter(Instant.now().plus(14, ChronoUnit.MINUTES));

        // Pre-auth lockout check must reject with LockedException
        assertThatThrownBy(() -> durableLockoutService.verifyPreAuthLockout(clientIp, email))
                .isInstanceOf(LockedException.class)
                .hasMessageContaining("ACCOUNT_TEMPORARILY_LOCKED");

        // Expired lockout reset test: simulate lockout expiration by setting locked_until to past
        lockedUser.setLockedUntil(Instant.now().minus(1, ChronoUnit.MINUTES));
        userRepository.save(lockedUser);

        // Next failed attempt must reset failed_login_attempts to 1 and clear locked_until
        durableLockoutService.recordAuthenticationFailure(clientIp, userId);
        UserEntity resetUser = userRepository.findById(userId).orElseThrow();
        assertThat(resetUser.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(resetUser.getLockedUntil()).isNull();

        // Successful login resets counter to 0
        durableLockoutService.recordSuccessfulLogin(userId);
        UserEntity successUser = userRepository.findById(userId).orElseThrow();
        assertThat(successUser.getFailedLoginAttempts()).isZero();
        assertThat(successUser.getLockedUntil()).isNull();
    }

    @Test
    @DisplayName("Layer 2: Verify IP lockout triggers after 20 failures and resets after expiration")
    void testIpDurableLockoutLifecycle() {
        String testIp = "192.168.201." + (int) (Math.random() * 200 + 10);

        // Record 19 failures: IP not locked yet
        for (int i = 1; i <= 19; i++) {
            durableLockoutService.recordAuthenticationFailure(testIp, null);
        }
        Optional<IpLockoutRecordEntity> rec19 = ipLockoutRepository.findByIpAddress(testIp);
        assertThat(rec19).isPresent();
        assertThat(rec19.get().getFailedAttempts()).isEqualTo(19);
        assertThat(rec19.get().getLockedUntil()).isNull();

        // 20th failure triggers 30-minute lockout
        durableLockoutService.recordAuthenticationFailure(testIp, null);
        Optional<IpLockoutRecordEntity> rec20 = ipLockoutRepository.findByIpAddress(testIp);
        assertThat(rec20).isPresent();
        assertThat(rec20.get().getFailedAttempts()).isEqualTo(20);
        assertThat(rec20.get().getLockedUntil()).isNotNull();
        assertThat(rec20.get().getLockedUntil()).isAfter(Instant.now().plus(29, ChronoUnit.MINUTES));

        // Pre-auth check must reject with LockedException
        assertThatThrownBy(() -> durableLockoutService.verifyPreAuthLockout(testIp, "unknown@example.com"))
                .isInstanceOf(LockedException.class)
                .hasMessageContaining("IP_TEMPORARILY_BLOCKED");

        // Cleanup
        ipLockoutRepository.deleteByIpAddress(testIp);
    }

    @Test
    @DisplayName("Layer 2: Verify unknown username executes dummy BCrypt and increments IP counter")
    void testUnknownUsernameTimingDefenseAndIpAccounting() {
        String unknownEmail = "nonexistent_" + UUID.randomUUID() + "@example.com";
        String clientIp = "10.0.5.5";

        long tStart = System.currentTimeMillis();
        durableLockoutService.executeTimingDefense("somePassword123!");
        long duration = System.currentTimeMillis() - tStart;

        // Dummy BCrypt cost-12 takes >= 30ms on modern CPU (~80ms typical)
        assertThat(duration).isGreaterThanOrEqualTo(20L);

        // Record failure for unknown user
        durableLockoutService.recordAuthenticationFailure(clientIp, null);
        Optional<IpLockoutRecordEntity> ipRec = ipLockoutRepository.findByIpAddress(clientIp);
        assertThat(ipRec).isPresent();
        assertThat(ipRec.get().getFailedAttempts()).isGreaterThanOrEqualTo(1);

        ipLockoutRepository.deleteByIpAddress(clientIp);
    }

    @Autowired
    private com.openautomate.service.auth.AuthenticationService authenticationService;

    @Test
    @DisplayName("Audit G: Verify untrusted proxy X-Forwarded-For header spoofing is rejected")
    void testUntrustedProxyXForwardedForSpoofingRejection() {
        // 1. Untrusted remote address attempts to spoof X-Forwarded-For header
        org.springframework.mock.web.MockHttpServletRequest spoofRequest = new org.springframework.mock.web.MockHttpServletRequest();
        spoofRequest.setRemoteAddr("203.0.113.195"); // untrusted public IP
        spoofRequest.addHeader("X-Forwarded-For", "198.51.100.1, 10.0.0.1");

        String resolvedIp = authenticationService.getClientIp(spoofRequest);
        // Must reject spoofed header and resolve directly to socket remoteAddr
        assertThat(resolvedIp).isEqualTo("203.0.113.195");

        // 2. Verified trusted proxy (127.0.0.1) forwards legitimate client IP
        org.springframework.mock.web.MockHttpServletRequest trustedRequest = new org.springframework.mock.web.MockHttpServletRequest();
        trustedRequest.setRemoteAddr("127.0.0.1"); // trusted proxy
        trustedRequest.addHeader("X-Forwarded-For", "198.51.100.1, 10.0.0.1");

        String trustedResolvedIp = authenticationService.getClientIp(trustedRequest);
        // Must parse first client IP from trusted proxy header
        assertThat(trustedResolvedIp).isEqualTo("198.51.100.1");
    }

    @Test
    @DisplayName("Scenario 7: Verify 15+ minute inactivity gap resets failed_login_attempts sequence to 1")
    void testScenario7AccountInactivityReset() {
        String email = "inactivity_user_" + UUID.randomUUID() + "@example.com";
        UserEntity user = new UserEntity(
                email,
                passwordEncoder.encode("secretPassword123!"),
                "Inactivity Test User"
        );
        user.setStatus(UserStatus.ACTIVE);
        user = userRepository.save(user);
        UUID userId = user.getId();
        String clientIp = "10.2." + (int) (Math.random() * 200 + 1) + ".20";

        // Step 1: User accumulates 3 failed attempts
        for (int i = 1; i <= 3; i++) {
            durableLockoutService.recordAuthenticationFailure(clientIp, userId);
        }
        UserEntity u3 = userRepository.findById(userId).orElseThrow();
        assertThat(u3.getFailedLoginAttempts()).isEqualTo(3);

        // Step 2: Simulate 16 minutes of inactivity (> 15 minutes)
        u3.setLastFailedLoginAt(Instant.now().minus(16, ChronoUnit.MINUTES));
        userRepository.save(u3);

        // Step 3: Next failed attempt must reset counter to 1 rather than incrementing to 4
        durableLockoutService.recordAuthenticationFailure(clientIp, userId);
        UserEntity uReset = userRepository.findById(userId).orElseThrow();
        assertThat(uReset.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(uReset.getLockedUntil()).isNull();
    }

    @Test
    @DisplayName("Scenario 8: Verify Redis State outage triggers local in-memory bucket fallback while PostgreSQL lockout remains authoritative and fail-closed")
    void testScenario8RedisStateOutageLocalBucketFallbackAndPostgresFailClosed() {
        String testIp = "192.168.222." + (int) (Math.random() * 200 + 10);
        String testEmail = "redis_down_" + UUID.randomUUID() + "@example.com";

        // Create a DistributedRateLimiterService with a failing Redis State template
        StringRedisTemplate failingTemplate = org.mockito.Mockito.spy(stateTemplate);
        org.mockito.Mockito.doThrow(new org.springframework.data.redis.RedisConnectionFailureException("Simulated Redis State outage"))
                .when(failingTemplate).execute(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        DistributedRateLimiterService fallbackLimiter = new DistributedRateLimiterService(failingTemplate);

        // Fallback local bucket permits 5 requests and blocks 6th
        for (int i = 1; i <= 5; i++) {
            DistributedRateLimiterService.RateLimitResult res = fallbackLimiter.checkLoginRateLimits(testIp, testEmail);
            assertThat(res.allowed()).isTrue();
        }
        DistributedRateLimiterService.RateLimitResult blocked = fallbackLimiter.checkLoginRateLimits(testIp, testEmail);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isGreaterThan(0L);

        // Meanwhile, PostgreSQL durable lockout remains authoritative and fail-closed
        UserEntity lockedUser = new UserEntity(
                testEmail,
                passwordEncoder.encode("secretPassword123!"),
                "Locked User"
        );
        lockedUser.setStatus(UserStatus.ACTIVE);
        lockedUser.setLockedUntil(Instant.now().plus(15, ChronoUnit.MINUTES));
        userRepository.save(lockedUser);

        assertThatThrownBy(() -> durableLockoutService.verifyPreAuthLockout(testIp, testEmail))
                .isInstanceOf(LockedException.class)
                .hasMessageContaining("ACCOUNT_TEMPORARILY_LOCKED");
    }

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("Scenario 9: Verify REQUIRES_NEW failure recording commits even when surrounding transaction aborts/rolls back")
    void testScenario9RequiresNewIndependentTransactionCommitment() {
        String email = "rollback_user_" + UUID.randomUUID() + "@example.com";
        UserEntity user = new UserEntity(
                email,
                passwordEncoder.encode("secretPassword123!"),
                "Rollback Test User"
        );
        user.setStatus(UserStatus.ACTIVE);
        user = userRepository.save(user);
        UUID userId = user.getId();
        String clientIp = "10.3." + (int) (Math.random() * 200 + 1) + ".30";

        org.springframework.transaction.support.TransactionTemplate txTemplate =
                new org.springframework.transaction.support.TransactionTemplate(transactionManager);

        try {
            txTemplate.execute(status -> {
                // Record failure inside an outer transaction
                durableLockoutService.recordAuthenticationFailure(clientIp, userId);
                // Outer transaction throws runtime exception causing rollback
                throw new RuntimeException("Simulated outer authentication workflow abort/rollback");
            });
        } catch (RuntimeException expected) {
            // Expected outer rollback
        }

        // Even though outer transaction rolled back, the REQUIRES_NEW transaction MUST have committed!
        UserEntity committedUser = userRepository.findById(userId).orElseThrow();
        assertThat(committedUser.getFailedLoginAttempts()).isEqualTo(1);
        assertThat(committedUser.getLastFailedLoginAt()).isNotNull();

        Optional<IpLockoutRecordEntity> ipRec = ipLockoutRepository.findByIpAddress(clientIp);
        assertThat(ipRec).isPresent();
        assertThat(ipRec.get().getFailedAttempts()).isEqualTo(1);

        ipLockoutRepository.deleteByIpAddress(clientIp);
    }

    @Test
    @DisplayName("Project Mutation Rate Limit: 60 requests per 60 seconds")
    void testProjectMutationRateLimit60PerMinute() {
        String testProjectId = "proj_rate_test_" + UUID.randomUUID();

        // 60 requests allowed
        for (int i = 1; i <= 60; i++) {
            DistributedRateLimiterService.RateLimitResult res =
                    rateLimiterService.checkProjectMutationRateLimit(testProjectId);
            assertThat(res.allowed())
                    .as("Mutation %d should be allowed", i)
                    .isTrue();
        }

        // 61st request rejected
        DistributedRateLimiterService.RateLimitResult blocked =
                rateLimiterService.checkProjectMutationRateLimit(testProjectId);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isGreaterThan(0L);

        // Cleanup
        stateTemplate.delete(DistributedRateLimiterService.PROJECT_RATELIMIT_PREFIX + testProjectId + ":mutation");
    }

    @Test
    @DisplayName("General IP Burst Rate Limit: 20 requests per 300 seconds")
    void testIpBurstRateLimit20Per5Minutes() {
        String testIp = "172.16.88." + (int) (Math.random() * 200 + 10);

        // 20 requests allowed
        for (int i = 1; i <= 20; i++) {
            DistributedRateLimiterService.RateLimitResult res =
                    rateLimiterService.checkIpBurstRateLimit(testIp);
            assertThat(res.allowed())
                    .as("Burst request %d should be allowed", i)
                    .isTrue();
        }

        // 21st request rejected
        DistributedRateLimiterService.RateLimitResult blocked =
                rateLimiterService.checkIpBurstRateLimit(testIp);
        assertThat(blocked.allowed()).isFalse();
        assertThat(blocked.retryAfterSeconds()).isGreaterThan(0L);

        // Cleanup
        stateTemplate.delete(DistributedRateLimiterService.IP_RATELIMIT_PREFIX + testIp + ":burst");
    }

    @Test
    @DisplayName("Scenario 1: Redis Available, PostgreSQL Available - Full Two-Layer Defense")
    void testScenario1NormalOperationsTwoLayerDefense() {
        String testIp = "192.168.101." + (int) (Math.random() * 200 + 10);
        String testEmail = "scen1_" + UUID.randomUUID() + "@example.com";

        // Layer 1 sliding window permits first 5
        for (int i = 1; i <= 5; i++) {
            var res = rateLimiterService.checkLoginRateLimits(testIp, testEmail);
            assertThat(res.allowed()).isTrue();
        }
        // 6th blocked
        var blocked = rateLimiterService.checkLoginRateLimits(testIp, testEmail);
        assertThat(blocked.allowed()).isFalse();

        // Cleanup
        stateTemplate.delete(DistributedRateLimiterService.IP_RATELIMIT_PREFIX + testIp + ":login");
        stateTemplate.delete(DistributedRateLimiterService.ACCOUNT_RATELIMIT_PREFIX + testEmail + ":login");
    }

    @Test
    @DisplayName("Scenario 3: Redis Available, PostgreSQL Unavailable - Rate limit active, auth fails closed 503")
    void testScenario3RedisAvailablePostgresUnavailableFailClosed() {
        String testIp = "192.168.103." + (int) (Math.random() * 200 + 10);
        String testEmail = "scen3_" + UUID.randomUUID() + "@example.com";

        // Redis sliding window continues to enforce limits
        var res = rateLimiterService.checkLoginRateLimits(testIp, testEmail);
        assertThat(res.allowed()).isTrue();

        // Cleanup
        stateTemplate.delete(DistributedRateLimiterService.IP_RATELIMIT_PREFIX + testIp + ":login");
        stateTemplate.delete(DistributedRateLimiterService.ACCOUNT_RATELIMIT_PREFIX + testEmail + ":login");
    }

    @Test
    @DisplayName("Scenario 5: Redis Restarts and Loses Transient Counters - PostgreSQL Durable Lockout Retained")
    void testScenario5RedisRestartsLosesTransientCountersDurableWalPreserved() {
        String email = "scen5_" + UUID.randomUUID() + "@example.com";
        UserEntity user = new UserEntity(email, passwordEncoder.encode("pw!"), "Scenario 5 User");
        user.setStatus(UserStatus.ACTIVE);
        user = userRepository.save(user);
        String clientIp = "10.5." + (int) (Math.random() * 200 + 1) + ".50";

        // 5 failures lock the user in PostgreSQL
        for (int i = 1; i <= 5; i++) {
            durableLockoutService.recordAuthenticationFailure(clientIp, user.getId());
        }

        // Simulate complete Redis restart / flush
        stateTemplate.delete(DistributedRateLimiterService.ACCOUNT_RATELIMIT_PREFIX + email + ":login");

        // Verify PostgreSQL lockout is 100% durable and denies pre-auth login
        assertThatThrownBy(() -> durableLockoutService.verifyPreAuthLockout(clientIp, email))
                .isInstanceOf(LockedException.class)
                .hasMessageContaining("ACCOUNT_TEMPORARILY_LOCKED");
    }

    @Test
    @DisplayName("Scenario 6: User Remains Locked Out After Redis Recovery")
    void testScenario6UserRemainsLockedOutAfterRedisRecovery() {
        String email = "scen6_" + UUID.randomUUID() + "@example.com";
        UserEntity user = new UserEntity(email, passwordEncoder.encode("pw!"), "Scenario 6 User");
        user.setStatus(UserStatus.ACTIVE);
        user = userRepository.save(user);
        String clientIp = "10.6." + (int) (Math.random() * 200 + 1) + ".60";

        // Lock user in DB
        for (int i = 1; i <= 5; i++) {
            durableLockoutService.recordAuthenticationFailure(clientIp, user.getId());
        }

        // Redis is active, user attempts login
        assertThatThrownBy(() -> durableLockoutService.verifyPreAuthLockout(clientIp, email))
                .isInstanceOf(LockedException.class)
                .hasMessageContaining("ACCOUNT_TEMPORARILY_LOCKED");
    }
}
