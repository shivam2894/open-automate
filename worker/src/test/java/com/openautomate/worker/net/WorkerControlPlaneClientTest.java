package com.openautomate.worker.net;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.grid.ArtifactUploadResponseDto;
import com.openautomate.worker.config.WorkerProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerControlPlaneClientTest {

    private HttpServer server;
    private int port;
    private WorkerProperties properties;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();
        server.start();

        properties = new WorkerProperties();
        properties.setControlPlaneUrl("http://127.0.0.1:" + port);
        properties.setBootstrapToken("owk_boot_test_secret_token_1234");
        properties.setWorkerId("worker-test-instance");

        // Fast retries for unit tests
        properties.getRetry().setMaxAttempts(3);
        properties.getRetry().setInitialIntervalMs(5);
        properties.getRetry().setMaxIntervalMs(20);
        properties.getRetry().setJitterFactor(0.0);

        objectMapper = tools.jackson.databind.json.JsonMapper.builder()
                .configure(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .configure(tools.jackson.databind.DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false)
                .build();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Should validate handshake successfully and send required headers")
    void testSuccessfulHandshake() {
        AtomicReference<String> receivedAuth = new AtomicReference<>();
        AtomicReference<String> receivedUserAgent = new AtomicReference<>();
        AtomicReference<String> receivedWorkerId = new AtomicReference<>();

        server.createContext("/api/v1/grid/handshake", exchange -> {
            receivedAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            receivedUserAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            receivedWorkerId.set(exchange.getRequestHeaders().getFirst("X-Worker-Id"));

            String responseJson = "{\"status\":\"VALID\",\"workerId\":\"worker-test-instance\"," +
                    "\"role\":\"ROLE_GRID_WORKER\",\"controlPlaneVersion\":\"0.1.0-SNAPSHOT\"}";
            byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        HandshakeResult result = client.validateBootstrap();

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getStatus()).isEqualTo(HandshakeStatus.SUCCESS);
        assertThat(result.getControlPlaneVersion()).isEqualTo("0.1.0-SNAPSHOT");
        assertThat(result.getAuthenticatedWorkerId()).isEqualTo("worker-test-instance");
        assertThat(result.getLatencyMs()).isGreaterThanOrEqualTo(0);

        assertThat(receivedAuth.get()).isEqualTo("Bearer owk_boot_test_secret_token_1234");
        assertThat(receivedUserAgent.get()).isEqualTo("OpenAutomate-Worker/0.1.0");
        assertThat(receivedWorkerId.get()).isEqualTo("worker-test-instance");
    }

    @Test
    @DisplayName("Should fail fast on HTTP 401 Unauthorized without retrying")
    void testUnauthorizedFailsFastWithoutRetry() {
        AtomicInteger requestCount = new AtomicInteger(0);

        server.createContext("/api/v1/grid/handshake", exchange -> {
            requestCount.incrementAndGet();
            String error = "{\"error\":\"Unauthorized\",\"message\":\"Invalid bootstrap token\"}";
            byte[] bytes = error.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(401, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        HandshakeResult result = client.validateBootstrap();

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getStatus()).isEqualTo(HandshakeStatus.UNAUTHORIZED);
        assertThat(result.getHttpStatusCode()).isEqualTo(401);
        assertThat(requestCount.get()).isEqualTo(1); // Crucial: No retries on 401!
    }

    @Test
    @DisplayName("Should fail fast on HTTP 403 Forbidden without retrying")
    void testForbiddenFailsFastWithoutRetry() {
        AtomicInteger requestCount = new AtomicInteger(0);

        server.createContext("/api/v1/grid/handshake", exchange -> {
            requestCount.incrementAndGet();
            String error = "{\"error\":\"Forbidden\",\"message\":\"Grid subsystem disabled\"}";
            byte[] bytes = error.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(403, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        HandshakeResult result = client.validateBootstrap();

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getStatus()).isEqualTo(HandshakeStatus.FORBIDDEN);
        assertThat(result.getHttpStatusCode()).isEqualTo(403);
        assertThat(requestCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should fail fast on HTTP 404 Not Found without retrying")
    void testNotFoundFailsFastWithoutRetry() {
        AtomicInteger requestCount = new AtomicInteger(0);

        server.createContext("/api/v1/grid/handshake", exchange -> {
            requestCount.incrementAndGet();
            exchange.sendResponseHeaders(404, -1);
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        HandshakeResult result = client.validateBootstrap();

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getStatus()).isEqualTo(HandshakeStatus.NOT_FOUND);
        assertThat(result.getHttpStatusCode()).isEqualTo(404);
        assertThat(requestCount.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should retry transient HTTP 500 errors up to maxAttempts")
    void testTransientServerErrorRetriesAndFails() {
        AtomicInteger requestCount = new AtomicInteger(0);

        server.createContext("/api/v1/grid/handshake", exchange -> {
            requestCount.incrementAndGet();
            String error = "{\"error\":\"Internal Server Error\"}";
            byte[] bytes = error.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        HandshakeResult result = client.validateBootstrap();

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getStatus()).isEqualTo(HandshakeStatus.SERVER_ERROR);
        assertThat(result.getHttpStatusCode()).isEqualTo(500);
        assertThat(requestCount.get()).isEqualTo(3); // Exactly 3 attempts made
    }

    @Test
    @DisplayName("Should recover and succeed if transient error resolves on retry")
    void testTransientErrorFollowedBySuccess() {
        AtomicInteger requestCount = new AtomicInteger(0);

        server.createContext("/api/v1/grid/handshake", exchange -> {
            int count = requestCount.incrementAndGet();
            if (count == 1) {
                // First request fails with 503 Service Unavailable
                exchange.sendResponseHeaders(503, -1);
            } else {
                // Second request succeeds
                String responseJson = "{\"status\":\"VALID\",\"controlPlaneVersion\":\"0.1.0-SNAPSHOT\"}";
                byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        HandshakeResult result = client.validateBootstrap();

        assertThat(result.isSuccess()).isTrue();
        assertThat(result.getStatus()).isEqualTo(HandshakeStatus.SUCCESS);
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("Should return CONNECTION_FAILED when host/port is unreachable")
    void testConnectionRefused() {
        // Point to an unallocated port
        properties.setControlPlaneUrl("http://127.0.0.1:1");
        properties.getHttp().setConnectTimeoutSeconds(1);

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        HandshakeResult result = client.validateBootstrap();

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getStatus()).isEqualTo(HandshakeStatus.CONNECTION_FAILED);
    }

    @Test
    @DisplayName("Should fail fast with INVALID_CONFIG when bootstrap token is missing")
    void testMissingTokenFailsFast() {
        properties.setBootstrapToken(null);

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        HandshakeResult result = client.validateBootstrap();

        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getStatus()).isEqualTo(HandshakeStatus.INVALID_CONFIG);
        assertThat(result.getMessage()).contains("Bootstrap token is missing");
    }

    @Test
    @DisplayName("Should successfully stream artifact via multipart POST with required headers")
    void testUploadArtifact_Success() throws IOException {
        Path tempFile = Files.createTempFile("test-video-", ".webm");
        Files.write(tempFile, new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3});

        AtomicReference<String> receivedToken = new AtomicReference<>();
        AtomicReference<String> receivedWorkerId = new AtomicReference<>();
        AtomicReference<String> receivedContentType = new AtomicReference<>();

        server.createContext("/api/v1/grid/workers/worker-test-instance/assignments/assign-123/artifacts", exchange -> {
            try (java.io.InputStream is = exchange.getRequestBody()) {
                is.readAllBytes();
            }
            receivedToken.set(exchange.getRequestHeaders().getFirst("X-Artifact-Upload-Token"));
            receivedWorkerId.set(exchange.getRequestHeaders().getFirst("X-Worker-Id"));
            receivedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));

            String resp = "{\"artifactId\":\"art-001\",\"executionId\":\"exec-1\",\"assignmentId\":\"assign-123\"," +
                    "\"artifactType\":\"VIDEO\",\"filename\":\"video.webm\",\"storedSizeBytes\":4," +
                    "\"sha256Checksum\":\"dummy\",\"uploadStatus\":\"COMPLETED\",\"idempotentRetry\":false}";
            byte[] bytes = resp.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        ArtifactUploadResponseDto result = client.uploadArtifact(
                "assign-123", "aut_test_token_abc", "VIDEO", "video-key-1",
                "video.webm", "video/webm", tempFile, "dummy", null, 1, null);

        assertThat(result.getUploadStatus()).isEqualTo("COMPLETED");
        assertThat(result.getArtifactId()).isEqualTo("art-001");
        assertThat(result.getFilename()).isEqualTo("video.webm");
        assertThat(receivedToken.get()).isEqualTo("aut_test_token_abc");
        assertThat(receivedWorkerId.get()).isEqualTo("worker-test-instance");
        assertThat(receivedContentType.get()).contains("multipart/form-data");

        Files.deleteIfExists(tempFile);
    }

    @Test
    @DisplayName("Should retry transient HTTP 500 on artifact upload and succeed on retry")
    void testUploadArtifact_RetryOn500_ExponentialBackoff() throws IOException {
        Path tempFile = Files.createTempFile("test-trace-", ".zip");
        Files.write(tempFile, "dummy-trace-content".getBytes(StandardCharsets.UTF_8));

        AtomicInteger attempts = new AtomicInteger(0);

        server.createContext("/api/v1/grid/workers/worker-test-instance/assignments/assign-123/artifacts", exchange -> {
            try (java.io.InputStream is = exchange.getRequestBody()) {
                is.readAllBytes();
            }
            int count = attempts.incrementAndGet();
            if (count < 3) {
                byte[] err = "{\"error\":\"Internal Server Error\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(500, err.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(err);
                }
            } else {
                String resp = "{\"artifactId\":\"art-002\",\"uploadStatus\":\"COMPLETED\",\"storedSizeBytes\":100}";
                byte[] bytes = resp.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        ArtifactUploadResponseDto result = client.uploadArtifact(
                "assign-123", "aut_test_token", "TRACE", "trace-key",
                "trace.zip", "application/zip", tempFile, null, null, 1, null);

        assertThat(result.getUploadStatus()).isEqualTo("COMPLETED");
        assertThat(result.getArtifactId()).isEqualTo("art-002");
        assertThat(attempts.get()).isEqualTo(3);

        Files.deleteIfExists(tempFile);
    }

    @Test
    @DisplayName("Should fail fast on HTTP 409 Conflict (fenced) without retrying")
    void testUploadArtifact_FailsFastOn409Conflict_Fenced() throws IOException {
        Path tempFile = Files.createTempFile("test-video-", ".webm");
        Files.write(tempFile, new byte[]{0x01, 0x02});

        AtomicInteger attempts = new AtomicInteger(0);

        server.createContext("/api/v1/grid/workers/worker-test-instance/assignments/assign-123/artifacts", exchange -> {
            try (java.io.InputStream is = exchange.getRequestBody()) {
                is.readAllBytes();
            }
            attempts.incrementAndGet();
            String err = "{\"message\":\"Worker claim generation 2 is fenced by current generation 3\"}";
            byte[] bytes = err.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(409, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        ArtifactUploadResponseDto result = client.uploadArtifact(
                "assign-123", "aut_test_token", "VIDEO", "video-key",
                "video.webm", "video/webm", tempFile, null, null, 1, null);

        assertThat(result.getUploadStatus()).isEqualTo("FAILED");
        assertThat(result.getMessage()).contains("409");
        assertThat(result.getMessage()).contains("fenced");
        assertThat(attempts.get()).isEqualTo(1); // Zero retries on 409!

        Files.deleteIfExists(tempFile);
    }

    @Test
    @DisplayName("Should fail fast on HTTP 403 Forbidden without retrying")
    void testUploadArtifact_FailsFastOn403Forbidden() throws IOException {
        Path tempFile = Files.createTempFile("test-log-", ".json");
        Files.write(tempFile, "[]".getBytes(StandardCharsets.UTF_8));

        AtomicInteger attempts = new AtomicInteger(0);

        server.createContext("/api/v1/grid/workers/worker-test-instance/assignments/assign-123/artifacts", exchange -> {
            try (java.io.InputStream is = exchange.getRequestBody()) {
                is.readAllBytes();
            }
            attempts.incrementAndGet();
            String err = "{\"message\":\"Artifact upload token expired\"}";
            byte[] bytes = err.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(403, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        ArtifactUploadResponseDto result = client.uploadArtifact(
                "assign-123", "aut_expired", "CONSOLE_LOG", "log-key",
                "console-logs.json", "application/json", tempFile, null, null, 1, null);

        assertThat(result.getUploadStatus()).isEqualTo("FAILED");
        assertThat(result.getMessage()).contains("403");
        assertThat(attempts.get()).isEqualTo(1);

        Files.deleteIfExists(tempFile);
    }

    @Test
    @DisplayName("Should fail fast on HTTP 422 Checksum Mismatch without retrying")
    void testUploadArtifact_FailsFastOn422ChecksumMismatch() throws IOException {
        Path tempFile = Files.createTempFile("test-log-", ".json");
        Files.write(tempFile, "[]".getBytes(StandardCharsets.UTF_8));

        AtomicInteger attempts = new AtomicInteger(0);

        server.createContext("/api/v1/grid/workers/worker-test-instance/assignments/assign-123/artifacts", exchange -> {
            try (java.io.InputStream is = exchange.getRequestBody()) {
                is.readAllBytes();
            }
            attempts.incrementAndGet();
            byte[] err = "{\"message\":\"SHA-256 checksum mismatch\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(422, err.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(err);
            }
        });

        WorkerControlPlaneClient client = new WorkerControlPlaneClient(properties, objectMapper);
        ArtifactUploadResponseDto result = client.uploadArtifact(
                "assign-123", "aut_token", "CONSOLE_LOG", "log-key",
                "console-logs.json", "application/json", tempFile, "bad_hash", null, 1, null);

        assertThat(result.getUploadStatus()).isEqualTo("FAILED");
        assertThat(result.getMessage()).contains("422");
        assertThat(attempts.get()).isEqualTo(1);

        Files.deleteIfExists(tempFile);
    }
}

