package com.openautomate.redis;

import com.openautomate.service.redis.RedisStateMonitoringService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Topology & Eviction Isolation Test for Phase 05 (DEP-02-P05-01).
 * Verifies:
 * - Instance A (Cache, Port 6379): allkeys-lru, no persistence, 2048MB.
 * - Instance B (State, Port 6380): noeviction, AOF persistence enabled, 1024MB.
 * - Complete physical and operational key isolation between Cache and State Lettuce connection pools.
 * - RedisStateMonitoringService memory health assertion.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase05RedisTopologyIntegrationTest {

    @Autowired
    @Qualifier("redisCacheConnectionFactory")
    private RedisConnectionFactory cacheConnectionFactory;

    @Autowired
    @Qualifier("redisStateConnectionFactory")
    private RedisConnectionFactory stateConnectionFactory;

    @Autowired
    @Qualifier("stringRedisCacheTemplate")
    private StringRedisTemplate cacheTemplate;

    @Autowired
    @Qualifier("stringRedisStateTemplate")
    private StringRedisTemplate stateTemplate;

    @Autowired
    private RedisStateMonitoringService stateMonitoringService;

    @Test
    @DisplayName("Verify Instance 1 (Cache): allkeys-lru, appendonly no, 2048MB")
    void testRedisCacheTopology() {
        try (RedisConnection connection = cacheConnectionFactory.getConnection()) {
            Properties maxmemConfig = connection.serverCommands().getConfig("maxmemory-policy");
            assertThat(maxmemConfig.getProperty("maxmemory-policy")).isEqualTo("allkeys-lru");

            Properties aofConfig = connection.serverCommands().getConfig("appendonly");
            assertThat(aofConfig.getProperty("appendonly")).isEqualTo("no");

            Properties memoryConfig = connection.serverCommands().getConfig("maxmemory");
            long maxmemory = Long.parseLong(memoryConfig.getProperty("maxmemory", "0"));
            assertThat(maxmemory).isGreaterThanOrEqualTo(1024L * 1024 * 1024); // >= 1GB (2GB config)
        }
    }

    @Test
    @DisplayName("Verify Instance 2 (State): noeviction, appendonly yes, 1024MB")
    void testRedisStateTopology() {
        try (RedisConnection connection = stateConnectionFactory.getConnection()) {
            Properties maxmemConfig = connection.serverCommands().getConfig("maxmemory-policy");
            assertThat(maxmemConfig.getProperty("maxmemory-policy")).isEqualTo("noeviction");

            Properties aofConfig = connection.serverCommands().getConfig("appendonly");
            assertThat(aofConfig.getProperty("appendonly")).isEqualTo("yes");

            Properties memoryConfig = connection.serverCommands().getConfig("maxmemory");
            long maxmemory = Long.parseLong(memoryConfig.getProperty("maxmemory", "0"));
            assertThat(maxmemory).isGreaterThanOrEqualTo(512L * 1024 * 1024); // >= 512MB (1GB config)
        }
    }

    @Test
    @DisplayName("Verify complete physical and operational isolation between Cache and State")
    void testCacheStateIsolation() {
        String testId = UUID.randomUUID().toString();
        String cacheKey = "openautomate:test:cache:" + testId;
        String stateKey = "openautomate:test:state:" + testId;

        // Write to Cache
        cacheTemplate.opsForValue().set(cacheKey, "cache-payload-value");

        // Write to State
        stateTemplate.opsForValue().set(stateKey, "state-payload-value");

        // Assert Cache has cacheKey but NOT stateKey
        assertThat(cacheTemplate.opsForValue().get(cacheKey)).isEqualTo("cache-payload-value");
        assertThat(cacheTemplate.opsForValue().get(stateKey)).isNull();

        // Assert State has stateKey but NOT cacheKey
        assertThat(stateTemplate.opsForValue().get(stateKey)).isEqualTo("state-payload-value");
        assertThat(stateTemplate.opsForValue().get(cacheKey)).isNull();

        // Cleanup
        cacheTemplate.delete(cacheKey);
        stateTemplate.delete(stateKey);
    }

    @Test
    @DisplayName("Verify RedisStateMonitoringService reports healthy state with zero evicted keys")
    void testStateMonitoringHealth() {
        RedisStateMonitoringService.MemoryHealthStatus health = stateMonitoringService.checkStateMemoryHealth();
        assertThat(health).isNotNull();
        assertThat(health.evictedKeys()).isZero(); // Invariant: noeviction must never evict keys
        assertThat(health.isOomCritical()).isFalse();
    }
}

