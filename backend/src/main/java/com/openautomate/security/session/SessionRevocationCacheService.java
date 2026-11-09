package com.openautomate.security.session;

import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Read-through session revocation cache service (Phase 05 Domain 5, DEP-02-P05-02).
 * Caches user session_revocation_epoch and status in Redis State with strictly 30-second TTL.
 * Enforces strict fail-closed security: if Redis and PostgreSQL both cannot verify state,
 * requests are rejected with HTTP 503 (SECURITY_STATE_UNVERIFIABLE).
 */
@Service
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class SessionRevocationCacheService {

    private static final Logger log = LoggerFactory.getLogger(SessionRevocationCacheService.class);
    public static final String SESSION_EPOCH_PREFIX = "openautomate:state:auth:epoch:";
    public static final Duration SESSION_EPOCH_TTL = Duration.ofSeconds(30);

    private final StringRedisTemplate redisStateTemplate;
    private final UserJpaRepository userRepository;

    public SessionRevocationCacheService(
            @Qualifier("stringRedisStateTemplate") StringRedisTemplate redisStateTemplate,
            @Autowired(required = false) UserJpaRepository userRepository) {
        this.redisStateTemplate = redisStateTemplate;
        this.userRepository = userRepository;
    }

    public enum SessionValidationOutcome {
        VALID,
        REVOKED,
        UNVERIFIABLE
    }

    /**
     * Validates whether the given user session is still active and unrevoked.
     */
    public SessionValidationOutcome validateSession(UUID userId, long authenticatedEpoch) {
        if (userId == null) {
            return SessionValidationOutcome.REVOKED;
        }

        String key = SESSION_EPOCH_PREFIX + userId;

        // 1. Try reading from Redis State (< 0.2ms)
        try {
            String cached = redisStateTemplate.opsForValue().get(key);
            if (cached != null && !cached.isBlank()) {
                String[] parts = cached.split(":");
                if (parts.length >= 2) {
                    long cachedEpoch = Long.parseLong(parts[0]);
                    String cachedStatus = parts[1];
                    if (cachedEpoch == authenticatedEpoch && "ACTIVE".equalsIgnoreCase(cachedStatus)) {
                        return SessionValidationOutcome.VALID;
                    } else {
                        log.warn("Session revoked for user '{}': cachedEpoch={}, authEpoch={}, cachedStatus={}",
                                userId, cachedEpoch, authenticatedEpoch, cachedStatus);
                        return SessionValidationOutcome.REVOKED;
                    }
                }
            }
        } catch (Exception redisEx) {
            log.warn("Redis State outage or timeout reading session epoch for user '{}': {}", userId, redisEx.getMessage());
            // Redis outage: proceed to PostgreSQL fallback below
        }

        // 2. Redis Miss or Redis Outage: Query PostgreSQL directly
        if (userRepository == null) {
            return SessionValidationOutcome.UNVERIFIABLE;
        }

        try {
            Optional<UserEntity> userOpt = userRepository.findById(userId);
            if (userOpt.isEmpty()) {
                return SessionValidationOutcome.REVOKED;
            }
            UserEntity user = userOpt.get();

            boolean isLocked = user.getLockedUntil() != null && user.getLockedUntil().isAfter(Instant.now());
            boolean isActive = user.getStatus() == UserStatus.ACTIVE && !isLocked;
            long dbEpoch = user.getSessionRevocationEpoch();

            if (isActive && dbEpoch == authenticatedEpoch) {
                // Repopulate Redis State with strict 30-second TTL (best effort if Redis is up)
                try {
                    redisStateTemplate.opsForValue().set(key, dbEpoch + ":ACTIVE", SESSION_EPOCH_TTL);
                } catch (Exception ignored) {
                }
                return SessionValidationOutcome.VALID;
            } else {
                log.warn("Session invalid in PostgreSQL for user '{}': dbEpoch={}, authEpoch={}, status={}, isLocked={}",
                        userId, dbEpoch, authenticatedEpoch, user.getStatus(), isLocked);
                return SessionValidationOutcome.REVOKED;
            }

        } catch (Exception dbEx) {
            log.error("FAIL CLOSED: PostgreSQL connection failed while validating session for user '{}': {}", userId, dbEx.getMessage());
            return SessionValidationOutcome.UNVERIFIABLE;
        }
    }

    /**
     * Evicts the session revocation cache key, executed after transaction commit.
     */
    public void evictSession(UUID userId) {
        if (userId == null) return;
        String key = SESSION_EPOCH_PREFIX + userId;

        Runnable evictionAction = () -> executeEvictionWithRetry(key, userId, 0);

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evictionAction.run();
                }
            });
        } else {
            evictionAction.run();
        }
    }

    private void executeEvictionWithRetry(String key, UUID userId, int attempt) {
        try {
            redisStateTemplate.delete(key);
            log.debug("Evicted session revocation epoch cache for user '{}'", userId);
        } catch (Exception ex) {
            if (attempt < 3) {
                long backoffMs = (attempt + 1) * 50L;
                log.warn("Failed to evict session epoch for user '{}' (attempt {}/3), retrying in {}ms: {}",
                        userId, attempt + 1, backoffMs, ex.getMessage());
                java.util.concurrent.CompletableFuture.delayedExecutor(backoffMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .execute(() -> executeEvictionWithRetry(key, userId, attempt + 1));
            } else {
                log.error("Exhausted 3 retries evicting session epoch for user '{}': {}", userId, ex.getMessage());
            }
        }
    }
}

