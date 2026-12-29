package com.openautomate.localagent;

import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.localagent.config.AgentIdentityStore;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.execution.ActiveAssignmentContext;
import com.openautomate.localagent.execution.LocalExecutionRunner;
import com.openautomate.localagent.execution.ProcessTreeManager;
import com.openautomate.localagent.net.LocalAgentControlPlaneClient;
import com.openautomate.localagent.security.KeysetTrustValidator;
import com.openautomate.localagent.security.LocalAgentAuthSessionManager;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.WaitNode;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end Local Agent runtime tests against a real local HTTP server and real Playwright Chromium:
 * - Full execution lifecycle (/ack -> /start -> Playwright steps -> /progress -> /artifacts -> /complete)
 * - Transient 503 retry/recovery on /complete without re-running execution
 * - Mid-execution cancellation + browser/process-tree termination + /cancel-ack with X-Cancel-Ack-Token
 */
class LocalAgentPlaywrightIntegrationTest {

    @TempDir
    Path tempDir;

    private HttpServer server;
    private int port;
    private final List<String> recordedRequests = new CopyOnWriteArrayList<>();
    private final AtomicInteger completeAttempts = new AtomicInteger(0);
    private volatile boolean failCompleteWith503Twice = false;
    private volatile String lastCompleteStatus = null;
    private volatile String lastCancelAckHeader = null;
    private volatile Runnable onProgressCallback = null;

