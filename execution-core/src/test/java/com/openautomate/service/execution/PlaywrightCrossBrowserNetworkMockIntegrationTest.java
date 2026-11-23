package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Stage 10-H Cross-Browser Network Mocking Integration Suite.
 *
 * Verifies Playwright BrowserContext-level network routing and static response
 * mocking across Chromium, Firefox, and WebKit browser engines:
 * - Scenario N1: Static JSON mock response fulfillment (200 OK)
 * - Scenario N3: HTTP method filtering and custom response headers
 * - Scenario N7/N8: Deterministic unrouting of mock handlers
 */
class PlaywrightCrossBrowserNetworkMockIntegrationTest {

    private static HttpServer localServer;
    private static int serverPort;
    private static Playwright playwright;
    private static Browser chromiumBrowser;
    private static Browser firefoxBrowser;
    private static Browser webkitBrowser;

    private StepExecutor stepExecutor;
    private VariableInterpolator interpolator;
    private NetworkSafetyValidator safetyValidator;

    @BeforeAll
    static void setUpAll() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverPort = localServer.getAddress().getPort();

        localServer.createContext("/page", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Stage 10-H Cross-Browser Mock Page</title></head>
                    <body>
                        <h1>Cross-Browser Network Mocking</h1>
                        <script>
                            window.lastApiResult = null;
                            async function callApi(url, method, headers, body) {
                                try {
                                    const opts = {
                                        method: method || 'GET',
                                        headers: headers || {}
                                    };
                                    if (body && (method === 'POST' || method === 'PUT' || method === 'PATCH')) {
                                        opts.body = body;
                                    }
                                    const res = await fetch(url, opts);
                                    const text = await res.text();
                                    const headerObj = {};
                                    res.headers.forEach((v, k) => headerObj[k.toLowerCase()] = v);
                                    window.lastApiResult = {
                                        status: res.status,
                                        headers: headerObj,
                                        body: text,
                                        ok: res.ok
                                    };
                                } catch (e) {
                                    window.lastApiResult = {
                                        status: -1,
                                        error: e.toString()
                                    };
                                }
                            }
                        </script>
                    </body>
                    </html>
                    """;
            byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localServer.createContext("/api/real-data", exchange -> {
            String json = "{\"source\": \"real-server\"}";
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localServer.start();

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
        if (localServer != null) localServer.stop(0);
    }

    @BeforeEach
    void setUp() {
        interpolator = new VariableInterpolator();
        safetyValidator = new NetworkSafetyValidator(true);
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        NetworkRouteStrategyHandler routeHandler = new NetworkRouteStrategyHandler(safetyValidator, interpolator);
        BrowserPermissionStrategyHandler permissionHandler = new BrowserPermissionStrategyHandler(interpolator);

        stepExecutor = new StepExecutor(
                locatorResolver,
                safetyValidator,
                new ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver),
                new AssertionActionHandler(locatorResolver),
                new AdvancedElementDispatcher(locatorResolver),
                routeHandler,
                permissionHandler
        );
    }

    private String getBaseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    private void runStaticJsonMockTest(Browser browserInstance, String engineName) {
        Assumptions.assumeTrue(browserInstance != null, engineName + " browser is not available in environment");
        try (BrowserContext context = browserInstance.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);
            page.navigate(getBaseUrl() + "/page");

            TestStep mockStep = new TestStep("m-1", "Mock Static JSON (" + engineName + ")", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                    "urlPattern", "**/api/real-data",
                    "httpMethod", "GET",
                    "statusCode", 200,
                    "contentType", "application/json",
                    "responseBody", "{\"mocked\": true, \"engine\": \"" + engineName + "\"}"
            ));

            StepExecutionResult result = stepExecutor.executeStep(sessionContext, "proj-10h", mockStep, 1, 5000, null, null);
            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            page.evaluate("() => callApi('/api/real-data', 'GET')");
            page.waitForFunction("() => window.lastApiResult !== null");

            Integer status = (Integer) page.evaluate("() => window.lastApiResult.status");
            String body = (String) page.evaluate("() => window.lastApiResult.body");

            assertThat(status).isEqualTo(200);
            assertThat(body).contains("\"mocked\": true");
            assertThat(body).contains("\"engine\": \"" + engineName + "\"");
        }
    }

    private void runHttpMethodFilteringTest(Browser browserInstance, String engineName) {
        Assumptions.assumeTrue(browserInstance != null, engineName + " browser is not available in environment");
        try (BrowserContext context = browserInstance.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);
            page.navigate(getBaseUrl() + "/page");

            TestStep postMockStep = new TestStep("m-2", "Mock POST only (" + engineName + ")", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                    "urlPattern", "**/api/real-data",
                    "httpMethod", "POST",
                    "statusCode", 201,
                    "contentType", "application/json",
                    "responseBody", "{\"action\": \"created\", \"engine\": \"" + engineName + "\"}",
                    "responseHeaders", Map.of("X-Engine-Name", engineName)
            ));

            StepExecutionResult result = stepExecutor.executeStep(sessionContext, "proj-10h", postMockStep, 1, 5000, null, null);
            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 1. Send GET request -> passes through to real server (not intercepted)
            page.evaluate("() => callApi('/api/real-data', 'GET')");
            page.waitForFunction("() => window.lastApiResult !== null");
            String getBody = (String) page.evaluate("() => window.lastApiResult.body");
            assertThat(getBody).contains("\"source\": \"real-server\"");

            // 2. Send POST request -> intercepted by mock handler
            page.evaluate("() => { window.lastApiResult = null; }");
            page.evaluate("() => callApi('/api/real-data', 'POST', {'Content-Type': 'application/json'}, '{\"req\": 1}')");
            page.waitForFunction("() => window.lastApiResult !== null");

            Integer postStatus = (Integer) page.evaluate("() => window.lastApiResult.status");
            String postBody = (String) page.evaluate("() => window.lastApiResult.body");
            String headerVal = (String) page.evaluate("() => window.lastApiResult.headers['x-engine-name']");

            assertThat(postStatus).isEqualTo(201);
            assertThat(postBody).contains("\"action\": \"created\"");
            assertThat(headerVal).isEqualTo(engineName);
        }
    }

    private void runDeterministicUnrouteTest(Browser browserInstance, String engineName) {
        Assumptions.assumeTrue(browserInstance != null, engineName + " browser is not available in environment");
        try (BrowserContext context = browserInstance.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);
            page.navigate(getBaseUrl() + "/page");

            // Mock route
            TestStep mockStep = new TestStep("m-3", "Mock Route (" + engineName + ")", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                    "urlPattern", "**/api/real-data",
                    "httpMethod", "GET",
                    "statusCode", 200,
                    "contentType", "application/json",
                    "responseBody", "{\"mockActive\": true}"
            ));
            stepExecutor.executeStep(sessionContext, "proj-10h", mockStep, 1, 5000, null, null);

            page.evaluate("() => callApi('/api/real-data', 'GET')");
            page.waitForFunction("() => window.lastApiResult !== null");
            String mockBody = (String) page.evaluate("() => window.lastApiResult.body");
            assertThat(mockBody).contains("\"mockActive\": true");

            // Clear mocks
            TestStep clearStep = new TestStep("m-4", "Clear Mocks (" + engineName + ")", ActionType.CLEAR_NETWORK_MOCKS, null, Collections.emptyMap());
            StepExecutionResult clearResult = stepExecutor.executeStep(sessionContext, "proj-10h", clearStep, 2, 5000, null, null);
            assertThat(clearResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // Verify real-server response restored
            page.evaluate("() => { window.lastApiResult = null; }");
            page.evaluate("() => callApi('/api/real-data', 'GET')");
            page.waitForFunction("() => window.lastApiResult !== null");

            String restoredBody = (String) page.evaluate("() => window.lastApiResult.body");
            assertThat(restoredBody).contains("\"source\": \"real-server\"");
        }
    }

    // =========================================================================
    // Category 1: Scenario N1 — Static JSON Mock Response Fulfillment (200 OK)
    // =========================================================================

    @Test
    @DisplayName("N1-Chromium: Static JSON mock response fulfillment (200 OK)")
    void testChromium_staticJsonMockFulfillment() {
        runStaticJsonMockTest(chromiumBrowser, "Chromium");
    }

    @Test
    @DisplayName("N1-Firefox: Static JSON mock response fulfillment (200 OK)")
    void testFirefox_staticJsonMockFulfillment() {
        runStaticJsonMockTest(firefoxBrowser, "Firefox");
    }

    @Test
    @DisplayName("N1-WebKit: Static JSON mock response fulfillment (200 OK)")
    void testWebKit_staticJsonMockFulfillment() {
        runStaticJsonMockTest(webkitBrowser, "WebKit");
    }

    // =========================================================================
    // Category 2: Scenario N3 — HTTP Method Filtering & Custom Response Headers
    // =========================================================================

    @Test
    @DisplayName("N3-Chromium: HTTP method filtering and custom response headers")
    void testChromium_httpMethodFiltering() {
        runHttpMethodFilteringTest(chromiumBrowser, "Chromium");
    }

    @Test
    @DisplayName("N3-Firefox: HTTP method filtering and custom response headers")
    void testFirefox_httpMethodFiltering() {
        runHttpMethodFilteringTest(firefoxBrowser, "Firefox");
    }

    @Test
    @DisplayName("N3-WebKit: HTTP method filtering and custom response headers")
    void testWebKit_httpMethodFiltering() {
        runHttpMethodFilteringTest(webkitBrowser, "WebKit");
    }

    // =========================================================================
    // Category 3: Scenario N7/N8 — Deterministic Pattern Unroute & Route Cleanup
    // =========================================================================

    @Test
    @DisplayName("N7-Chromium: Deterministic mock unroute restores real endpoint")
    void testChromium_deterministicUnroute() {
        runDeterministicUnrouteTest(chromiumBrowser, "Chromium");
    }

    @Test
    @DisplayName("N7-Firefox: Deterministic mock unroute restores real endpoint")
    void testFirefox_deterministicUnroute() {
        runDeterministicUnrouteTest(firefoxBrowser, "Firefox");
    }

    @Test
    @DisplayName("N7-WebKit: Deterministic mock unroute restores real endpoint")
    void testWebKit_deterministicUnroute() {
        runDeterministicUnrouteTest(webkitBrowser, "WebKit");
    }
}
