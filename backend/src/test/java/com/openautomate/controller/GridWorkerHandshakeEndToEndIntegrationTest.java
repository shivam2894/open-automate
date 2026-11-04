package com.openautomate.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.config.OpenAutomateProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end network test verifying Phase 11A bootstrap handshake against a live running Control Plane server.
 * Uses real TCP sockets, HTTP networking, Spring Security filter chains, and JSON serialization.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GridWorkerHandshakeEndToEndIntegrationTest {

    private static final String VALID_BOOTSTRAP_TOKEN = "owk_boot_live_key12345_secret9876543210abcdefghijklmnop";
    private static final String USER_AGENT = "OpenAutomate-Worker/0.1.0";

    @LocalServerPort
    private int port;

    @Autowired
    private OpenAutomateProperties properties;

    private HttpClient httpClient;
    private ObjectMapper objectMapper;
    private String baseGridUrl;

    @BeforeEach
    void setUp() {
        properties.getGrid().setEnabled(true);
        properties.getGrid().setBootstrapToken(VALID_BOOTSTRAP_TOKEN);

        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        this.objectMapper = new ObjectMapper();
        this.baseGridUrl = "http://127.0.0.1:" + port + "/api/v1/grid";
    }

    @AfterEach
    void tearDown() {
        properties.getGrid().setEnabled(true);
    }

    @Test
    @DisplayName("E2E Live Handshake: 200 OK with valid bootstrap token and worker identification")
    void testLiveHandshakeSuccess() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseGridUrl + "/handshake"))
                .header("Authorization", "Bearer " + VALID_BOOTSTRAP_TOKEN)
                .header("X-Worker-Id", "worker-e2e-node-01")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type")).isPresent();
        assertThat(response.headers().firstValue("Content-Type").get()).contains("application/json");

        JsonNode json = objectMapper.readTree(response.body());
        assertThat(json.get("status").asText()).isEqualTo("VALID");
        assertThat(json.get("workerId").asText()).isEqualTo("worker-e2e-node-01");
        assertThat(json.get("role").asText()).isEqualTo("ROLE_GRID_WORKER");
        assertThat(json.get("controlPlaneVersion").asText()).isEqualTo("0.1.0-SNAPSHOT");
        assertThat(json.get("timestamp")).isNotNull();
    }

    @Test
    @DisplayName("E2E Live Handshake: POST /workers/validate-bootstrap succeeds with 200 OK")
    void testLiveValidateBootstrapEndpointSuccess() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseGridUrl + "/workers/validate-bootstrap"))
                .header("Authorization", "Bearer " + VALID_BOOTSTRAP_TOKEN)
                .header("X-Worker-Id", "worker-e2e-node-02")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode json = objectMapper.readTree(response.body());
        assertThat(json.get("status").asText()).isEqualTo("VALID");
        assertThat(json.get("workerId").asText()).isEqualTo("worker-e2e-node-02");
    }

    @Test
    @DisplayName("E2E Live Handshake: 401 Unauthorized when invalid bootstrap token is presented")
    void testLiveHandshakeInvalidTokenRejection() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseGridUrl + "/handshake"))
                .header("Authorization", "Bearer owk_boot_wrong_secret_token_12345")
                .header("X-Worker-Id", "worker-unauthorized")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("WWW-Authenticate")).isPresent();
        JsonNode json = objectMapper.readTree(response.body());
        assertThat(json.get("status").asInt()).isEqualTo(401);
        assertThat(json.get("error").asText()).isEqualTo("Unauthorized");
        assertThat(json.get("message").asText()).contains("Worker bootstrap token verification failed");
    }

    @Test
    @DisplayName("E2E Live Handshake: 401 Unauthorized when Authorization header is omitted")
    void testLiveHandshakeMissingAuthorizationHeader() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseGridUrl + "/handshake"))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(401);
        JsonNode json = objectMapper.readTree(response.body());
        assertThat(json.get("status").asInt()).isEqualTo(401);
        assertThat(json.get("error").asText()).isEqualTo("Unauthorized");
        assertThat(json.get("message").asText()).contains("Missing Authorization header");
    }

    @Test
    @DisplayName("E2E Live Handshake: 403 Forbidden when grid subsystem is disabled on Control Plane")
    void testLiveHandshakeGridDisabled() throws Exception {
        properties.getGrid().setEnabled(false);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseGridUrl + "/handshake"))
                .header("Authorization", "Bearer " + VALID_BOOTSTRAP_TOKEN)
                .header("X-Worker-Id", "worker-e2e-node-01")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(403);
        JsonNode json = objectMapper.readTree(response.body());
        assertThat(json.get("status").asInt()).isEqualTo(403);
        assertThat(json.get("error").asText()).isEqualTo("Forbidden");
        assertThat(json.get("message").asText()).contains("Distributed Grid subsystem is disabled");
    }
}

