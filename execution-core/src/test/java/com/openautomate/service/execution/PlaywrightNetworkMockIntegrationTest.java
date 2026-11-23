package com.openautomate.service.execution;

import com.microsoft.playwright.*;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlaywrightNetworkMockIntegrationTest {

    private static HttpServer localServer;
    private static int serverPort;
    private static Playwright playwright;
    private static Browser browser;

    private BrowserContext browserContext;
    private Page page;
    private BrowserSessionContext sessionContext;
    private NetworkRouteStrategyHandler networkRouteStrategyHandler;
    private StepExecutor stepExecutor;

    @BeforeAll
    static void setUpAll() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverPort = localServer.getAddress().getPort();

        localServer.createContext("/page", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Mock Test Page</title></head>
                    <body>
                        <h1>Stage 10-B Mock Test Page</h1>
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

        localServer.createContext("/api/query-test", exchange -> {
            String json = "{\"source\": \"real-query\"}";
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localServer.createContext("/api/second", exchange -> {
            String json = "{\"source\": \"real-second\"}";
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localServer.start();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void tearDownAll() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
        if (localServer != null) localServer.stop(0);
    }

    @BeforeEach
    void setUp() {
        browserContext = browser.newContext();
        page = browserContext.newPage();
        sessionContext = new BrowserSessionContext(browserContext, page);

        NetworkSafetyValidator safetyValidator = new NetworkSafetyValidator(true);
        VariableInterpolator interpolator = new VariableInterpolator();
        networkRouteStrategyHandler = new NetworkRouteStrategyHandler(safetyValidator, interpolator);
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        stepExecutor = new StepExecutor(
                locatorResolver,
                safetyValidator,
                new ProjectResourcePathValidator(),
                null,
                new com.openautomate.service.execution.wait.WaitActionHandler(new com.openautomate.service.execution.wait.WaitConditionEvaluator(), locatorResolver),
                new com.openautomate.service.execution.assertion.AssertionActionHandler(locatorResolver),
                new com.openautomate.service.execution.advanced.AdvancedElementDispatcher(locatorResolver),
                networkRouteStrategyHandler,
                new com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler(interpolator)
        );

        page.navigate(getBaseUrl() + "/page");
    }

    private String getBaseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    @Test
    @DisplayName("Static JSON mock response fulfillment (200 OK) [Scenario N1]")
    void testMockNetworkResponse_basicJsonFulfillment() {
        // Register mock for /api/real-data
        TestStep mockStep = new TestStep("s1", "Mock API", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/real-data",
                "statusCode", 200,
                "contentType", "application/json",
                "responseBody", "{\"source\": \"mocked-by-openautomate\"}"
        ));
        StepExecutionResult mockResult = stepExecutor.executeStep(sessionContext, "p1", mockStep, 1, 5000, null, null);
        assertThat(mockResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // Execute fetch from page
        page.evaluate("() => callApi('/api/real-data', 'GET')");
        page.waitForFunction("() => window.lastApiResult !== null");

        Integer status = (Integer) page.evaluate("() => window.lastApiResult.status");
        String body = (String) page.evaluate("() => window.lastApiResult.body");

        assertThat(status).isEqualTo(200);
        assertThat(body).isEqualTo("{\"source\": \"mocked-by-openautomate\"}");
    }

    @Test
    @DisplayName("Custom status code (201) and custom response headers [Scenario N2, N3]")
    void testMockNetworkResponse_customStatusAndHeaders() {
        TestStep mockStep = new TestStep("s1", "Mock Created", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/real-data",
                "httpMethod", "POST",
                "statusCode", 201,
                "contentType", "application/json",
                "responseBody", "{\"created\": true}",
                "responseHeaders", Map.of(
                        "X-Mock-Version", "10-B",
                        "X-Correlation-Id", "corr-999"
                )
        ));
        StepExecutionResult mockResult = stepExecutor.executeStep(sessionContext, "p1", mockStep, 1, 5000, null, null);
        assertThat(mockResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        page.evaluate("() => callApi('/api/real-data', 'POST')");
        page.waitForFunction("() => window.lastApiResult !== null");

        Integer status = (Integer) page.evaluate("() => window.lastApiResult.status");
        String body = (String) page.evaluate("() => window.lastApiResult.body");
        String headerVersion = (String) page.evaluate("() => window.lastApiResult.headers['x-mock-version']");
        String headerCorr = (String) page.evaluate("() => window.lastApiResult.headers['x-correlation-id']");

        assertThat(status).isEqualTo(201);
        assertThat(body).isEqualTo("{\"created\": true}");
        assertThat(headerVersion).isEqualTo("10-B");
        assertThat(headerCorr).isEqualTo("corr-999");
    }

    @Test
    @DisplayName("Non-JSON body (HTML markup) and custom content type")
    void testMockNetworkResponse_nonJsonBody() {
        TestStep mockStep = new TestStep("s1", "Mock HTML", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/real-data",
                "statusCode", 200,
                "contentType", "text/html; charset=utf-8",
                "responseBody", "<div id=\"mocked-markup\">Hello World</div>"
        ));
        StepExecutionResult mockResult = stepExecutor.executeStep(sessionContext, "p1", mockStep, 1, 5000, null, null);
        assertThat(mockResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        page.evaluate("() => callApi('/api/real-data', 'GET')");
        page.waitForFunction("() => window.lastApiResult !== null");

        Integer status = (Integer) page.evaluate("() => window.lastApiResult.status");
        String body = (String) page.evaluate("() => window.lastApiResult.body");
        String contentType = (String) page.evaluate("() => window.lastApiResult.headers['content-type']");

        assertThat(status).isEqualTo(200);
        assertThat(body).isEqualTo("<div id=\"mocked-markup\">Hello World</div>");
        assertThat(contentType).contains("text/html");
    }

    @Test
    @DisplayName("URL Regex pattern matching with regex: prefix [Scenario N5]")
    void testMockNetworkResponse_regexPatternMatching() {
        TestStep mockStep = new TestStep("s1", "Mock Regex Pattern", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "regex:.*/api/real-(data|items)$",
                "statusCode", 200,
                "responseBody", "{\"matched\": \"regex-success\"}"
        ));
        StepExecutionResult mockResult = stepExecutor.executeStep(sessionContext, "p1", mockStep, 1, 5000, null, null);
        assertThat(mockResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        page.evaluate("() => callApi('/api/real-data', 'GET')");
        page.waitForFunction("() => window.lastApiResult !== null");

        String body = (String) page.evaluate("() => window.lastApiResult.body");
        assertThat(body).isEqualTo("{\"matched\": \"regex-success\"}");
    }

    @Test
    @DisplayName("HTTP method filtering falls through to real network on mismatch")
    void testMockNetworkResponse_methodFiltering() {
        // Mock applies only to POST
        TestStep mockStep = new TestStep("s1", "Mock POST only", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/real-data",
                "httpMethod", "POST",
                "statusCode", 201,
                "responseBody", "{\"mocked\": true}"
        ));
        stepExecutor.executeStep(sessionContext, "p1", mockStep, 1, 5000, null, null);

        // 1. GET request falls through to real server
        page.evaluate("() => callApi('/api/real-data', 'GET')");
        page.waitForFunction("() => window.lastApiResult !== null");
        String getBody = (String) page.evaluate("() => window.lastApiResult.body");
        assertThat(getBody).contains("\"source\": \"real-server\"");

        // 2. POST request is intercepted
        page.evaluate("() => { window.lastApiResult = null; callApi('/api/real-data', 'POST'); }");
        page.waitForFunction("() => window.lastApiResult !== null");
        String postBody = (String) page.evaluate("() => window.lastApiResult.body");
        assertThat(postBody).isEqualTo("{\"mocked\": true}");
    }

    @Test
    @DisplayName("Query-string pattern matching distinguishes parameters [Scenario N4]")
    void testMockNetworkResponse_queryStringMatching() {
        TestStep mockStep = new TestStep("s1", "Mock Active Query", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/query-test?filter=active",
                "responseBody", "{\"filter\": \"active-mocked\"}"
        ));
        stepExecutor.executeStep(sessionContext, "p1", mockStep, 1, 5000, null, null);

        // Call with filter=inactive falls through to real server
        page.evaluate("() => callApi('/api/query-test?filter=inactive', 'GET')");
        page.waitForFunction("() => window.lastApiResult !== null");
        String inactiveBody = (String) page.evaluate("() => window.lastApiResult.body");
        assertThat(inactiveBody).contains("\"source\": \"real-query\"");

        // Call with filter=active matches mock
        page.evaluate("() => { window.lastApiResult = null; callApi('/api/query-test?filter=active', 'GET'); }");
        page.waitForFunction("() => window.lastApiResult !== null");
        String activeBody = (String) page.evaluate("() => window.lastApiResult.body");
        assertThat(activeBody).isEqualTo("{\"filter\": \"active-mocked\"}");
    }

    @Test
    @DisplayName("Multiple simultaneous mocks register and intercept independently")
    void testMockNetworkResponse_multipleSimultaneousMocks() {
        TestStep mock1 = new TestStep("s1", "Mock 1", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/real-data",
                "responseBody", "{\"mock\": 1}"
        ));
        TestStep mock2 = new TestStep("s2", "Mock 2", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/second",
                "responseBody", "{\"mock\": 2}"
        ));
        stepExecutor.executeStep(sessionContext, "p1", mock1, 1, 5000, null, null);
        stepExecutor.executeStep(sessionContext, "p1", mock2, 2, 5000, null, null);

        page.evaluate("() => callApi('/api/real-data', 'GET')");
        page.waitForFunction("() => window.lastApiResult !== null");
        assertThat((String) page.evaluate("() => window.lastApiResult.body")).isEqualTo("{\"mock\": 1}");

        page.evaluate("() => { window.lastApiResult = null; callApi('/api/second', 'GET'); }");
        page.waitForFunction("() => window.lastApiResult !== null");
        assertThat((String) page.evaluate("() => window.lastApiResult.body")).isEqualTo("{\"mock\": 2}");
    }

    @Test
    @DisplayName("BrowserContext-level route interception applies to popup and new tabs")
    void testMockNetworkResponse_appliesToPopupPages() {
        TestStep mockStep = new TestStep("s1", "Mock API", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/real-data",
                "responseBody", "{\"source\": \"context-wide-mock\"}"
        ));
        stepExecutor.executeStep(sessionContext, "p1", mockStep, 1, 5000, null, null);

        // Open a new tab in the same browserContext
        Page newTab = browserContext.newPage();
        newTab.navigate(getBaseUrl() + "/page");

        newTab.evaluate("() => callApi('/api/real-data', 'GET')");
        newTab.waitForFunction("() => window.lastApiResult !== null");

        String body = (String) newTab.evaluate("() => window.lastApiResult.body");
        assertThat(body).isEqualTo("{\"source\": \"context-wide-mock\"}");
        newTab.close();
    }

    @Test
    @DisplayName("Pattern-level unroute restores original network behavior for that route [Scenario N7]")
    void testClearNetworkMocks_specificPatternRestoresOriginal() {
        TestStep mock1 = new TestStep("s1", "Mock 1", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/real-data",
                "responseBody", "{\"mock\": 1}"
        ));
        TestStep mock2 = new TestStep("s2", "Mock 2", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/second",
                "responseBody", "{\"mock\": 2}"
        ));
        stepExecutor.executeStep(sessionContext, "p1", mock1, 1, 5000, null, null);
        stepExecutor.executeStep(sessionContext, "p1", mock2, 2, 5000, null, null);

        // Clear only mock1
        TestStep clearStep = new TestStep("c1", "Clear Real Data", ActionType.CLEAR_NETWORK_MOCKS, null, Map.of(
                "urlPattern", "**/api/real-data"
        ));
        StepExecutionResult clearResult = stepExecutor.executeStep(sessionContext, "p1", clearStep, 3, 5000, null, null);
        assertThat(clearResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // /api/real-data should now return real server response
        page.evaluate("() => callApi('/api/real-data', 'GET')");
        page.waitForFunction("() => window.lastApiResult !== null");
        String body1 = (String) page.evaluate("() => window.lastApiResult.body");
        assertThat(body1).contains("\"source\": \"real-server\"");

        // /api/second should STILL be mocked
        page.evaluate("() => { window.lastApiResult = null; callApi('/api/second', 'GET'); }");
        page.waitForFunction("() => window.lastApiResult !== null");
        String body2 = (String) page.evaluate("() => window.lastApiResult.body");
        assertThat(body2).isEqualTo("{\"mock\": 2}");
    }

    @Test
    @DisplayName("Clear all managed routes restores original network behavior across all endpoints [Scenario N8]")
    void testClearNetworkMocks_allMocksRestoresOriginal() {
        TestStep mock1 = new TestStep("s1", "Mock 1", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/real-data",
                "responseBody", "{\"mock\": 1}"
        ));
        TestStep mock2 = new TestStep("s2", "Mock 2", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/second",
                "responseBody", "{\"mock\": 2}"
        ));
        stepExecutor.executeStep(sessionContext, "p1", mock1, 1, 5000, null, null);
        stepExecutor.executeStep(sessionContext, "p1", mock2, 2, 5000, null, null);

        // Clear all
        TestStep clearStep = new TestStep("c1", "Clear All", ActionType.CLEAR_NETWORK_MOCKS, null, Collections.emptyMap());
        StepExecutionResult clearResult = stepExecutor.executeStep(sessionContext, "p1", clearStep, 3, 5000, null, null);
        assertThat(clearResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // Both endpoints should return real server responses
        page.evaluate("() => callApi('/api/real-data', 'GET')");
        page.waitForFunction("() => window.lastApiResult !== null");
        assertThat((String) page.evaluate("() => window.lastApiResult.body")).contains("\"source\": \"real-server\"");

        page.evaluate("() => { window.lastApiResult = null; callApi('/api/second', 'GET'); }");
        page.waitForFunction("() => window.lastApiResult !== null");
        assertThat((String) page.evaluate("() => window.lastApiResult.body")).contains("\"source\": \"real-second\"");
    }
}
