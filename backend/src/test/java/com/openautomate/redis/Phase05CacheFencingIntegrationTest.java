package com.openautomate.redis;

import com.openautomate.service.cache.RedisCacheFencingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Multi-Tier Distributed Cache & Monotonic Absolute-Deadline Fencing Integration Test
 * (Phase 05 Domain 1, DEP-02-P05-01).
 * Verifies:
 * - Layer 1: Immutable Git commit-scoping for objects and Git trees.
 * - Layer 2: Monotonic absolute-deadline fencing with 5.0s fill window guard,
 *   1.0s client transport budget deduction, in-key version checks, and tombstone version floors.
 * - Layer 3: Safe defensive UNLINK, tombstone preservation, and optimistic locking integration.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Phase05CacheFencingIntegrationTest {

    @Autowired
    private RedisCacheFencingService cacheFencingService;

    @Autowired
    @Qualifier("stringRedisCacheTemplate")
    private StringRedisTemplate cacheTemplate;

    public record TestProjectPayload(String id, String name, long version) {}

    @Test
    @DisplayName("Layer 1: Verify immutable commit-scoped definitions are cached and retrieved")
    void testImmutableCommitScopedCache() {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String gitSha = "a1b2c3d4e5f6789012345678901234567890abcd";
        String objectId = "btn_submit";
        String key = RedisCacheFencingService.buildObjectCacheKey(projectId, gitSha, objectId);

        Map<String, Object> locatorDefinition = Map.of(
                "id", objectId,
                "strategy", "XPATH",
                "selector", "//button[@type='submit']"
        );

        cacheFencingService.putImmutable(key, locatorDefinition);

        Optional<Map> retrieved = cacheFencingService.getImmutable(key, Map.class);
        assertThat(retrieved).isPresent();
        assertThat(retrieved.get().get("id")).isEqualTo(objectId);
        assertThat(retrieved.get().get("selector")).isEqualTo("//button[@type='submit']");

        cacheTemplate.delete(key);
    }

    @Test
    @DisplayName("Layer 1: Verify two different commit SHAs cannot return one another's cached object or tree contents")
    void testObjectAndTreeCommitIsolation() {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String sha1 = "1111111111111111111111111111111111111111";
        String sha2 = "2222222222222222222222222222222222222222";
        String objectId = "header_title";

        // 1. Store distinct object definitions under commit 1 and commit 2
        Map<String, Object> def1 = Map.of("id", objectId, "text", "Commit 1 Title");
        Map<String, Object> def2 = Map.of("id", objectId, "text", "Commit 2 Title");

        cacheFencingService.putObject(projectId, sha1, objectId, def1);
        cacheFencingService.putObject(projectId, sha2, objectId, def2);

        Optional<Map> read1 = cacheFencingService.getObject(projectId, sha1, objectId, Map.class);
        Optional<Map> read2 = cacheFencingService.getObject(projectId, sha2, objectId, Map.class);

        assertThat(read1).isPresent();
        assertThat(read2).isPresent();
        assertThat(read1.get().get("text")).isEqualTo("Commit 1 Title");
        assertThat(read2.get().get("text")).isEqualTo("Commit 2 Title");
        assertThat(read1.get().get("text")).isNotEqualTo(read2.get().get("text"));

        // 2. Store distinct Git tree manifests under commit 1 and commit 2
        Map<String, Object> tree1 = Map.of("manifest", "v1.0-tree");
        Map<String, Object> tree2 = Map.of("manifest", "v2.0-tree");

        cacheFencingService.putGitTree(projectId, sha1, tree1);
        cacheFencingService.putGitTree(projectId, sha2, tree2);

        Optional<Map> treeRead1 = cacheFencingService.getGitTree(projectId, sha1, Map.class);
        Optional<Map> treeRead2 = cacheFencingService.getGitTree(projectId, sha2, Map.class);

        assertThat(treeRead1).isPresent();
        assertThat(treeRead2).isPresent();
        assertThat(treeRead1.get().get("manifest")).isEqualTo("v1.0-tree");
        assertThat(treeRead2.get().get("manifest")).isEqualTo("v2.0-tree");

        // Cleanup
        cacheTemplate.delete(RedisCacheFencingService.buildObjectCacheKey(projectId, sha1, objectId));
        cacheTemplate.delete(RedisCacheFencingService.buildObjectCacheKey(projectId, sha2, objectId));
        cacheTemplate.delete(RedisCacheFencingService.buildGitTreeCacheKey(projectId, sha1));
        cacheTemplate.delete(RedisCacheFencingService.buildGitTreeCacheKey(projectId, sha2));
    }

    @Test
    @DisplayName("Layer 2: Verify happy path mutable write sets TTL with 1.0s transport deduction")
    void testMutableFencedCacheHappyPath() {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String key = RedisCacheFencingService.buildProjectCacheKey(projectId);
        long tRead = System.nanoTime();

        TestProjectPayload payload = new TestProjectPayload(projectId, "Demo Project", 100L);

        boolean accepted = cacheFencingService.putMutableWithFencing(key, payload, 100L, tRead);
        assertThat(accepted).isTrue();

        // Verify TTL in Redis is <= 299 seconds (300s - elapsed - 1s transport budget)
        Long expireSeconds = cacheTemplate.getExpire(key, TimeUnit.SECONDS);
        assertThat(expireSeconds).isNotNull();
        assertThat(expireSeconds).isLessThanOrEqualTo(299L);
        assertThat(expireSeconds).isGreaterThan(280L);

        Optional<TestProjectPayload> cached = cacheFencingService.getMutable(key, TestProjectPayload.class);
        assertThat(cached).isPresent();
        assertThat(cached.get().name()).isEqualTo("Demo Project");
        assertThat(cached.get().version()).isEqualTo(100L);

        cacheTemplate.delete(key);
    }

    @Test
    @DisplayName("Layer 2: Verify 5.0-second fill window boundary conditions")
    void testFillWindowGuardBoundaryConditions() {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String key = RedisCacheFencingService.buildProjectCacheKey(projectId);

        // 1. Boundary: 4.8s elapsed (under 5.0s window -> ACCEPTED)
        long validTRead = System.nanoTime() - 4_800_000_000L;
        TestProjectPayload validPayload = new TestProjectPayload(projectId, "Valid Candidate", 100L);
        boolean validAccepted = cacheFencingService.putMutableWithFencing(key, validPayload, 100L, validTRead);
        assertThat(validAccepted).isTrue();
        cacheTemplate.delete(key);

        // 2. Boundary: exactly 5.0s elapsed (5_000_000_000L -> REJECTED)
        long borderTRead = System.nanoTime() - 5_000_000_000L;
        TestProjectPayload borderPayload = new TestProjectPayload(projectId, "Border Candidate", 100L);
        boolean borderAccepted = cacheFencingService.putMutableWithFencing(key, borderPayload, 100L, borderTRead);
        assertThat(borderAccepted).isFalse();
        assertThat(cacheTemplate.hasKey(key)).isFalse();

        // 3. Boundary: 6.0s elapsed (exceeded fill window and anomaly threshold -> REJECTED)
        long lateTRead = System.nanoTime() - 6_000_000_000L;
        TestProjectPayload latePayload = new TestProjectPayload(projectId, "Late Candidate", 100L);
        boolean lateAccepted = cacheFencingService.putMutableWithFencing(key, latePayload, 100L, lateTRead);
        assertThat(lateAccepted).isFalse();
        assertThat(cacheTemplate.hasKey(key)).isFalse();
    }

    @Test
    @DisplayName("Layer 2: Verify Lua script rejects candidate with version older than existing version")
    void testOlderVersionRejection() {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String key = RedisCacheFencingService.buildProjectCacheKey(projectId);

        // Step 1: Existing cache entry has version 105
        TestProjectPayload current = new TestProjectPayload(projectId, "Current Version", 105L);
        cacheFencingService.putMutableWithFencing(key, current, 105L, System.nanoTime());

        // Step 2: Slow reader attempts to write version 100
        TestProjectPayload stale = new TestProjectPayload(projectId, "Stale Version", 100L);
        boolean accepted = cacheFencingService.putMutableWithFencing(key, stale, 100L, System.nanoTime());
        assertThat(accepted).isFalse();

        // Step 3: Cache remains at version 105
        Optional<TestProjectPayload> cached = cacheFencingService.getMutable(key, TestProjectPayload.class);
        assertThat(cached).isPresent();
        assertThat(cached.get().version()).isEqualTo(105L);

        cacheTemplate.delete(key);
    }

    @Test
    @DisplayName("Layer 2: Verify writer tombstone protects against concurrent slow-reader repopulation")
    void testTombstoneVersionFloorProtection() {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String key = RedisCacheFencingService.buildProjectCacheKey(projectId);

        // Writer commits version 101 to DB and sets tombstone floor with 60s TTL
        cacheFencingService.evictMutable(key, 101L);

        // Stale reader with version 100 attempts to populate cache
        TestProjectPayload stalePayload = new TestProjectPayload(projectId, "Stale V100", 100L);
        boolean accepted = cacheFencingService.putMutableWithFencing(key, stalePayload, 100L, System.nanoTime());
        assertThat(accepted).isFalse(); // Rejected by Lua version check against tombstone

        // Candidate with identical version 101 also rejected because tombstone floor invalidates version 101
        TestProjectPayload v101Payload = new TestProjectPayload(projectId, "Stale V101", 101L);
        boolean v101Accepted = cacheFencingService.putMutableWithFencing(key, v101Payload, 101L, System.nanoTime());
        assertThat(v101Accepted).isFalse();

        // getMutable returns empty because key contains tombstone
        Optional<TestProjectPayload> result = cacheFencingService.getMutable(key, TestProjectPayload.class);
        assertThat(result).isEmpty();

        cacheTemplate.delete(key);
    }

    @Test
    @DisplayName("Deterministic Concurrency: Older read begins, newer DB commits, tombstone installed, old reader rejected")
    void testDeterministicConcurrencyOldReaderNewWriterTombstoneInterleaving() throws InterruptedException {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String key = RedisCacheFencingService.buildProjectCacheKey(projectId);

        // 1. Thread A (Reader) begins read from DB at monotonic time tRead, observing version 100
        long tReadThreadA = System.nanoTime();
        long versionThreadA = 100L;

        // 2. Thread B (Writer) commits version 101 to DB and installs tombstone floor in Redis
        long versionThreadB = 101L;
        cacheFencingService.evictProject(projectId, versionThreadB);

        // Verify tombstone is installed with 60s TTL
        String redisValue = cacheTemplate.opsForValue().get(key);
        assertThat(redisValue).contains("\"tombstone\":true");
        assertThat(redisValue).contains("\"version\":101");

        // 3. Thread A wakes up after delay and attempts to write version 100
        TestProjectPayload threadAPayload = new TestProjectPayload(projectId, "Thread A Old Data", versionThreadA);
        boolean acceptedThreadA = cacheFencingService.putProject(projectId, threadAPayload, versionThreadA, tReadThreadA);

        // MUST be rejected by the tombstone floor
        assertThat(acceptedThreadA).isFalse();

        // 4. Safe defensive unlink executed by Thread A must NOT delete Thread B's tombstone!
        cacheFencingService.dispatchDefensiveUnlink(key, versionThreadA);
        Thread.sleep(150);

        String postUnlinkValue = cacheTemplate.opsForValue().get(key);
        assertThat(postUnlinkValue).isNotNull();
        assertThat(postUnlinkValue).contains("\"tombstone\":true");
        assertThat(postUnlinkValue).contains("\"version\":101");

        cacheTemplate.delete(key);
    }

    @Test
    @DisplayName("Layer 3: Safe defensive UNLINK purges anomalous entry but NEVER deletes tombstones or newer versions")
    void testSafeDefensiveUnlinkGuarantees() throws InterruptedException {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String key = RedisCacheFencingService.buildProjectCacheKey(projectId);

        // Case 1: Key contains tombstone V101. Candidate version 100 times out -> DO NOT DELETE TOMBSTONE
        cacheFencingService.evictMutable(key, 101L);
        cacheFencingService.dispatchDefensiveUnlink(key, 100L);
        Thread.sleep(100);
        assertThat(cacheTemplate.hasKey(key)).isTrue();
        assertThat(cacheTemplate.opsForValue().get(key)).contains("\"tombstone\":true");

        // Case 2: Key contains data V105. Candidate version 100 times out -> DO NOT DELETE V105
        cacheTemplate.opsForValue().set(key, "{\"version\":105,\"name\":\"Newer Data\"}");
        cacheFencingService.dispatchDefensiveUnlink(key, 100L);
        Thread.sleep(100);
        assertThat(cacheTemplate.hasKey(key)).isTrue();
        assertThat(cacheTemplate.opsForValue().get(key)).contains("\"version\":105");

        // Case 3: Key contains data V100. Candidate version 100 times out -> SAFELY UNLINK
        cacheTemplate.opsForValue().set(key, "{\"version\":100,\"name\":\"Anomalous Data\"}");
        cacheFencingService.dispatchDefensiveUnlink(key, 100L);
        Thread.sleep(100);
        assertThat(cacheTemplate.hasKey(key)).isFalse();
    }

    @Test
    @DisplayName("Layer 2/3: Verify acknowledgement arriving after 6.0s threshold triggers safe defensive UNLINK")
    void testAckAfter6SecondThresholdTriggersDefensiveUnlink() throws Exception {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String key = RedisCacheFencingService.buildProjectCacheKey(projectId);

        StringRedisTemplate spyTemplate = org.mockito.Mockito.spy(cacheTemplate);
        org.mockito.Mockito.doAnswer(invocation -> {
            Object res = invocation.callRealMethod();
            Thread.sleep(1300);
            return res;
        }).when(spyTemplate).execute(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        RedisCacheFencingService delayedFencingService = new RedisCacheFencingService(spyTemplate, new tools.jackson.databind.ObjectMapper());

        // Candidate read occurred 4.8s ago (< 5.0s, so it passes the pre-dispatch guard)
        long tReadNanos = System.nanoTime() - 4_800_000_000L;
        TestProjectPayload payload = new TestProjectPayload(projectId, "Delayed ACK Project", 100L);

        boolean accepted = delayedFencingService.putMutableWithFencing(key, payload, 100L, tReadNanos);
        assertThat(accepted).isTrue();

        // Wait for async safe defensive UNLINK triggered by deltaTTotal > 6.0s
        Thread.sleep(250);

        // The anomalous entry must have been purged by the safe defensive UNLINK
        assertThat(cacheTemplate.hasKey(key)).isFalse();
    }

    @Test
    @DisplayName("Layer 2/3: Verify Redis write timeout with uncertain outcome schedules safe defensive UNLINK and returns false")
    void testRedisTimeoutWithUncertainWriteOutcome() throws Exception {
        String projectId = "proj_" + UUID.randomUUID().toString().substring(0, 8);
        String key = RedisCacheFencingService.buildProjectCacheKey(projectId);

        // Pre-populate anomalous entry in Redis (as if Redis committed right before timing out the client)
        cacheTemplate.opsForValue().set(key, "{\"version\":100,\"name\":\"Uncertain Outcome Data\"}");

        StringRedisTemplate throwingTemplate = org.mockito.Mockito.spy(cacheTemplate);
        org.mockito.Mockito.doThrow(new org.springframework.dao.QueryTimeoutException("Redis command timed out after 5000ms"))
                .when(throwingTemplate).execute(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        RedisCacheFencingService timeoutFencingService = new RedisCacheFencingService(throwingTemplate, new tools.jackson.databind.ObjectMapper());

        long tReadNanos = System.nanoTime();
        TestProjectPayload payload = new TestProjectPayload(projectId, "Timeout Project", 100L);

        boolean accepted = timeoutFencingService.putMutableWithFencing(key, payload, 100L, tReadNanos);
        // Must return false due to exception
        assertThat(accepted).isFalse();

        // Wait for async safe defensive UNLINK
        Thread.sleep(250);

        // Key must have been safely unlinked
        assertThat(cacheTemplate.hasKey(key)).isFalse();
    }
}
