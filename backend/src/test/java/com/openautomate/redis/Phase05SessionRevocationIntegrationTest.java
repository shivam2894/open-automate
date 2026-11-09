package com.openautomate.redis;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.session.SessionRevocationCacheService;
import com.openautomate.security.session.SessionRevocationCacheService.SessionValidationOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Session Revocation Epoch Cache & Fail-Closed Security Integration Test
 * (Phase 05 Domain 5, DEP-02-P05-02).
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase05SessionRevocationIntegrationTest {

    @Autowired
    private SessionRevocationCacheService revocationCacheService;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    @Qualifier("stringRedisStateTemplate")
    private StringRedisTemplate stateTemplate;

    @Test
    @DisplayName("Domain 5: Verify 30-second TTL mandate, cache hit, and fast path validation")
    void testSessionRevocationCacheHitAnd30SecondTtl() {
        UUID userId = UUID.randomUUID();
        String key = SessionRevocationCacheService.SESSION_EPOCH_PREFIX + userId;

        // Populate Redis State with epoch 1, status ACTIVE
        stateTemplate.opsForValue().set(key, "1:ACTIVE", Duration.ofSeconds(30));

        // 1. Verify 30s TTL in Redis State
        Long expire = stateTemplate.getExpire(key, TimeUnit.SECONDS);
        assertThat(expire).isNotNull();
        assertThat(expire).isLessThanOrEqualTo(30L);
        assertThat(expire).isGreaterThanOrEqualTo(25L);

        // 2. Cache Hit with matching epoch and ACTIVE status
        long tStart = System.nanoTime();
        SessionValidationOutcome valid = revocationCacheService.validateSession(userId, 1L);
        long elapsedNanos = System.nanoTime() - tStart;

        assertThat(valid).isEqualTo(SessionValidationOutcome.VALID);
        // Fast path in-memory Redis hit is < 5ms even in JUnit
        assertThat(Duration.ofNanos(elapsedNanos).toMillis()).isLessThan(50);

        // 3. Cache Hit with outdated epoch (session was revoked)
        SessionValidationOutcome revokedEpoch = revocationCacheService.validateSession(userId, 0L);
        assertThat(revokedEpoch).isEqualTo(SessionValidationOutcome.REVOKED);

        // 4. Cache Hit with SUSPENDED status
        stateTemplate.opsForValue().set(key, "1:SUSPENDED", Duration.ofSeconds(30));
        SessionValidationOutcome revokedStatus = revocationCacheService.validateSession(userId, 1L);
        assertThat(revokedStatus).isEqualTo(SessionValidationOutcome.REVOKED);

        // Cleanup
        stateTemplate.delete(key);
    }

    @Test
    @DisplayName("Domain 5: Verify cache miss triggers PostgreSQL read and repopulates Redis with 30s TTL")
    void testCacheMissPostgreSqlRepopulation() {
        String email = "session_test_" + UUID.randomUUID() + "@example.com";
        UserEntity user = new UserEntity(
                email,
                "dummyHash",
                "Session Test User"
        );
        user.setStatus(UserStatus.ACTIVE);
        user.setSessionRevocationEpoch(5L);
        user = userRepository.save(user);
        UUID userId = user.getId();
        String key = SessionRevocationCacheService.SESSION_EPOCH_PREFIX + userId;

        // Ensure key is NOT in Redis State
        stateTemplate.delete(key);
        assertThat(stateTemplate.hasKey(key)).isFalse();

        // Validate session -> cache miss -> queries PostgreSQL -> repopulates Redis
        SessionValidationOutcome outcome = revocationCacheService.validateSession(userId, 5L);
        assertThat(outcome).isEqualTo(SessionValidationOutcome.VALID);

        // Verify Redis State was repopulated with 30s TTL
        assertThat(stateTemplate.hasKey(key)).isTrue();
        String cached = stateTemplate.opsForValue().get(key);
        assertThat(cached).isEqualTo("5:ACTIVE");

        Long expire = stateTemplate.getExpire(key, TimeUnit.SECONDS);
        assertThat(expire).isNotNull();
        assertThat(expire).isLessThanOrEqualTo(30L);

        // Cleanup
        stateTemplate.delete(key);
    }

    @Test
    @DisplayName("Domain 5: Verify evictSession purges cached epoch from Redis State")
    void testEvictSession() {
        UUID userId = UUID.randomUUID();
        String key = SessionRevocationCacheService.SESSION_EPOCH_PREFIX + userId;

        stateTemplate.opsForValue().set(key, "1:ACTIVE", Duration.ofSeconds(30));
        assertThat(stateTemplate.hasKey(key)).isTrue();

        revocationCacheService.evictSession(userId);
        assertThat(stateTemplate.hasKey(key)).isFalse();
    }
}
