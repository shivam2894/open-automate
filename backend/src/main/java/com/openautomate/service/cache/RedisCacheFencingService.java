package com.openautomate.service.cache;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Service enforcing the Three-Layer Cache Consistency Architecture for Redis Cache (Instance 1, Port 6379):
 * - Layer 1: Immutable commit-scoped caching (zero staleness by definition).
 *   Cache keys:
 *     - openautomate:cache:object:{projectId}:{gitCommitSha}:{objectId}
 *     - openautomate:cache:git:tree:{projectId}:{gitCommitSha}
 * - Layer 2: Monotonic absolute-deadline lease fencing with enforced 1.0s transport budget deduction,
 *   5.0s pre-dispatch fill window guard, and tombstone version floor protection.
 *   Cache keys:
 *     - openautomate:cache:project:{projectId}
 * - Layer 3: Optimistic locking integration (tombstone emission, safe defensive unlinking, and ETag/If-Match).
 */
@Service
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class RedisCacheFencingService {

    private static final Logger log = LoggerFactory.getLogger(RedisCacheFencingService.class);

    public static final String CACHE_OBJECT_PREFIX = "openautomate:cache:object:";
    public static final String CACHE_GIT_TREE_PREFIX = "openautomate:cache:git:tree:";
    public static final String CACHE_PROJECT_PREFIX = "openautomate:cache:project:";

    private static final long FILL_WINDOW_NANOS = 5_000_000_000L; // 5.0 seconds
    private static final long MAX_LEASE_NANOS = 300_000_000_000L; // 300.0 seconds
    private static final long TRANSPORT_BUDGET_NANOS = 1_000_000_000L; // 1.0 second
    private static final long ANOMALY_THRESHOLD_NANOS = 6_000_000_000L; // 6.0 seconds

    private final StringRedisTemplate redisCacheTemplate;
    private final ObjectMapper objectMapper;
    private final DefaultRedisScript<Long> absoluteDeadlineScript;
    private final DefaultRedisScript<Long> safeDefensiveUnlinkScript;

    public RedisCacheFencingService(
            @Qualifier("stringRedisCacheTemplate") StringRedisTemplate redisCacheTemplate,
            ObjectMapper objectMapper) {
        this.redisCacheTemplate = redisCacheTemplate;
        this.objectMapper = objectMapper;

        this.absoluteDeadlineScript = new DefaultRedisScript<>();
        this.absoluteDeadlineScript.setScriptSource(
                new ResourceScriptSource(new ClassPathResource("lua/absolute_deadline_cache_set.lua")));
        this.absoluteDeadlineScript.setResultType(Long.class);

        this.safeDefensiveUnlinkScript = new DefaultRedisScript<>();
        this.safeDefensiveUnlinkScript.setScriptSource(
                new ResourceScriptSource(new ClassPathResource("lua/safe_defensive_unlink.lua")));
        this.safeDefensiveUnlinkScript.setResultType(Long.class);
    }

    // --------------------------------------------------------------------------
    // Key Builders
    // --------------------------------------------------------------------------

    public static String buildObjectCacheKey(String projectId, String gitCommitSha, String objectId) {
        return CACHE_OBJECT_PREFIX + projectId + ":" + gitCommitSha + ":" + objectId;
    }

    public static String buildGitTreeCacheKey(String projectId, String gitCommitSha) {
        return CACHE_GIT_TREE_PREFIX + projectId + ":" + gitCommitSha;
    }

    public static String buildProjectCacheKey(String projectId) {
        return CACHE_PROJECT_PREFIX + projectId;
    }

    // --------------------------------------------------------------------------
    // Layer 1: Immutable Commit-Scoped Cache
    // --------------------------------------------------------------------------

    /**
     * Stores an immutable Object Repository definition scoped by commit SHA.
     */
    public <T> void putObject(String projectId, String gitCommitSha, String objectId, T payload) {
        putImmutable(buildObjectCacheKey(projectId, gitCommitSha, objectId), payload);
    }

    /**
     * Retrieves an immutable Object Repository definition scoped by commit SHA.
     */
    public <T> Optional<T> getObject(String projectId, String gitCommitSha, String objectId, Class<T> targetClass) {
        return getImmutable(buildObjectCacheKey(projectId, gitCommitSha, objectId), targetClass);
    }

    /**
     * Stores an immutable Git-tree definition scoped by commit SHA.
     */
    public <T> void putGitTree(String projectId, String gitCommitSha, T payload) {
        putImmutable(buildGitTreeCacheKey(projectId, gitCommitSha), payload);
    }

    /**
     * Retrieves an immutable Git-tree definition scoped by commit SHA.
     */
    public <T> Optional<T> getGitTree(String projectId, String gitCommitSha, Class<T> targetClass) {
        return getImmutable(buildGitTreeCacheKey(projectId, gitCommitSha), targetClass);
    }

    /**
     * Generic immutable cache put.
     */
    public <T> void putImmutable(String key, T payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            redisCacheTemplate.opsForValue().set(key, json);
        } catch (Exception ex) {
            log.warn("Failed to write immutable cache entry '{}': {}", key, ex.getMessage());
        }
    }

    /**
     * Generic immutable cache get.
     */
    public <T> Optional<T> getImmutable(String key, Class<T> targetClass) {
        try {
            String json = redisCacheTemplate.opsForValue().get(key);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, targetClass));
        } catch (Exception ex) {
            log.warn("Failed to read immutable cache entry '{}': {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    // --------------------------------------------------------------------------
    // Layer 2: Monotonic Absolute-Deadline Fenced Cache
    // --------------------------------------------------------------------------

    /**
     * Stores a mutable Project entity with monotonic absolute-deadline lease fencing.
     */
    public <T> boolean putProject(String projectId, T payload, long candidateVersion, long tReadNanos) {
        return putMutableWithFencing(buildProjectCacheKey(projectId), payload, candidateVersion, tReadNanos);
    }

    /**
     * Reads a mutable Project entity from cache.
     */
    public <T> Optional<T> getProject(String projectId, Class<T> targetClass) {
        return getMutable(buildProjectCacheKey(projectId), targetClass);
    }

    /**
     * Evicts a mutable Project entity, installing a 60s tombstone floor.
     */
    public void evictProject(String projectId, long newVersion) {
        evictMutable(buildProjectCacheKey(projectId), newVersion);
    }

    /**
     * Stores a mutable entity with monotonic absolute-deadline lease fencing.
     *
     * @param key cache key (e.g. openautomate:cache:project:{projectId})
     * @param payload entity or DTO to serialize
     * @param candidateVersion the version of the entity as read from PostgreSQL
     * @param tReadNanos System.nanoTime() tick recorded immediately when PostgreSQL read completed
     * @return true if accepted by Redis, false if dropped or rejected
     */
    public <T> boolean putMutableWithFencing(String key, T payload, long candidateVersion, long tReadNanos) {
        long tNowPreFill = System.nanoTime();
        long deltaTLocal = tNowPreFill - tReadNanos;

        // 1. Enforced 5.0-second Fill Window Guard
        if (deltaTLocal >= FILL_WINDOW_NANOS) {
            log.warn("Cache candidate dropped for key '{}': deltaTLocal {}ms exceeded 5.0s fill window",
                    key, Duration.ofNanos(deltaTLocal).toMillis());
            return false;
        }

        // 2. Enforced 1.0-second Transport Budget Deduction
        long remainingNanos = MAX_LEASE_NANOS - deltaTLocal - TRANSPORT_BUDGET_NANOS;
        long ttlSeconds = remainingNanos / 1_000_000_000L;
        if (ttlSeconds <= 0) {
            log.warn("Cache candidate dropped for key '{}': calculated TTL {}s <= 0", key, ttlSeconds);
            return false;
        }

        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            log.error("Failed to serialize cache payload for key '{}': {}", key, e.getMessage());
            return false;
        }

        try {
            // 3. Atomic In-Key Version Check & Absolute Deadline Population Script
            Long result = redisCacheTemplate.execute(
                    absoluteDeadlineScript,
                    Collections.singletonList(key),
                    payloadJson,
                    String.valueOf(candidateVersion),
                    String.valueOf(ttlSeconds)
            );

            long tAck = System.nanoTime();
            long deltaTTotal = tAck - tReadNanos;

            // 4. Post-Write Latency Check & Defensive Anomaly Revocation
            if (deltaTTotal > ANOMALY_THRESHOLD_NANOS) {
                log.warn("Cache write anomaly detected for key '{}': deltaTTotal {}ms > 6.0s. Dispatching safe defensive UNLINK",
                        key, Duration.ofNanos(deltaTTotal).toMillis());
                dispatchDefensiveUnlink(key, candidateVersion);
            }

            return result != null && result == 1L;
        } catch (Exception ex) {
            log.warn("Cache write failed or timed out for key '{}': {}. Dispatching safe defensive UNLINK", key, ex.getMessage());
            dispatchDefensiveUnlink(key, candidateVersion);
            return false;
        }
    }

    /**
     * Reads a mutable entity from cache. Rejects tombstones.
     */
    public <T> Optional<T> getMutable(String key, Class<T> targetClass) {
        try {
            String json = redisCacheTemplate.opsForValue().get(key);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            JsonNode root = objectMapper.readTree(json);
            if (root.has("tombstone") && root.get("tombstone").asBoolean()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.treeToValue(root, targetClass));
        } catch (Exception ex) {
            log.warn("Failed to read mutable cache entry '{}': {}", key, ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Post-commit eviction hook: sets a version tombstone with 60s TTL.
     * The tombstone acts as an active version floor preventing concurrent or delayed stale fills.
     * It is NOT unlinked, guaranteeing the version floor remains intact for 60 seconds.
     */
    public void evictMutable(String key, long newVersion) {
        try {
            String tombstoneJson = String.format("{\"tombstone\":true,\"version\":%d}", newVersion);
            redisCacheTemplate.opsForValue().set(key, tombstoneJson, Duration.ofSeconds(60));
            log.debug("Installed version tombstone for key '{}' at version floor {}", key, newVersion);
        } catch (Exception ex) {
            log.warn("Failed to set tombstone for key '{}': {}", key, ex.getMessage());
        }
    }

    /**
     * Asynchronously dispatches a SAFE defensive UNLINK.
     * Uses safe_defensive_unlink.lua to ensure:
     * - It NEVER deletes a tombstone floor!
     * - It NEVER deletes a newer version committed by another node!
     */
    public void dispatchDefensiveUnlink(String key, long candidateVersion) {
        CompletableFuture.runAsync(() -> {
            try {
                redisCacheTemplate.execute(
                        safeDefensiveUnlinkScript,
                        Collections.singletonList(key),
                        String.valueOf(candidateVersion)
                );
                log.debug("Safe defensive UNLINK executed for key '{}' at candidate version {}", key, candidateVersion);
            } catch (Exception ex) {
                log.warn("Safe defensive UNLINK failed for key '{}': {}", key, ex.getMessage());
            }
        });
    }

    /**
     * Overload for backward compatibility.
     */
    public void dispatchDefensiveUnlink(String key) {
        dispatchDefensiveUnlink(key, Long.MAX_VALUE);
    }
}
