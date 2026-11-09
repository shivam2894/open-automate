package com.openautomate.service.redis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Service monitoring Redis State memory utilization, fragmentation, and OOM indicators
 * with Circuit Breaker tracking and automated 60-second recovery (Phase 05 Section 4, DEP-02-P05-01).
 */
@Service
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class RedisStateMonitoringService {

    private static final Logger log = LoggerFactory.getLogger(RedisStateMonitoringService.class);

    public enum CircuitBreakerState {
        HEALTHY,
        DEGRADED_WARNING,
        CRITICAL_OOM
    }

    private final RedisConnectionFactory stateConnectionFactory;
    private final AtomicReference<CircuitBreakerState> circuitBreakerState =
            new AtomicReference<>(CircuitBreakerState.HEALTHY);
    private final AtomicReference<Instant> lowMemorySince = new AtomicReference<>(null);

    private Duration sustainedRecoveryDuration = Duration.ofSeconds(60);

    public RedisStateMonitoringService(
            @Qualifier("redisStateConnectionFactory") RedisConnectionFactory stateConnectionFactory) {
        this.stateConnectionFactory = stateConnectionFactory;
    }

    public record MemoryHealthStatus(
            long usedMemoryBytes,
            long maxMemoryBytes,
            double memoryRatio,
            double fragmentationRatio,
            long evictedKeys,
            long oomErrors,
            boolean isOomWarning,
            boolean isOomCritical,
            CircuitBreakerState circuitBreakerState
    ) {}

    public MemoryHealthStatus checkStateMemoryHealth() {
        try (RedisConnection connection = stateConnectionFactory.getConnection()) {
            Properties memInfo = connection.serverCommands().info("memory");
            Properties statsInfo = connection.serverCommands().info("stats");
            Properties errorStatsInfo = null;
            try {
                errorStatsInfo = connection.serverCommands().info("errorstats");
            } catch (Exception ignored) {}

            long usedMemory = parseLong(memInfo, "used_memory", 0L);
            long maxMemory = parseLong(memInfo, "maxmemory", 1024L * 1024 * 1024); // default 1GB
            double memFragRatio = parseDouble(memInfo, "mem_fragmentation_ratio", 1.0);
            long evictedKeys = parseLong(statsInfo, "evicted_keys", 0L);
            long oomErrors = parseOomErrors(errorStatsInfo, statsInfo);

            double ratio = maxMemory > 0 ? (double) usedMemory / (double) maxMemory : 0.0;
            boolean warning = ratio >= 0.75;
            boolean critical = ratio >= 0.90 || oomErrors > 0;

            updateCircuitBreaker(ratio, warning, critical);

            if (critical) {
                log.error("CRITICAL: Redis State memory utilization is at {:.2f}% (used: {} MB, max: {} MB, OOM errors: {})",
                        ratio * 100, usedMemory / (1024 * 1024), maxMemory / (1024 * 1024), oomErrors);
            } else if (warning) {
                log.warn("WARNING: Redis State memory utilization is at {:.2f}% (used: {} MB, max: {} MB)",
                        ratio * 100, usedMemory / (1024 * 1024), maxMemory / (1024 * 1024));
            }

            if (evictedKeys > 0) {
                log.error("INVARIANT VIOLATION: Redis State evicted {} keys under 'noeviction' policy!", evictedKeys);
            }

            return new MemoryHealthStatus(
                    usedMemory, maxMemory, ratio, memFragRatio, evictedKeys, oomErrors,
                    warning, critical, circuitBreakerState.get());
        } catch (Exception ex) {
            log.warn("Failed to query Redis State memory health: {}", ex.getMessage());
            return new MemoryHealthStatus(0L, 0L, 0.0, 0.0, 0L, 0L, false, false, circuitBreakerState.get());
        }
    }

    public CircuitBreakerState getCircuitBreakerState() {
        return circuitBreakerState.get();
    }

    public void setCircuitBreakerState(CircuitBreakerState state) {
        this.circuitBreakerState.set(state);
    }

    public void setSustainedRecoveryDuration(Duration duration) {
        this.sustainedRecoveryDuration = duration;
    }

    public void resetCircuitBreaker() {
        this.circuitBreakerState.set(CircuitBreakerState.HEALTHY);
        this.lowMemorySince.set(null);
        this.sustainedRecoveryDuration = Duration.ofSeconds(60);
    }

    public void updateCircuitBreaker(double ratio, boolean warning, boolean critical) {
        CircuitBreakerState current = circuitBreakerState.get();
        if (critical) {
            circuitBreakerState.set(CircuitBreakerState.CRITICAL_OOM);
            lowMemorySince.set(null);
        } else if (warning && current != CircuitBreakerState.CRITICAL_OOM) {
            circuitBreakerState.set(CircuitBreakerState.DEGRADED_WARNING);
            lowMemorySince.set(null);
        } else if (ratio < 0.70) {
            // Memory is below 70% recovery ceiling
            if (current != CircuitBreakerState.HEALTHY) {
                Instant since = lowMemorySince.updateAndGet(existing -> existing == null ? Instant.now() : existing);
                if (Duration.between(since, Instant.now()).compareTo(sustainedRecoveryDuration) >= 0) {
                    circuitBreakerState.set(CircuitBreakerState.HEALTHY);
                    lowMemorySince.set(null);
                    log.info("Redis State Circuit Breaker recovered to HEALTHY after memory < 70% sustained for {}s",
                            sustainedRecoveryDuration.toSeconds());
                }
            } else {
                lowMemorySince.set(null);
            }
        } else {
            lowMemorySince.set(null);
        }
    }

    private long parseOomErrors(Properties errorStats, Properties stats) {
        long count = 0L;
        if (errorStats != null) {
            for (String key : errorStats.stringPropertyNames()) {
                if (key.startsWith("errorstat_OOM")) {
                    // format: errorstat_OOM:count=X
                    String val = errorStats.getProperty(key);
                    count += extractCount(val);
                }
            }
        }
        if (count == 0 && stats != null && stats.containsKey("errorstat_OOM")) {
            count = extractCount(stats.getProperty("errorstat_OOM"));
        }
        return count;
    }

    private long extractCount(String propertyVal) {
        if (propertyVal == null) return 0L;
        try {
            if (propertyVal.contains("count=")) {
                String sub = propertyVal.substring(propertyVal.indexOf("count=") + 6);
                int comma = sub.indexOf(',');
                if (comma > 0) sub = sub.substring(0, comma);
                return Long.parseLong(sub.trim());
            }
            return Long.parseLong(propertyVal.trim());
        } catch (Exception e) {
            return 0L;
        }
    }

    private long parseLong(Properties props, String key, long defaultVal) {
        if (props == null || !props.containsKey(key)) return defaultVal;
        try {
            return Long.parseLong(props.getProperty(key).trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    private double parseDouble(Properties props, String key, double defaultVal) {
        if (props == null || !props.containsKey(key)) return defaultVal;
        try {
            return Double.parseDouble(props.getProperty(key).trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }
}
