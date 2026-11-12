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
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Live End-to-End socket test validating the complete Milestone 11B Worker Registry
 * and bootstrap-to-session token transition against a running embedded Tomcat instance.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.grid.enabled=true",
        "openautomate.grid.bootstrap-token=owk_boot_e2e_secret_token_123",
        "openautomate.grid.session-token-ttl-seconds=30",
        "openautomate.grid.heartbeat-interval-seconds=5"
})
class GridWorkerRegistrationEndToEndIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private static final String BOOTSTRAP_TOKEN = "owk_boot_e2e_secret_token_123";

    @Test
    @DisplayName("End-to-End: Worker registration, capability reporting, session token acquisition, heartbeat, incarnation fencing, and deregistration")
    void testFullWorkerLifecycleE2E() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String workerId = "worker-e2e-node-01";
        String incarnation1 = UUID.randomUUID().toString();

        // ---------------------------------------------------------------------------------
        // 1. Worker Registration with Bootstrap Token
        // ---------------------------------------------------------------------------------
        Map<String, Object> regPayload1 = new java.util.HashMap<>();
        regPayload1.put("workerId", workerId);
        regPayload1.put("workerIncarnationId", incarnation1);
        regPayload1.put("hostname", "e2e-node-01.local");
        regPayload1.put("os", "LINUX");
        regPayload1.put("osVersion", "6.6.0");
        regPayload1.put("architecture", "x86_64");
        regPayload1.put("cpuCores", 4);
        regPayload1.put("memoryMb", 8192);
        regPayload1.put("maxConcurrency", 2);
        regPayload1.put("labels", List.of("us-east", "e2e-test"));
        regPayload1.put("capabilities", List.of(
                Map.of(
                        "browserEngine", "CHROMIUM",
                        "browserChannel", "chromium",
                        "browserVersion", "130.0.6723.58",
                        "playwrightRevision", "1140",
                        "supportsHeadless", true,
                        "supportsHeaded", false
                )
        ));

        HttpRequest regRequest1 = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/register"))
                .header("Authorization", "Bearer " + BOOTSTRAP_TOKEN)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(regPayload1)))
                .build();

        HttpResponse<String> regResponse1 = httpClient.send(regRequest1, HttpResponse.BodyHandlers.ofString());
        assertThat(regResponse1.statusCode()).isEqualTo(201);

        Map<String, Object> regBody1 = objectMapper.readValue(regResponse1.body(), new TypeReference<>() {});
        assertThat(regBody1.get("workerId")).isEqualTo(workerId);
        assertThat(regBody1.get("workerIncarnationId")).isEqualTo(incarnation1);
        assertThat(regBody1.get("status")).isEqualTo("REGISTERED");

        String sessionToken1 = (String) regBody1.get("sessionToken");
        assertThat(sessionToken1).isNotBlank().startsWith("owk_sess_");

        // ---------------------------------------------------------------------------------
        // 2. Periodic Heartbeat with Session Token
        // ---------------------------------------------------------------------------------
        Map<String, Object> hbPayload1 = Map.of(
                "workerIncarnationId", incarnation1,
                "activeConcurrency", 1
        );

        HttpRequest hbRequest1 = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken1)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbPayload1)))
                .build();

        HttpResponse<String> hbResponse1 = httpClient.send(hbRequest1, HttpResponse.BodyHandlers.ofString());
        assertThat(hbResponse1.statusCode()).isEqualTo(200);

        Map<String, Object> hbBody1 = objectMapper.readValue(hbResponse1.body(), new TypeReference<>() {});
        assertThat(hbBody1.get("workerId")).isEqualTo(workerId);
        assertThat(hbBody1.get("status")).isEqualTo("ONLINE");
        assertThat(hbBody1.get("drainRequested")).isEqualTo(false);

        // ---------------------------------------------------------------------------------
        // 3. Heartbeat with Invalid Session Token (Expect 401 Unauthorized)
        // ---------------------------------------------------------------------------------
        HttpRequest invalidTokenRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer owk_sess_bogus_token_invalid_hash")
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbPayload1)))
                .build();

        HttpResponse<String> invalidTokenResponse = httpClient.send(invalidTokenRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(invalidTokenResponse.statusCode()).isEqualTo(401);

        // ---------------------------------------------------------------------------------
        // 4. Heartbeat for Mismatched Worker ID in Path (Expect 403 Forbidden)
        // ---------------------------------------------------------------------------------
        HttpRequest mismatchedWorkerRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/worker-other-99/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken1)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbPayload1)))
                .build();

        HttpResponse<String> mismatchedWorkerResponse = httpClient.send(mismatchedWorkerRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(mismatchedWorkerResponse.statusCode()).isEqualTo(403);

        // ---------------------------------------------------------------------------------
        // 5. Worker Restart: Register Incarnation 2 (Should Fence Incarnation 1)
        // ---------------------------------------------------------------------------------
        String incarnation2 = UUID.randomUUID().toString();
        Map<String, Object> regPayload2 = Map.of(
                "workerId", workerId,
                "workerIncarnationId", incarnation2,
                "hostname", "e2e-node-01.local",
                "os", "LINUX",
                "architecture", "x86_64",
                "cpuCores", 4,
                "memoryMb", 8192,
                "maxConcurrency", 2
        );

        HttpRequest regRequest2 = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/register"))
                .header("Authorization", "Bearer " + BOOTSTRAP_TOKEN)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(regPayload2)))
                .build();

        HttpResponse<String> regResponse2 = httpClient.send(regRequest2, HttpResponse.BodyHandlers.ofString());
        assertThat(regResponse2.statusCode()).isEqualTo(201);

        Map<String, Object> regBody2 = objectMapper.readValue(regResponse2.body(), new TypeReference<>() {});
        String sessionToken2 = (String) regBody2.get("sessionToken");
        assertThat(sessionToken2).isNotBlank().isNotEqualTo(sessionToken1);

        // ---------------------------------------------------------------------------------
        // 6. Fenced Incarnation 1 Heartbeat Attempt (Expect 401 Unauthorized - invalidated)
        // ---------------------------------------------------------------------------------
        HttpRequest staleHbRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken1)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbPayload1)))
                .build();

        HttpResponse<String> staleHbResponse = httpClient.send(staleHbRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(staleHbResponse.statusCode()).isEqualTo(401);

        // ---------------------------------------------------------------------------------
        // 7. Active Incarnation 2 Heartbeat Succeeds
        // ---------------------------------------------------------------------------------
        Map<String, Object> hbPayload2 = Map.of(
                "workerIncarnationId", incarnation2,
                "activeConcurrency", 0
        );

        HttpRequest activeHbRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/heartbeat"))
                .header("Authorization", "Bearer " + sessionToken2)
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(hbPayload2)))
                .build();

        HttpResponse<String> activeHbResponse = httpClient.send(activeHbRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(activeHbResponse.statusCode()).isEqualTo(200);

        // ---------------------------------------------------------------------------------
        // 8. Graceful Deregistration of Incarnation 2
        // ---------------------------------------------------------------------------------
        HttpRequest deregRequest = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/v1/grid/workers/" + workerId + "/deregister"))
                .header("Authorization", "Bearer " + sessionToken2)
                .header("X-Worker-Id", workerId)
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> deregResponse = httpClient.send(deregRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(deregResponse.statusCode()).isEqualTo(200);

        // ---------------------------------------------------------------------------------
        // 9. Post-Deregistration Heartbeat Attempt (Expect 401 Unauthorized)
        // ---------------------------------------------------------------------------------
        HttpResponse<String> postDeregResponse = httpClient.send(activeHbRequest, HttpResponse.BodyHandlers.ofString());
        assertThat(postDeregResponse.statusCode()).isEqualTo(401);
    }
}

