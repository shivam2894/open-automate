package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.browser.ConsoleMessageDto;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Live Playwright browser integration test suite for Stage 10-D:
 * Console Message & JavaScript Error Telemetry Capture.
 *
 * Verifies:
 * - Scenario C1: Log / Info / Warn console message capture.
 * - Scenario C2: Uncaught JavaScript error and exception capture.
 * - Scenario C5: Execution step index correlation and out-of-step null stepIndex.
 * - Multi-page and popup window console telemetry capture.
 * - In-flight live secret masking ([MASKED]).
 * - Immediate step error diagnostic attachment to StepExecutionResult.getConsoleErrors().
 * - Artifact generation: console-logs.json (CONSOLE_LOG artifact).
 */
class PlaywrightConsoleTelemetryIntegrationTest {

    private static Playwright playwright;
    private static Browser chromiumBrowser;
    private static HttpServer server;
    private static int serverPort;

    private StepExecutor stepExecutor;
    private VariableInterpolator variableInterpolator;
    private NetworkRouteStrategyHandler routeHandler;
    private BrowserPermissionStrategyHandler permissionHandler;

    @BeforeAll
    static void setUpAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/telemetry", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Telemetry Test Page</title></head>
                    <body>
                        <h1>Console Telemetry Test</h1>
                        <button id="btn-log" onclick="console.log('User clicked log button');">Log</button>
                        <button id="btn-warn" onclick="console.warn('Potential performance bottleneck detected');">Warn</button>
                        <button id="btn-error" onclick="triggerUncaughtError();">Throw Error</button>
                        <button id="btn-console-error" onclick="console.error('Diagnostic error from button');">Console Error</button>
                        <button id="btn-secret" onclick="logSecretData();">Log Secret</button>
                        <button id="btn-popup" onclick="openPopup();">Open Popup</button>

