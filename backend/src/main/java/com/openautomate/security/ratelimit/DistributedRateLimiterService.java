package com.openautomate.security.ratelimit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Layer 1 Pre-Authentication Distributed Sliding-Window Rate Limiter (Phase 05 Domain 4).
 * Uses Redis State (Port 6380, noeviction) running 'rate_limit_server_time.lua'.
 * Features:
 * - Shared Redis Server TIME (cluster-synchronized wall clock).
 * - Non-decreasing score clamping against NTP / backward clock steps.
 * - Anti-spoofed IP and Account rate limits (5 req / 1 min default).
 * - Fail-closed / local fallback when Redis is unavailable.
 */
@Service
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class DistributedRateLimiterService {

    private static final Logger log = LoggerFactory.getLogger(DistributedRateLimiterService.class);

    public static final String IP_RATELIMIT_PREFIX = "openautomate:state:ratelimit:ip:";
    public static final String ACCOUNT_RATELIMIT_PREFIX = "openautomate:state:ratelimit:account:";
    public static final String PROJECT_RATELIMIT_PREFIX = "openautomate:state:ratelimit:project:";

    public enum RateLimitTier {
        LOGIN_ACCOUNT(60_000L, 5),       // 5 requests / 60 seconds
        LOGIN_IP(60_000L, 5),            // 5 requests / 60 seconds
        IP_BURST(300_000L, 20),          // 20 requests / 300 seconds (5 min)
        PROJECT_MUTATION(60_000L, 60);   // 60 requests / 60 seconds (1 min)

        private final long windowMs;
        private final int maxRequests;

        RateLimitTier(long windowMs, int maxRequests) {
            this.windowMs = windowMs;
            this.maxRequests = maxRequests;
        }

        public long getWindowMs() { return windowMs; }
        public int getMaxRequests() { return maxRequests; }
    }

    private static final long DEFAULT_WINDOW_MS = 60_000L; // 1 minute
    private static final int DEFAULT_MAX_REQUESTS = 5;      // 5 requests per minute

    private final StringRedisTemplate redisStateTemplate;
    private final DefaultRedisScript<List> rateLimitScript;

    // In-memory fallback buckets for Redis outage (Scenario 2)
    private final Map<String, LocalBucket> localBuckets = new ConcurrentHashMap<>();

    public DistributedRateLimiterService(
            @Qualifier("stringRedisStateTemplate") StringRedisTemplate redisStateTemplate) {
        this.redisStateTemplate = redisStateTemplate;
        this.rateLimitScript = new DefaultRedisScript<>();
        this.rateLimitScript.setScriptSource(
                new ResourceScriptSource(new ClassPathResource("lua/rate_limit_server_time.lua")));
        this.rateLimitScript.setResultType(List.class);
    }

    public record RateLimitResult(boolean allowed, long retryAfterSeconds, long remainingRequests) {}

    /**
     * Checks rate limit for a specific key and pre-configured tier.
     */
    public RateLimitResult checkRateLimit(String key, RateLimitTier tier) {
        return checkRateLimit(key, tier.getWindowMs(), tier.getMaxRequests());
    }

    /**
     * Checks rate limit for project mutations (60 requests / 60 seconds).
     */
    public RateLimitResult checkProjectMutationRateLimit(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            return new RateLimitResult(true, 0, RateLimitTier.PROJECT_MUTATION.getMaxRequests());
        }
        String key = PROJECT_RATELIMIT_PREFIX + projectId + ":mutation";
        return checkRateLimit(key, RateLimitTier.PROJECT_MUTATION);
    }

    /**
     * Checks general IP burst rate limit (20 requests / 300 seconds).
     */
    public RateLimitResult checkIpBurstRateLimit(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return new RateLimitResult(true, 0, RateLimitTier.IP_BURST.getMaxRequests());
        }
        String key = IP_RATELIMIT_PREFIX + clientIp + ":burst";
        return checkRateLimit(key, RateLimitTier.IP_BURST);
    }

    /**
     * Checks rate limit for a specific key.
     */
    public RateLimitResult checkRateLimit(String key, long windowMs, int maxRequests) {
        String nonce = UUID.randomUUID().toString();
        try {
            List<?> result = redisStateTemplate.execute(
                    rateLimitScript,
                    Collections.singletonList(key),
                    String.valueOf(windowMs),
                    String.valueOf(maxRequests),
                    nonce
            );

            if (result != null && result.size() >= 2) {
                long allowedFlag = ((Number) result.get(0)).longValue();
                long secondParam = ((Number) result.get(1)).longValue();

                if (allowedFlag == 1L) {
                    return new RateLimitResult(true, 0, secondParam);
                } else {
                    return new RateLimitResult(false, secondParam, 0);
                }
            }
        } catch (Exception ex) {
            log.warn("Redis State rate limiter unavailable for key '{}', falling back to local bucket: {}", key, ex.getMessage());
            return checkLocalFallback(key, windowMs, maxRequests);
        }

        return new RateLimitResult(true, 0, 0);
    }

    /**
     * Evaluates Layer 1 login rate limits for both client IP and user account.
     */
    public RateLimitResult checkLoginRateLimits(String clientIp, String email) {
        // 1. IP rate limit check
        if (clientIp != null && !clientIp.isBlank()) {
            String ipKey = IP_RATELIMIT_PREFIX + clientIp + ":login";
            RateLimitResult ipResult = checkRateLimit(ipKey, DEFAULT_WINDOW_MS, DEFAULT_MAX_REQUESTS);
            if (!ipResult.allowed()) {
                log.warn("IP '{}' exceeded login rate limit (retry after {}s)", clientIp, ipResult.retryAfterSeconds());
                return ipResult;
            }
        }

        // 2. Account rate limit check
        if (email != null && !email.isBlank()) {
            String normalizedEmail = email.trim().toLowerCase();
            String accountKey = ACCOUNT_RATELIMIT_PREFIX + normalizedEmail + ":login";
            RateLimitResult accountResult = checkRateLimit(accountKey, DEFAULT_WINDOW_MS, DEFAULT_MAX_REQUESTS);
            if (!accountResult.allowed()) {
                log.warn("Account '{}' exceeded login rate limit (retry after {}s)", normalizedEmail, accountResult.retryAfterSeconds());
                return accountResult;
            }
        }

        return new RateLimitResult(true, 0, DEFAULT_MAX_REQUESTS);
    }

    private RateLimitResult checkLocalFallback(String key, long windowMs, int maxRequests) {
        long now = System.currentTimeMillis();
        LocalBucket bucket = localBuckets.compute(key, (k, existing) -> {
            if (existing == null || now - existing.windowStart > windowMs) {
                return new LocalBucket(now, new AtomicInteger(1));
            }
            existing.count.incrementAndGet();
            return existing;
        });

        if (bucket.count.get() > maxRequests) {
            long retryAfter = Math.max(1, (bucket.windowStart + windowMs - now) / 1000);
            return new RateLimitResult(false, retryAfter, 0);
        }
        return new RateLimitResult(true, 0, maxRequests - bucket.count.get());
    }

    private record LocalBucket(long windowStart, AtomicInteger count) {}
}

