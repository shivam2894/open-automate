package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.browser.ConsoleMessageDto;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stage 10-H Cross-Browser Console Telemetry & Diagnostics Integration Suite.
 *
 * Verifies Playwright BrowserContext-level console telemetry collection,
 * uncaught JavaScript error capture, sensitive credential masking, and
 * execution step correlation across Chromium, Firefox, and WebKit browser engines:
 * - Scenario C1: Log / Info / Warn console message capture and secret masking
 * - Scenario C2: Uncaught page error and exception capture
 * - Scenario C5: Step index correlation and out-of-step null stepIndex
 */
class PlaywrightCrossBrowserTelemetryIntegrationTest {

    private static HttpServer server;
    private static int serverPort;
    private static Playwright playwright;
    private static Browser chromiumBrowser;
    private static Browser firefoxBrowser;
    private static Browser webkitBrowser;

    @BeforeAll
    static void setUpAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/telemetry", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Stage 10-H Cross-Browser Telemetry</title></head>
                    <body>
                        <h1>Console Telemetry Test Page</h1>
                        <button id="btn-log" onclick="console.log('Engine info message');">Log</button>
                        <button id="btn-warn" onclick="console.warn('Engine warning message');">Warn</button>
                        <button id="btn-secret" onclick="console.log('Authorization: Bearer mySecretToken12345');">Secret</button>
                        <button id="btn-error" onclick="triggerScriptError();">Error</button>
                        <script>
                            function triggerScriptError() {
                                nonExistentGlobalReference.invoke();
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

        server.start();
        serverPort = server.getAddress().getPort();

        playwright = Playwright.create();
        chromiumBrowser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        try {
            firefoxBrowser = playwright.firefox().launch(new BrowserType.LaunchOptions().setHeadless(true));
        } catch (Exception ex) {
            System.err.println("Firefox launch skipped in environment: " + ex.getMessage());
        }

        try {
            webkitBrowser = playwright.webkit().launch(new BrowserType.LaunchOptions().setHeadless(true));
        } catch (Exception ex) {
            System.err.println("WebKit launch skipped in environment: " + ex.getMessage());
        }
    }

    @AfterAll
    static void tearDownAll() {
        if (chromiumBrowser != null) chromiumBrowser.close();
        if (firefoxBrowser != null) firefoxBrowser.close();
        if (webkitBrowser != null) webkitBrowser.close();
        if (playwright != null) playwright.close();
        if (server != null) server.stop(0);
    }

    private String getBaseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    private void runConsoleCaptureAndMaskingTest(Browser browserInstance, String engineName) {
        Assumptions.assumeTrue(browserInstance != null, engineName + " browser is not available in environment");

        try (BrowserContext context = browserInstance.newContext()) {
            ConsoleMessageCollector collector = new ConsoleMessageCollector();
            collector.attachToContext(context);

            Page page = context.newPage();
            page.navigate(getBaseUrl() + "/telemetry");

            collector.setCurrentStepIndex(1);
            page.click("#btn-log");
            page.click("#btn-warn");
            page.click("#btn-secret");
            collector.setCurrentStepIndex(null);

            List<ConsoleMessageDto> messages = collector.getMessages();
            assertThat(messages).isNotEmpty();

            // Verify levels
            boolean hasLog = messages.stream().anyMatch(m -> "INFO".equalsIgnoreCase(m.getLevel()) || "LOG".equalsIgnoreCase(m.getLevel()));
            boolean hasWarn = messages.stream().anyMatch(m -> "WARN".equalsIgnoreCase(m.getLevel()) || "WARNING".equalsIgnoreCase(m.getLevel()));
            assertThat(hasLog).as("Expected INFO/LOG message in " + engineName).isTrue();
            assertThat(hasWarn).as("Expected WARN message in " + engineName).isTrue();

            // Verify masking: Bearer token replaced with [MASKED]
            ConsoleMessageDto secretMsg = messages.stream()
                    .filter(m -> m.getText().contains("Authorization:") || m.getText().contains("Bearer"))
                    .findFirst()
                    .orElse(null);
            assertThat(secretMsg).isNotNull();
            assertThat(secretMsg.getText()).contains("[MASKED]");
            assertThat(secretMsg.getText()).doesNotContain("mySecretToken12345");

            collector.detachFromContext(context);
        }
    }

    private void runUncaughtPageErrorTest(Browser browserInstance, String engineName) {
        Assumptions.assumeTrue(browserInstance != null, engineName + " browser is not available in environment");

        try (BrowserContext context = browserInstance.newContext()) {
            ConsoleMessageCollector collector = new ConsoleMessageCollector();
            collector.attachToContext(context);

            Page page = context.newPage();
            page.navigate(getBaseUrl() + "/telemetry");

            collector.setCurrentStepIndex(2);
            // Click button that throws unhandled exception
            page.click("#btn-error");
            collector.setCurrentStepIndex(null);

            List<ConsoleMessageDto> severeErrors = collector.getStepErrors(2);
            assertThat(severeErrors).isNotEmpty();
            ConsoleMessageDto error = severeErrors.get(0);
            assertThat(error.getLevel()).isEqualTo("ERROR");
            assertThat(error.getText()).containsAnyOf("nonExistentGlobalReference", "ReferenceError", "Can't find variable");
            assertThat(error.getStepIndex()).isEqualTo(2);

            collector.detachFromContext(context);
        }
    }