                        <script>
                            function triggerUncaughtError() {
                                nullPointerReference.nonExistentMethod();
                            }
                            function logSecretData() {
                                console.log('Authorization header: Bearer mySecretJwtToken123456');
                                console.warn('Failed API call: https://example.com/api?user=alice&password=SuperSecretPass!&token=tok_998877');
                            }
                            function openPopup() {
                                const popup = window.open('/popup', '_blank');
                            }
                        </script>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.createContext("/popup", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Popup Page</title></head>
                    <body>
                        <h1>Popup Window</h1>
                        <script>
                            console.info('Popup window initialized successfully');
                            console.error('Popup background sync failed');
                        </script>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        server.start();
        serverPort = server.getAddress().getPort();

        playwright = Playwright.create();
        chromiumBrowser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void tearDownAll() {
        if (chromiumBrowser != null) chromiumBrowser.close();
        if (playwright != null) playwright.close();
        if (server != null) server.stop(0);
    }

    @BeforeEach
    void setUp() {
        variableInterpolator = new VariableInterpolator();
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator safetyValidator = new NetworkSafetyValidator(true);
        routeHandler = new NetworkRouteStrategyHandler(safetyValidator, variableInterpolator);
        permissionHandler = new BrowserPermissionStrategyHandler(variableInterpolator);

        stepExecutor = new StepExecutor(
                locatorResolver,
                safetyValidator,
                new ProjectResourcePathValidator(),
                null,
                new com.openautomate.service.execution.wait.WaitActionHandler(new com.openautomate.service.execution.wait.WaitConditionEvaluator(), locatorResolver),
                new com.openautomate.service.execution.assertion.AssertionActionHandler(locatorResolver),
                new AdvancedElementDispatcher(locatorResolver),
                routeHandler,
                permissionHandler
        );
    }

    private String getBaseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    // =========================================================================
    // Scenario C1: Log / Info / Warn Console Message Capture
    // =========================================================================

    @Test
    @DisplayName("C1: Captures console.log, console.warn, and console.info messages with canonical levels")
    void testConsoleMessageCapture_levels() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                ConsoleMessageCollector collector = sessionContext.getConsoleMessageCollector();

                page.navigate(getBaseUrl() + "/telemetry");

                // Execute in browser
                page.evaluate("() => console.log('Standard log message')");
                page.evaluate("() => console.warn('Warning log message')");
                page.evaluate("() => console.info('Informational log message')");

                List<ConsoleMessageDto> messages = collector.getMessages();
                List<String> texts = messages.stream().map(ConsoleMessageDto::getText).toList();

                assertThat(texts).contains("Standard log message", "Warning log message", "Informational log message");

                ConsoleMessageDto logMsg = messages.stream().filter(m -> m.getText().equals("Standard log message")).findFirst().orElseThrow();
                assertThat(logMsg.getLevel()).isEqualTo("INFO");

                ConsoleMessageDto warnMsg = messages.stream().filter(m -> m.getText().equals("Warning log message")).findFirst().orElseThrow();
                assertThat(warnMsg.getLevel()).isEqualTo("WARN");

                ConsoleMessageDto infoMsg = messages.stream().filter(m -> m.getText().equals("Informational log message")).findFirst().orElseThrow();
                assertThat(infoMsg.getLevel()).isEqualTo("INFO");
            }
        }
    }

    // =========================================================================
    // Scenario C2: Uncaught JavaScript Error Capture
    // =========================================================================

    @Test
    @DisplayName("C2: Captures uncaught JavaScript page errors with canonical level ERROR")
    void testUncaughtJavaScriptErrorCapture() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                ConsoleMessageCollector collector = sessionContext.getConsoleMessageCollector();

                page.navigate(getBaseUrl() + "/telemetry");

                // Trigger uncaught error on page via async button click
                page.click("#btn-error");
                page.waitForTimeout(300);

                List<ConsoleMessageDto> messages = collector.getMessages();
                List<ConsoleMessageDto> errors = messages.stream()
                        .filter(m -> "ERROR".equalsIgnoreCase(m.getLevel()))
                        .toList();

                assertThat(errors).isNotEmpty();
                ConsoleMessageDto uncaught = errors.get(0);
                assertThat(uncaught.getLevel()).isEqualTo("ERROR");
                assertThat(uncaught.getText()).contains("nullPointerReference is not defined");
            }
        }
    }

    // =========================================================================
    // Scenario C5: Step Correlation & Out-of-Step Null StepIndex
    // =========================================================================

    @Test
    @DisplayName("C5: Correlates stepIndex during executeStep and uses stepIndex = null outside steps")
    void testStepCorrelation_lifecycle() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                ConsoleMessageCollector collector = sessionContext.getConsoleMessageCollector();

                TestObjectResolver objectResolver = id -> {
                    com.openautomate.model.TestObject obj = new com.openautomate.model.TestObject();
                    obj.setId(id);
                    obj.setName(id);
                    obj.setLocators(List.of(new com.openautomate.model.TestObjectLocator(null, com.openautomate.model.LocatorStrategy.CSS, id, 1, true, false)));
                    return obj;
                };

                // 1. Initial out-of-step event (navigation before step 1)
                page.navigate(getBaseUrl() + "/telemetry");
                page.evaluate("() => console.log('Pre-step log')");

                // 2. Step 1 execution (clicks #btn-log during step 1)
                TestStep step1 = new TestStep("s1", "Step 1 Action", ActionType.CLICK, "#btn-log", Collections.emptyMap());
                StepExecutionResult result1 = stepExecutor.executeStep(sessionContext, "proj1", step1, 1, 5000, objectResolver, null);
                assertThat(result1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                // 3. Step 2 execution (clicks #btn-warn during step 2)
                TestStep step2 = new TestStep("s2", "Step 2 Action", ActionType.CLICK, "#btn-warn", Collections.emptyMap());
                StepExecutionResult result2 = stepExecutor.executeStep(sessionContext, "proj1", step2, 2, 5000, objectResolver, null);
                assertThat(result2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

                // 4. Step 3 execution (triggers error during step 3 to verify diagnostic attachment)
                TestStep step3 = new TestStep("s3", "Step 3 Action", ActionType.CLICK, "#btn-console-error", Collections.emptyMap());
                StepExecutionResult result3 = stepExecutor.executeStep(sessionContext, "proj1", step3, 3, 5000, objectResolver, null);
                assertThat(result3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
                assertThat(result3.getConsoleErrors()).isNotEmpty();
                assertThat(result3.getConsoleErrors().get(0)).contains("Diagnostic error from button");

                // 5. Post-execution out-of-step event
                page.evaluate("() => console.log('Post-execution log')");

                List<ConsoleMessageDto> messages = collector.getMessages();

                ConsoleMessageDto preStep = messages.stream().filter(m -> m.getText().equals("Pre-step log")).findFirst().orElseThrow();
                assertThat(preStep.getStepIndex()).isNull();

                ConsoleMessageDto step1Msg = messages.stream().filter(m -> m.getText().equals("User clicked log button")).findFirst().orElseThrow();
                assertThat(step1Msg.getStepIndex()).isEqualTo(1);

                ConsoleMessageDto step2Msg = messages.stream().filter(m -> m.getText().equals("Potential performance bottleneck detected")).findFirst().orElseThrow();
                assertThat(step2Msg.getStepIndex()).isEqualTo(2);

                ConsoleMessageDto step3Msg = messages.stream().filter(m -> "ERROR".equalsIgnoreCase(m.getLevel()) && m.getText().contains("Diagnostic error from button")).findFirst().orElseThrow();
                assertThat(step3Msg.getStepIndex()).isEqualTo(3);

                ConsoleMessageDto postStep = messages.stream().filter(m -> m.getText().equals("Post-execution log")).findFirst().orElseThrow();
                assertThat(postStep.getStepIndex()).isNull();
            }
        }
    }

    // =========================================================================
    // Multi-Page & Popup Telemetry Capture
    // =========================================================================

    @Test
    @DisplayName("Captures console messages and errors emitted by dynamically opened popup tabs")
    void testPopupTelemetryCapture() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                ConsoleMessageCollector collector = sessionContext.getConsoleMessageCollector();

                page.navigate(getBaseUrl() + "/telemetry");

                // Open popup page
                Page popup = context.waitForPage(() -> {
                    page.evaluate("() => window.open('/popup', '_blank')");
                });
                popup.waitForLoadState();
                page.waitForTimeout(300);

                List<ConsoleMessageDto> messages = collector.getMessages();
                List<String> texts = messages.stream().map(ConsoleMessageDto::getText).toList();

                assertThat(texts).contains("Popup window initialized successfully");
                assertThat(texts).contains("Popup background sync failed");

                ConsoleMessageDto popupError = messages.stream()
                        .filter(m -> m.getText().equals("Popup background sync failed"))
                        .findFirst()
                        .orElseThrow();
                assertThat(popupError.getLevel()).isEqualTo("ERROR");

                popup.close();
            }
        }
    }

    // =========================================================================
    // Scenario C4: Live Secret Redaction
    // =========================================================================

    @Test
    @DisplayName("C4: Redacts secrets (Bearer tokens, credentials, query parameters) emitted in live console")
    void testLiveSecretRedaction() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page)) {
                ConsoleMessageCollector collector = sessionContext.getConsoleMessageCollector();

                page.navigate(getBaseUrl() + "/telemetry");
                page.evaluate("() => logSecretData()");

                List<ConsoleMessageDto> messages = collector.getMessages();
                List<String> texts = messages.stream().map(ConsoleMessageDto::getText).toList();

                assertThat(texts).anyMatch(t -> t.contains("Bearer [MASKED]"));
                assertThat(texts).anyMatch(t -> t.contains("password=[MASKED]") && t.contains("token=[MASKED]"));

                // Prove no raw secrets leaked
                for (ConsoleMessageDto msg : messages) {
                    assertThat(msg.getText()).doesNotContain("mySecretJwtToken123456");
                    assertThat(msg.getText()).doesNotContain("SuperSecretPass!");
                    assertThat(msg.getText()).doesNotContain("tok_998877");
                }
            }
        }
    }

    // =========================================================================
    // Scenario C6: JSON Artifact Generation (console-logs.json)
    // =========================================================================

    @Test
    @DisplayName("C6: Serializes captured telemetry into console-logs.json artifact on session completion")
    void testConsoleLogsArtifactGeneration(@TempDir Path tempArtifactDir) throws IOException {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            try (BrowserSessionContext sessionContext = new BrowserSessionContext(context, page, tempArtifactDir)) {
                page.navigate(getBaseUrl() + "/telemetry");
                page.evaluate("() => console.info('Application bootstrap complete')");
                page.evaluate("() => console.warn('Cache hit ratio low')");

                Path artifactPath = sessionContext.saveConsoleLogArtifact(tempArtifactDir);

                assertThat(Files.exists(artifactPath)).isTrue();
                assertThat(artifactPath.getFileName().toString()).isEqualTo("console-logs.json");

                String jsonContent = Files.readString(artifactPath);
                assertThat(jsonContent).contains("Application bootstrap complete");
                assertThat(jsonContent).contains("Cache hit ratio low");

                ObjectMapper mapper = new ObjectMapper();
                List<?> parsed = mapper.readValue(jsonContent, List.class);
                assertThat(parsed).hasSizeGreaterThanOrEqualTo(2);
            }
        }
    }
}