    @BeforeEach
    void setUp() throws IOException {
        recordedRequests.clear();
        completeAttempts.set(0);
        failCompleteWith503Twice = false;
        lastCompleteStatus = null;
        lastCancelAckHeader = null;

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        port = server.getAddress().getPort();

        server.createContext("/app", ex -> {
            String html = "<!doctype html><html><body>" +
                    "<input id='name' type='text'/>" +
                    "<button id='btn' onclick=\"document.getElementById('out').innerText='Hello ' + document.getElementById('name').value\">Go</button>" +
                    "<div id='out'></div>" +
                    "</body></html>";
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/html");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.createContext("/api/v1/local-agents/", ex -> {
            String path = ex.getRequestURI().getPath();
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            recordedRequests.add(ex.getRequestMethod() + " " + path);

            if (path.endsWith("/register")) {
                respondJson(ex, 200, "{\"workerId\":\"pa-e2e-1\",\"agentCredential\":\"oat_pa_e2e\"," +
                        "\"sessionToken\":\"owk_sess_e2e\",\"sessionExpiresInSeconds\":1800," +
                        "\"serverKeysetSequence\":1,\"serverMinKeysetSequence\":1}");
            } else if (path.endsWith("/auth/session")) {
                respondJson(ex, 200, "{\"sessionToken\":\"owk_sess_e2e\",\"sessionExpiresInSeconds\":1800}");
            } else if (path.endsWith("/ack")) {
                respondJson(ex, 200, "{\"acknowledged\":true}");
            } else if (path.endsWith("/start")) {
                respondJson(ex, 200, "{\"confirmed\":true}");
            } else if (path.endsWith("/progress")) {
                if (onProgressCallback != null) {
                    onProgressCallback.run();
                }
                respondJson(ex, 200, "{\"accepted\":true}");
            } else if (path.endsWith("/artifacts")) {
                respondJson(ex, 201, "{\"artifactId\":\"art-1\",\"idempotentRetry\":false,\"storedSizeBytes\":123}");
            } else if (path.endsWith("/complete")) {
                int attempt = completeAttempts.incrementAndGet();
                if (failCompleteWith503Twice && attempt <= 2) {
                    respondJson(ex, 503, "{\"error\":\"temporarily unavailable\"}");
                    return;
                }
                if (body.contains("\"PASSED\"")) {
                    lastCompleteStatus = "PASSED";
                } else if (body.contains("\"FAILED\"")) {
                    lastCompleteStatus = "FAILED";
                } else if (body.contains("\"ERROR\"")) {
                    lastCompleteStatus = "ERROR";
                }
                respondJson(ex, 200, "{\"acknowledged\":true}");
            } else if (path.endsWith("/cancel-ack")) {
                lastCancelAckHeader = ex.getRequestHeaders().getFirst("X-Cancel-Ack-Token");
                respondJson(ex, 200, "{\"acknowledged\":true,\"status\":\"CANCELLED\"}");
            } else {
                respondJson(ex, 200, "{}");
            }
        });

        server.start();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void executesRealPlaywrightTestCaseEndToEndAndRetriesTransientComplete503() {
        LocalExecutionRunner runner = createRunner();
        failCompleteWith503Twice = true;

        ExecutionAssignmentPackage pkg = buildSamplePackage("asgn-e2e-1", "exec-e2e-1",
                "http://127.0.0.1:" + port + "/app");
        ActiveAssignmentContext ctx = new ActiveAssignmentContext(
                "asgn-e2e-1", "exec-e2e-1", 2L, "cat_e2e_1", "aut_e2e_1");

        runner.executeAssignment(pkg, ctx);

        assertEquals("PASSED", lastCompleteStatus);
        assertEquals(3, completeAttempts.get(), "Transient 503 should retry without re-executing Playwright");
        assertTrue(recordedRequests.stream().anyMatch(r -> r.endsWith("/ack")));
        assertTrue(recordedRequests.stream().anyMatch(r -> r.endsWith("/start")));
        assertTrue(recordedRequests.stream().anyMatch(r -> r.endsWith("/progress")));
        assertTrue(recordedRequests.stream().anyMatch(r -> r.endsWith("/artifacts")));
        assertTrue(recordedRequests.stream().anyMatch(r -> r.endsWith("/complete")));
    }

    @Test
    void cancellationDuringPlaywrightExecutionTerminatesAndSendsCancelAckToken() {
        LocalExecutionRunner runner = createRunner();

        ExecutionAssignmentPackage pkg = buildWaitPackage("asgn-cancel-1", "exec-cancel-1",
                "http://127.0.0.1:" + port + "/app");
        ActiveAssignmentContext ctx = new ActiveAssignmentContext(
                "asgn-cancel-1", "exec-cancel-1", 2L, "cat_cancel_secret", "aut_cancel_1");

        onProgressCallback = ctx::requestCancellation;
        runner.executeAssignment(pkg, ctx);
        onProgressCallback = null;

        assertEquals("cat_cancel_secret", lastCancelAckHeader);
        assertTrue(recordedRequests.stream().anyMatch(r -> r.endsWith("/cancel-ack")));
        assertFalse(recordedRequests.stream().anyMatch(r -> r.endsWith("/complete")));
    }

    @Test
    void executesRealFirefoxTestWithArtifacts() {
        runBrowserSmoke("FIREFOX", "asgn-ff-1", "exec-ff-1");
    }

    @Test
    void executesRealWebKitTestWithArtifacts() {
        runBrowserSmoke("WEBKIT", "asgn-wk-1", "exec-wk-1");
    }

    @Test
    void reportsMissingBrowserErrorWhenNotProvisioned() {
        LocalAgentProperties props = new LocalAgentProperties();
        props.setServerUrl("http://127.0.0.1:" + port);
        props.setStateDirectory(tempDir.resolve("missing-browser-state").toString());
        props.setCredentialStoreMode("EPHEMERAL");
        props.setHeadless(true);
        props.setAutoInstallBrowsers(false);

        com.openautomate.localagent.execution.BrowserProvisioningService emptyProvisioning =
                new com.openautomate.localagent.execution.BrowserProvisioningService(props) {
                    @Override
                    public Path resolveBrowsersDirectory() {
                        return tempDir.resolve("no-browsers-here");
                    }
                };

        LocalExecutionRunner runner = createRunner(props, emptyProvisioning);
        ExecutionAssignmentPackage pkg = buildSamplePackage(
                "asgn-missing-1", "exec-missing-1", "http://127.0.0.1:" + port + "/app", "FIREFOX");
        ActiveAssignmentContext ctx = new ActiveAssignmentContext(
                "asgn-missing-1", "exec-missing-1", 2L, "cat_missing", "aut_missing");

        runner.executeAssignment(pkg, ctx);
        assertEquals("ERROR", lastCompleteStatus);
    }

    private void runBrowserSmoke(String engine, String assignmentId, String executionId) {
        LocalExecutionRunner runner = createRunner();
        ExecutionAssignmentPackage pkg = buildSamplePackage(
                assignmentId, executionId, "http://127.0.0.1:" + port + "/app", engine);
        pkg.getExecutionConfiguration().setScreenshotAfterStep(true);
        ActiveAssignmentContext ctx = new ActiveAssignmentContext(
                assignmentId, executionId, 2L, "cat_" + engine, "aut_" + engine);

        runner.executeAssignment(pkg, ctx);

        assertEquals("PASSED", lastCompleteStatus, "Expected PASSED for browser engine " + engine);
        assertTrue(recordedRequests.stream().anyMatch(r -> r.endsWith("/artifacts")));
        assertTrue(recordedRequests.stream().anyMatch(r -> r.endsWith("/complete")));
    }

    private LocalExecutionRunner createRunner() {
        LocalAgentProperties props = new LocalAgentProperties();
        props.setServerUrl("http://127.0.0.1:" + port);
        props.setStateDirectory(tempDir.toString());
        props.setCredentialStoreMode("EPHEMERAL");
        props.setHeadless(true);
        props.setMaxTransientRetries(3);
        return createRunner(props, null);
    }

    private LocalExecutionRunner createRunner(
            LocalAgentProperties props,
            com.openautomate.localagent.execution.BrowserProvisioningService customProvisioning) {

        ObjectMapper mapper = JsonMapper.builder()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false)
                .build();
        AgentIdentityStore identityStore = new AgentIdentityStore(props, mapper);
        LocalAgentControlPlaneClient client = new LocalAgentControlPlaneClient(props, mapper);
        LocalAgentAuthSessionManager authManager = new LocalAgentAuthSessionManager(
                props, identityStore, client, new KeysetTrustValidator());
        authManager.pairAndRegister("oap_e2e_pair");

        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        VariableInterpolator variableInterpolator = new VariableInterpolator();
        StepExecutor stepExecutor = new StepExecutor(
                locatorResolver,
                new NetworkSafetyValidator(true),
                new ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver),
                new AssertionActionHandler(locatorResolver),
                new AdvancedElementDispatcher(locatorResolver),
                new NetworkRouteStrategyHandler(),
                new BrowserPermissionStrategyHandler(variableInterpolator)
        );

