package com.openautomate.localagent;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.model.ActionType;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.ExecutionTarget;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.UserEntity;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import com.sun.net.httpserver.HttpServer;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 7 Installed-Agent End-to-End Integration Test against a live Spring Boot
 * Control Plane on RANDOM_PORT and the packaged Local Agent binary (or standalone JAR).
 *
 * Covers:
 * - Unauthenticated download rejection + authenticated manifest/artifact download + SHA-256 verification
 * - Single-use pairing token creation + real agent pairing/registration/heartbeat
 * - Agent listing + rename
 * - Real Test Case execution on PERSONAL_AGENT with Playwright Chromium + artifact/step reporting
 * - Clean stop, restart/upgrade preserving credentials & lock file, new incarnation registration
 * - Revocation & rejection
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class LocalAgentRealBackendE2EIT {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("openautomate_phase7_e2e")
            .withUsername("openautomate")
            .withPassword("openautomate");

    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @BeforeAll
    static void requireDocker() {
        Assumptions.assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                "Docker daemon required for isolated PostgreSQL E2E test");
    }

    @AfterAll
    static void stopContainers() {
        if (REDIS.isRunning()) {
            REDIS.stop();
        }
        if (POSTGRES.isRunning()) {
            POSTGRES.stop();
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @TempDir
    Path tempDir;

    private static final Path DIST_DIR_PATH = resolveDistDir();

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        if (DockerClientFactory.instance().isDockerAvailable() && !POSTGRES.isRunning()) {
            POSTGRES.start();
            Flyway.configure()
                    .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                    .locations("classpath:db/migration")
                    .target("4")
                    .load()
                    .migrate();
            try (Connection conn = DriverManager.getConnection(
                    POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
                 Statement st = conn.createStatement()) {
                st.execute("""
                    CREATE INDEX IF NOT EXISTS idx_dispatch_queue_personal_poll
                        ON execution_dispatch_queue (target_scope, target_owner_user_id, target_worker_id, priority ASC, next_visible_at ASC)
                        WHERE status = 'QUEUED' AND target_scope = 'PERSONAL_AGENT'
                """);
                st.execute("""
                    CREATE INDEX IF NOT EXISTS idx_executions_target_owner
                        ON executions (execution_target, target_worker_id, start_time DESC)
                        WHERE execution_target IS NOT NULL
                """);
                st.execute("""
                    CREATE TABLE IF NOT EXISTS local_agent_error_reports (
                        id UUID PRIMARY KEY,
                        worker_id VARCHAR(128),
                        platform_os VARCHAR(64) NOT NULL,
                        os_version VARCHAR(128),
                        architecture VARCHAR(32),
                        app_version VARCHAR(64) NOT NULL,
                        agent_version VARCHAR(64),
                        action VARCHAR(128) NOT NULL,
                        server_url VARCHAR(512),
                        friendly_message TEXT NOT NULL,
                        raw_error TEXT NOT NULL,
                        user_note TEXT,
                        status VARCHAR(32) NOT NULL DEFAULT 'OPEN',
                        occurred_at TIMESTAMPTZ NOT NULL,
                        reported_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                        acknowledged_by VARCHAR(128),
                        resolved_at TIMESTAMPTZ
                    )
                """);
            } catch (Exception e) {
                throw new IllegalStateException("Failed to apply V5 indexes in test container", e);
            }
        }
        if (DockerClientFactory.instance().isDockerAvailable() && !REDIS.isRunning()) {
            REDIS.start();
        }
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("openautomate.redis.cache.host", REDIS::getHost);
        registry.add("openautomate.redis.cache.port", () -> String.valueOf(REDIS.getMappedPort(6379)));
        registry.add("openautomate.redis.cache.password", () -> "");
        registry.add("openautomate.redis.state.host", REDIS::getHost);
        registry.add("openautomate.redis.state.port", () -> String.valueOf(REDIS.getMappedPort(6379)));
        registry.add("openautomate.redis.state.password", () -> "");
        registry.add("spring.flyway.enabled", () -> "false");
        registry.add("openautomate.local-agent.dist-dir", () -> DIST_DIR_PATH.toAbsolutePath().toString());
    }

    @Test
    void fullInstalledAgentLifecycleAgainstRealBackend() throws Exception {
        String baseUrl = "http://localhost:" + port;
        String email = "phase7-e2e-" + UUID.randomUUID().toString().substring(0, 8) + "@openautomate.test";
        String rawPassword = "Phase7StrongPassword!123";

        // Seed active user
        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail(email);
        user.setFullName("Phase 7 E2E User");
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setStatus(UserStatus.ACTIVE);
        user.setPlatformRoles(Set.of());
        userRepository.save(user);

        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient http = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        // 1. Unauthenticated download manifest must be rejected
        HttpResponse<String> unauthManifest = http.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/downloads/local-agent/manifest")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(401, unauthManifest.statusCode(), "Unauthenticated download manifest must return 401");

        // 2. Authenticate human user session
        http.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/auth/me")).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        String loginJson = objectMapper.writeValueAsString(Map.of("email", email, "password", rawPassword));
        HttpResponse<String> loginResp = postJson(http, cookies, baseUrl + "/api/v1/auth/login", loginJson);
        assertEquals(200, loginResp.statusCode(), "Login failed: " + loginResp.body());

        // Create Project & Test Case via real HTTP APIs
        CreateProjectRequest projReq = new CreateProjectRequest();
        projReq.setName("Phase7E2E_" + UUID.randomUUID().toString().substring(0, 6));
        projReq.setDescription("Phase 7 Real Backend E2E Project");
        HttpResponse<String> projResp = postJson(http, cookies, baseUrl + "/api/v1/projects",
                objectMapper.writeValueAsString(projReq));
        assertEquals(201, projResp.statusCode(), "Create project failed: " + projResp.body());
        String projectId = objectMapper.readTree(projResp.body()).path("id").asText();
        assertFalse(projectId.isBlank());

        HttpServer localTargetServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localTargetServer.createContext("/", exchange -> {
            byte[] body = "<html><body><h1 id='title'>OpenAutomate Phase 7 E2E</h1></body></html>"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        localTargetServer.start();
        String targetUrl = "http://127.0.0.1:" + localTargetServer.getAddress().getPort() + "/";

        try {
        ActionNode openStep = new ActionNode(
                "step-1",
                "Open Inline Page",
                ActionType.OPEN_URL,
                null,
                Map.of("url", targetUrl));
        CreateTestCaseRequest tcReq = new CreateTestCaseRequest();
        tcReq.setName("Phase7_LocalAgent_Smoke");
        tcReq.setDescription("Verifies real installed Local Agent execution against real backend");
        tcReq.setNodes(List.of(openStep));
        HttpResponse<String> tcResp = postJson(http, cookies,
                baseUrl + "/api/v1/projects/" + projectId + "/test-cases",
                objectMapper.writeValueAsString(tcReq));
        assertEquals(201, tcResp.statusCode(), "Create test case failed: " + tcResp.body());
        String testCaseId = objectMapper.readTree(tcResp.body()).path("id").asText();
        assertFalse(testCaseId.isBlank());

        // 3. Verify authenticated manifest & artifact download + SHA-256 (if dist artifact exists)
        HttpResponse<String> manifestResp = http.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/downloads/local-agent/manifest")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, manifestResp.statusCode());
        JsonNode manifestJson = objectMapper.readTree(manifestResp.body());
        assertEquals("1.0.0", manifestJson.path("agentVersion").asText());
        assertEquals("1.0", manifestJson.path("protocolVersion").asText());

        if (Boolean.getBoolean("local-agent.e2e.require-dist")) {
            assertTrue(manifestJson.path("available").asBoolean(false),
                    "CI E2E gate requires published installer in dist-dir");
            assertTrue(manifestJson.path("artifacts").size() > 0);
        }
        if (manifestJson.path("available").asBoolean(false) && manifestJson.path("artifacts").size() > 0) {
            JsonNode firstArt = manifestJson.path("artifacts").get(0);
            String downloadUrl = firstArt.path("downloadUrl").asText();
            String expectedSha = firstArt.path("sha256").asText();
            HttpResponse<byte[]> dlResp = http.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + downloadUrl)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, dlResp.statusCode());
            assertEquals(expectedSha, sha256Hex(dlResp.body()), "Downloaded artifact SHA-256 must match manifest");
        }

        // Verify path traversal is rejected
        HttpResponse<String> traversalResp = http.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/downloads/local-agent/artifacts/..%2Fetc%2Fpasswd"))
                        .GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertTrue(traversalResp.statusCode() == 400 || traversalResp.statusCode() == 404,
                "Path traversal must be rejected (400 or 404), got " + traversalResp.statusCode());

        // 4. Generate single-use pairing token
        HttpResponse<String> pairTokResp = postJson(http, cookies, baseUrl + "/api/v1/local-agents/pairing-tokens", "{}");
        assertEquals(201, pairTokResp.statusCode(), "Pairing token creation failed: " + pairTokResp.body());
        String pairingToken = objectMapper.readTree(pairTokResp.body()).path("pairingCode").asText();
        assertFalse(pairingToken.isBlank());

        // 5. Launch real packaged Local Agent binary (or fallback JAR) to pair & run
        Path agentStateDir = tempDir.resolve("agent-state");
        Path agentStagingDir = tempDir.resolve("agent-staging");
        Path agentLog = tempDir.resolve("agent-run1.log");
        Process agentProc = startLocalAgentProcess(baseUrl, agentStateDir, agentStagingDir, agentLog,
                List.of("pair", "--pair-token=" + pairingToken, "--start"));

        String workerId;
        try {
            // Wait for agent to appear ONLINE in GET /api/v1/local-agents
            JsonNode pairedAgent = awaitAgentStatus(http, baseUrl, "ONLINE", 35);
            if (pairedAgent == null) {
                String logContent = Files.exists(agentLog) ? Files.readString(agentLog) : "<missing>";
                fail("Paired Local Agent did not become ONLINE within timeout. Agent log:\n" + logContent);
            }
            workerId = pairedAgent.path("workerId").asText();
            assertEquals("1.0.0", pairedAgent.path("agentVersion").asText());

            // 6. Rename agent
            String renameBody = objectMapper.writeValueAsString(Map.of("displayName", "Phase7 Verified Mac"));
            HttpResponse<String> renameResp = patchJson(http, cookies,
                    baseUrl + "/api/v1/local-agents/" + workerId, renameBody);
            assertEquals(200, renameResp.statusCode(), "Rename failed: " + renameResp.body());
            assertEquals("Phase7 Verified Mac", objectMapper.readTree(renameResp.body()).path("displayName").asText());

            // 7. Execute Test Case on PERSONAL_AGENT
            ExecutionRequest execReq = new ExecutionRequest();
            execReq.setExecutionTarget(ExecutionTarget.PERSONAL_AGENT);
            execReq.setBrowserEngine(BrowserEngine.CHROMIUM);
            execReq.setHeadless(true);

            HttpResponse<String> execResp = postJson(http, cookies,
                    baseUrl + "/api/v1/projects/" + projectId + "/test-cases/" + testCaseId + "/executions",
                    objectMapper.writeValueAsString(execReq));
            assertEquals(200, execResp.statusCode(), "Start execution failed: " + execResp.body());
            JsonNode execJson = objectMapper.readTree(execResp.body());
            String executionId = execJson.path("executionId").asText();
            assertEquals("PERSONAL_AGENT", execJson.path("executionTarget").asText());

            // Poll execution until terminal status
            JsonNode terminalExec = awaitExecutionTerminal(http, baseUrl, projectId, executionId, 60);
            if (terminalExec == null) {
                String logContent = Files.exists(agentLog) ? Files.readString(agentLog) : "<missing>";
                fail("Execution did not reach terminal state within timeout. Agent log:\n" + logContent);
            }
            assertEquals("PASSED", terminalExec.path("status").asText(),
                    "Expected PASSED execution, got: " + terminalExec.toPrettyString());
        } finally {
            stopProcessGracefully(agentProc);
        }

        // 8. Verify lock file and encrypted credentials survived shutdown, then restart agent without re-pairing
        assertTrue(Files.exists(agentStateDir.resolve("agent.lock")), "agent.lock must remain after shutdown");
        assertTrue(Files.exists(agentStateDir.resolve("agent-identity.json")), "agent-identity.json must survive shutdown");

        Path agentRestartLog = tempDir.resolve("agent-run2.log");
        Process restartedProc = startLocalAgentProcess(baseUrl, agentStateDir, agentStagingDir, agentRestartLog, List.of("start"));
        try {
            JsonNode onlineAgain = awaitAgentStatus(http, baseUrl, "ONLINE", 35);
            assertNotNull(onlineAgain, "Restarted Local Agent did not come back ONLINE using persisted credentials");
            assertEquals(workerId, onlineAgain.path("workerId").asText());
        } finally {
            stopProcessGracefully(restartedProc);
        }

        // 9. Revoke agent and verify it is removed from active owned agents list
        HttpResponse<String> revokeResp = delete(http, cookies, baseUrl + "/api/v1/local-agents/" + workerId);
        assertEquals(204, revokeResp.statusCode(), "Revocation failed: " + revokeResp.body());

        HttpResponse<String> listAfterRevoke = http.send(
                HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/local-agents")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, listAfterRevoke.statusCode());
        assertEquals(0, objectMapper.readTree(listAfterRevoke.body()).size(),
                "Revoked agent must be excluded from active local-agents list");
        } finally {
            localTargetServer.stop(0);
        }
    }

    private JsonNode awaitAgentStatus(HttpClient http, String baseUrl, String expectedStatus, int timeoutSeconds)
            throws Exception {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (System.currentTimeMillis() < deadline) {
            HttpResponse<String> resp = http.send(
                    HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/local-agents")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                JsonNode arr = objectMapper.readTree(resp.body());
                if (arr.isArray() && arr.size() > 0) {
                    JsonNode first = arr.get(0);
                    if (expectedStatus.equalsIgnoreCase(first.path("status").asText())) {
                        return first;
                    }
                }
            }
            Thread.sleep(500);
        }
        return null;
    }

    private JsonNode awaitExecutionTerminal(HttpClient http, String baseUrl, String projectId,
            String executionId, int timeoutSeconds) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (System.currentTimeMillis() < deadline) {
            HttpResponse<String> resp = http.send(
                    HttpRequest.newBuilder(URI.create(
                            baseUrl + "/api/v1/projects/" + projectId + "/executions/" + executionId))
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                JsonNode exec = objectMapper.readTree(resp.body());
                String st = exec.path("status").asText("");
                if ("PASSED".equals(st) || "FAILED".equals(st) || "ERROR".equals(st) || "CANCELLED".equals(st)) {
                    return exec;
                }
            }
            Thread.sleep(500);
        }
        return null;
    }

    private Process startLocalAgentProcess(String serverUrl, Path stateDir, Path stagingDir, Path logFile, List<String> subcommands)
            throws Exception {
        List<String> cmd = new ArrayList<>();
        Path macAppBin = Paths.get("..", "local-agent", "target", "packaging", "macos-app",
                "OpenAutomate Local Agent.app", "Contents", "MacOS", "OpenAutomate Local Agent").normalize();
        Path linuxInstalledBin = Paths.get("/opt/openautomate-local-agent/bin/openautomate-local-agent");
        Path localJar = Paths.get("..", "local-agent", "target", "openautomate-local-agent.jar").normalize();

        if (Files.isExecutable(macAppBin)) {
            cmd.add(macAppBin.toAbsolutePath().toString());
        } else if (Files.isExecutable(linuxInstalledBin)) {
            cmd.add(linuxInstalledBin.toAbsolutePath().toString());
        } else if (Files.isRegularFile(localJar)) {
            cmd.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
            cmd.add("-jar");
            cmd.add(localJar.toAbsolutePath().toString());
        } else {
            throw new IllegalStateException(
                    "No Local Agent runtime found (checked macOS .app, Linux /opt binary, and executable JAR)");
        }

        cmd.addAll(subcommands);
        cmd.add("--openautomate.local-agent.server-url=" + serverUrl);
        cmd.add("--openautomate.local-agent.state-directory=" + stateDir.toAbsolutePath());
        cmd.add("--openautomate.local-agent.staging-directory=" + stagingDir.toAbsolutePath());
        cmd.add("--openautomate.local-agent.credential-store-mode=ENCRYPTED_FILE");
        cmd.add("--openautomate.local-agent.encrypted-store-passphrase=phase7-e2e-passphrase");
        cmd.add("--openautomate.local-agent.headless=true");
        cmd.add("--openautomate.local-agent.poll-interval-ms=500");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        pb.redirectOutput(logFile.toFile());
        return pb.start();
    }

    private void stopProcessGracefully(Process proc) {
        if (proc == null || !proc.isAlive()) {
            return;
        }
        proc.destroy();
        try {
            if (!proc.waitFor(10, TimeUnit.SECONDS)) {
                proc.destroyForcibly();
                proc.waitFor(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            proc.destroyForcibly();
        }
    }

    private HttpResponse<String> postJson(HttpClient http, CookieManager cookies, String url, String json)
            throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        applyCsrf(b, cookies);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> patchJson(HttpClient http, CookieManager cookies, String url, String json)
            throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        applyCsrf(b, cookies);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> delete(HttpClient http, CookieManager cookies, String url) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).DELETE();
        applyCsrf(b, cookies);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void applyCsrf(HttpRequest.Builder b, CookieManager cookies) {
        for (HttpCookie c : cookies.getCookieStore().getCookies()) {
            if ("XSRF-TOKEN".equals(c.getName())) {
                b.header("X-XSRF-TOKEN", c.getValue());
                return;
            }
        }
    }

    private static String sha256Hex(byte[] data) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder(digest.length * 2);
        for (byte b : digest) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static Path resolveDistDir() {
        Path p = Paths.get("..", "local-agent", "dist").normalize();
        if (Files.isDirectory(p)) {
            return p;
        }
        return Paths.get("local-agent", "dist").normalize();
    }
}
