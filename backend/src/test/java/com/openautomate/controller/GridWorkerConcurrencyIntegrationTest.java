package com.openautomate.controller;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrency and race-condition integration tests for Phase 11B Grid Worker
 * Registry.
 * Investigates:
 * 1. Concurrent registrations for the same worker identity with different
 * incarnations.
 * 2. Concurrent heartbeat submissions from multiple threads.
 * 3. Simultaneous execution of old (fenced) vs new (active) worker incarnation
 * requests.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.grid.enabled=true",
        "openautomate.grid.bootstrap-token=owk_boot_concurrency_secret_123",
        "openautomate.grid.session-token-ttl-seconds=30",
        "openautomate.grid.heartbeat-interval-seconds=5"
})
class GridWorkerConcurrencyIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private static final String BOOTSTRAP_TOKEN = "owk_boot_concurrency_secret_123";

    @Test
    @DisplayName("Concurrency: Simultaneous registrations for same worker ID execute safely without deadlock")
    void testConcurrentRegistrationsSameWorkerId() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-concurrent-node";
        int threadCount = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        List<HttpResponse<String>> responses = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            final String incarnationId = UUID.randomUUID().toString();
            executor.submit(() -> {
                try {
                    startLatch.await();
                    Map<String, Object> payload = Map.of(
                            "workerId", workerId,
                            "workerIncarnationId", incarnationId,
                            "hostname", "concurrent-host.local",
                            "os", "LINUX",
                            "architecture", "x86_64",
                            "cpuCores", 4,
                            "memoryMb", 8192,
                            "maxConcurrency", 2);
                    HttpRequest req = HttpRequest.newBuilder()
                            .uri(URI.create(baseUrl + "/api/v1/grid/workers/register"))
                            .header("Authorization", "Bearer " + BOOTSTRAP_TOKEN)
                            .header("Content-Type", "application/json")
                            .header("X-Worker-Id", workerId)
                            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                            .build();

                    HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                    responses.add(resp);
                } catch (Exception e) {
                    e.printStackTrace();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        assertThat(responses).hasSize(threadCount);
        for (HttpResponse<String> r : responses) {
            assertThat(r.statusCode()).isEqualTo(201);
        }
    }

    @Test
    @DisplayName("Concurrency: Concurrent heartbeats on same active incarnation succeed without corruption")
    void testConcurrentHeartbeatsSameIncarnation() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-heartbeat-race";
        String incarnationId = UUID.randomUUID().toString();

        // 1. Register worker
        Map<String, Object> regPayload = Map.of(
                "workerId", workerId,
                "workerIncarnationId", incarnationId,
                "hostname", "race-host.local",
                "os", "LINUX",
                "architecture", "x86_64",
                "cpuCores", 2,
                "memoryMb", 4096,
                "maxConcurrency", 2);
        HttpRequest regReq = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/register"))
                .header("Authorization", "Bearer " + BOOTSTRAP_TOKEN)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(regPayload)))
                .build();
        HttpResponse<String> regResp = httpClient.send(regReq, HttpResponse.BodyHandlers.ofString());
        assertThat(regResp.statusCode()).isEqualTo(201);
        Map<String, Object> regBody = objectMapper.readValue(regResp.body(), new TypeReference<>() {
        });
        String sessionToken = (String) regBody.get("sessionToken");

        // 2. Submit concurrent heartbeats
        int threadCount = 6;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    Map<String, Object> hbPayload = Map.of(
                            "workerIncarnationId", incarnationId,
                            "activeConcurrency", 1);
                    HttpRequest hbReq = HttpRequest.newBuilder()
                            .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                            .header("Authorization", "Bearer " + sessionToken)
                            .header("Content-Type", "application/json")
                            .header("X-Worker-Id", workerId)
                            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbPayload)))
                            .build();

                    HttpResponse<String> hbResp = httpClient.send(hbReq, HttpResponse.BodyHandlers.ofString());
                    if (hbResp.statusCode() == 200) {
                        successCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertThat(doneLatch.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        assertThat(successCount.get()).isEqualTo(threadCount);
    }
}