        return new LocalExecutionRunner(
                props, client, authManager, new ProcessTreeManager(), stepExecutor, variableInterpolator,
                customProvisioning);
    }

    private ExecutionAssignmentPackage buildSamplePackage(String assignmentId, String executionId, String url) {
        return buildSamplePackage(assignmentId, executionId, url, "CHROMIUM");
    }

    private ExecutionAssignmentPackage buildSamplePackage(
            String assignmentId, String executionId, String url, String browserEngine) {
        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId(assignmentId);
        pkg.setExecutionId(executionId);
        pkg.setProjectId("proj-1");
        pkg.setClaimGeneration(2L);
        pkg.setArtifactUploadToken("aut_e2e_1");

        ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = new ExecutionAssignmentPackage.ExecutionConfigurationDto();
        cfg.setBrowserEngine(browserEngine);
        cfg.setHeadless(true);
        cfg.setTraceMode("ON");
        cfg.setTimeoutMs(10000);
        pkg.setExecutionConfiguration(cfg);

        pkg.setTestObjects(Map.of(
                "obj-input", obj("obj-input", "Name Input", "#name"),
                "obj-btn", obj("obj-btn", "Go Button", "#btn"),
                "obj-out", obj("obj-out", "Output", "#out")
        ));

        ActionNode n1 = new ActionNode("s1", "Open app", ActionType.OPEN_URL, null, Map.of("url", url));
        ActionNode n2 = new ActionNode("s2", "Type name", ActionType.SET_TEXT, "obj-input", Map.of("text", "OpenAutomate"));
        ActionNode n3 = new ActionNode("s3", "Click Go", ActionType.CLICK, "obj-btn", Map.of());
        ActionNode n4 = new ActionNode("s4", "Verify greeting", ActionType.WAIT_FOR_TEXT, "obj-out", Map.of("expected", "Hello OpenAutomate", "timeoutMs", 5000));

        ExecutionAssignmentPackage.TestCasePayloadDto tc = new ExecutionAssignmentPackage.TestCasePayloadDto();
        tc.setId("tc-1");
        tc.setName("E2E Local Agent Test");
        tc.setNodes(List.of(n1, n2, n3, n4));
        pkg.setTestCase(tc);
        return pkg;
    }

    private ExecutionAssignmentPackage buildWaitPackage(String assignmentId, String executionId, String url) {
        ExecutionAssignmentPackage pkg = buildSamplePackage(assignmentId, executionId, url);
        ActionNode n1 = new ActionNode("s1", "Open app", ActionType.OPEN_URL, null, Map.of("url", url));
        ActionNode n2 = new ActionNode("w1", "Wait for never-matching text", ActionType.WAIT_FOR_TEXT, "obj-out",
                Map.of("expected", "NEVER_MATCH_TEXT", "timeoutMs", 15000));
        pkg.getTestCase().setNodes(List.of(n1, n2));
        return pkg;
    }

    private ExecutionAssignmentPackage.TestObjectPayloadDto obj(String id, String name, String css) {
        ExecutionAssignmentPackage.TestObjectPayloadDto dto = new ExecutionAssignmentPackage.TestObjectPayloadDto();
        dto.setId(id);
        dto.setName(name);
        ExecutionAssignmentPackage.LocatorPayloadDto loc = new ExecutionAssignmentPackage.LocatorPayloadDto();
        loc.setStrategy(LocatorStrategy.CSS.name());
        loc.setValue(css);
        loc.setEnabled(true);
        dto.setLocators(List.of(loc));
        return dto;
    }

    private void respondJson(com.sun.net.httpserver.HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