    private void runStepCorrelationTest(Browser browserInstance, String engineName) {
        Assumptions.assumeTrue(browserInstance != null, engineName + " browser is not available in environment");

        try (BrowserContext context = browserInstance.newContext()) {
            ConsoleMessageCollector collector = new ConsoleMessageCollector();
            collector.attachToContext(context);

            Page page = context.newPage();
            page.navigate(getBaseUrl() + "/telemetry");

            // Out-of-step event (stepIndex should be null)
            page.evaluate("() => console.log('Background initialization event');");

            // In-step event (stepIndex should be 5)
            collector.setCurrentStepIndex(5);
            page.evaluate("() => console.log('Step 5 operation event');");
            collector.setCurrentStepIndex(null);

            // Another out-of-step event (stepIndex should be null)
            page.evaluate("() => console.log('Post-execution background event');");

            List<ConsoleMessageDto> messages = collector.getMessages();
            assertThat(messages).hasSizeGreaterThanOrEqualTo(3);

            ConsoleMessageDto bgInit = messages.stream()
                    .filter(m -> m.getText().contains("Background initialization event"))
                    .findFirst()
                    .orElseThrow();
            assertThat(bgInit.getStepIndex()).isNull();

            ConsoleMessageDto step5 = messages.stream()
                    .filter(m -> m.getText().contains("Step 5 operation event"))
                    .findFirst()
                    .orElseThrow();
            assertThat(step5.getStepIndex()).isEqualTo(5);

            ConsoleMessageDto bgPost = messages.stream()
                    .filter(m -> m.getText().contains("Post-execution background event"))
                    .findFirst()
                    .orElseThrow();
            assertThat(bgPost.getStepIndex()).isNull();

            collector.detachFromContext(context);
        }
    }

    // =========================================================================
    // Category 1: Scenario C1 — Log / Info / Warn Console Capture & Masking
    // =========================================================================

    @Test
    @DisplayName("C1-Chromium: Log, info, warn console message capture with sensitive secret masking")
    void testChromium_consoleCaptureAndMasking() {
        runConsoleCaptureAndMaskingTest(chromiumBrowser, "Chromium");
    }

    @Test
    @DisplayName("C1-Firefox: Log, info, warn console message capture with sensitive secret masking")
    void testFirefox_consoleCaptureAndMasking() {
        runConsoleCaptureAndMaskingTest(firefoxBrowser, "Firefox");
    }

    @Test
    @DisplayName("C1-WebKit: Log, info, warn console message capture with sensitive secret masking")
    void testWebKit_consoleCaptureAndMasking() {
        runConsoleCaptureAndMaskingTest(webkitBrowser, "WebKit");
    }

    // =========================================================================
    // Category 2: Scenario C2 — Uncaught Page Error & Exception Capture
    // =========================================================================

    @Test
    @DisplayName("C2-Chromium: Uncaught JavaScript error and exception capture")
    void testChromium_uncaughtPageErrorCapture() {
        runUncaughtPageErrorTest(chromiumBrowser, "Chromium");
    }

    @Test
    @DisplayName("C2-Firefox: Uncaught JavaScript error and exception capture")
    void testFirefox_uncaughtPageErrorCapture() {
        runUncaughtPageErrorTest(firefoxBrowser, "Firefox");
    }

    @Test
    @DisplayName("C2-WebKit: Uncaught JavaScript error and exception capture")
    void testWebKit_uncaughtPageErrorCapture() {
        runUncaughtPageErrorTest(webkitBrowser, "WebKit");
    }

    // =========================================================================
    // Category 3: Scenario C5 — Step Index Correlation (Active vs Out-of-Step)
    // =========================================================================

    @Test
    @DisplayName("C5-Chromium: Step index correlation (active stepIndex vs out-of-step null)")
    void testChromium_stepIndexCorrelation() {
        runStepCorrelationTest(chromiumBrowser, "Chromium");
    }

    @Test
    @DisplayName("C5-Firefox: Step index correlation (active stepIndex vs out-of-step null)")
    void testFirefox_stepIndexCorrelation() {
        runStepCorrelationTest(firefoxBrowser, "Firefox");
    }

    @Test
    @DisplayName("C5-WebKit: Step index correlation (active stepIndex vs out-of-step null)")
    void testWebKit_stepIndexCorrelation() {
        runStepCorrelationTest(webkitBrowser, "WebKit");
    }
}
