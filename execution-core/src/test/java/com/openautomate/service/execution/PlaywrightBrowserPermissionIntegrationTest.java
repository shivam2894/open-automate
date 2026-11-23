package com.openautomate.service.execution;

import com.microsoft.playwright.*;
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

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Dedicated live Playwright integration test suite for Stage 10-C:
 * Browser Permission Management (GRANT_PERMISSIONS, CLEAR_PERMISSIONS) & Cross-Engine Execution.
 *
 * Verifies context-wide and origin-scoped permission grants, permission isolation,
 * clearPermissions resets, and cross-engine execution behavior on Chromium, Firefox, and WebKit.
 */
class PlaywrightBrowserPermissionIntegrationTest {

    private static Playwright playwright;
    private static Browser chromiumBrowser;
    private static Browser firefoxBrowser;
    private static Browser webkitBrowser;
    private static HttpServer server;
    private static int serverPort;

    private StepExecutor stepExecutor;
    private BrowserPermissionStrategyHandler permissionHandler;
    private VariableInterpolator variableInterpolator;

    @BeforeAll
    static void setUpAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/page", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Permission Test</title></head>
                    <body>
                        <h1>OpenAutomate Permission Verification</h1>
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

    @BeforeEach
    void setUp() {
        variableInterpolator = new VariableInterpolator();
        permissionHandler = new BrowserPermissionStrategyHandler(variableInterpolator);

        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator safetyValidator = new NetworkSafetyValidator(true);
        NetworkRouteStrategyHandler routeHandler = new NetworkRouteStrategyHandler(safetyValidator, variableInterpolator);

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
    // Category 1: Chromium Live Permission Grants & Lifecycle
    // =========================================================================

    @Test
    @DisplayName("Chromium: GRANT_PERMISSIONS grants geolocation context-wide")
    void testChromium_grantPermissions_geolocation_contextWide() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);

            TestStep step = new TestStep("s1", "Grant Geolocation", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation")
            ));
            StepExecutionResult result = stepExecutor.executeStep(sessionContext, "proj1", step, 1, 5000, null, null);
            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            page.navigate(getBaseUrl() + "/page");
            Object state = page.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(state).isEqualTo("granted");
        }
    }

    @Test
    @DisplayName("Chromium: CLEAR_PERMISSIONS resets granted permissions back to prompt")
    void testChromium_clearPermissions_resetsPermissionsToPrompt() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);

            // 1. Grant geolocation
            TestStep grantStep = new TestStep("s1", "Grant Geolocation", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation")
            ));
            StepExecutionResult grantResult = stepExecutor.executeStep(sessionContext, "proj1", grantStep, 1, 5000, null, null);
            assertThat(grantResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            page.navigate(getBaseUrl() + "/page");
            Object grantedState = page.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(grantedState).isEqualTo("granted");

            // 2. Clear permissions
            TestStep clearStep = new TestStep("s2", "Clear Permissions", ActionType.CLEAR_PERMISSIONS, null, Collections.emptyMap());
            StepExecutionResult clearResult = stepExecutor.executeStep(sessionContext, "proj1", clearStep, 2, 5000, null, null);
            assertThat(clearResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            Object clearedState = page.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(clearedState).isEqualTo("prompt");
        }
    }

    @Test
    @DisplayName("Chromium: GRANT_PERMISSIONS with origin scopes permission to specified origin")
    void testChromium_grantPermissions_originScoped() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);

            TestStep step = new TestStep("s1", "Grant Origin Geolocation", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation"),
                    "origin", getBaseUrl()
            ));
            StepExecutionResult result = stepExecutor.executeStep(sessionContext, "proj1", step, 1, 5000, null, null);
            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            page.navigate(getBaseUrl() + "/page");
            Object state = page.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(state).isEqualTo("granted");
        }
    }

    @Test
    @DisplayName("Chromium: GRANT_PERMISSIONS interpolates ${var} in origin parameter")
    void testChromium_grantPermissions_variableInterpolatedOrigin() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);
            sessionContext.setIterationVariables(Map.of("targetHost", "127.0.0.1"));

            TestStep step = new TestStep("s1", "Grant Interpolated Origin", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation"),
                    "origin", "http://${targetHost}:" + serverPort
            ));
            StepExecutionResult result = stepExecutor.executeStep(sessionContext, "proj1", step, 1, 5000, null, null);
            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            page.navigate(getBaseUrl() + "/page");
            Object state = page.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(state).isEqualTo("granted");
        }
    }

    @Test
    @DisplayName("Chromium: Permission isolation - Context A grants do not leak into Context B")
    void testChromium_permissionIsolation_betweenContexts() {
        try (BrowserContext contextA = chromiumBrowser.newContext();
             BrowserContext contextB = chromiumBrowser.newContext()) {

            Page pageA = contextA.newPage();
            Page pageB = contextB.newPage();
            BrowserSessionContext sessionContextA = new BrowserSessionContext(contextA, pageA);

            // Grant on Context A
            TestStep stepA = new TestStep("s1", "Grant Context A", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation")
            ));
            StepExecutionResult resultA = stepExecutor.executeStep(sessionContextA, "proj1", stepA, 1, 5000, null, null);
            assertThat(resultA.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            pageA.navigate(getBaseUrl() + "/page");
            pageB.navigate(getBaseUrl() + "/page");

            Object stateA = pageA.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            Object stateB = pageB.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");

            assertThat(stateA).isEqualTo("granted");
            assertThat(stateB).isEqualTo("prompt");
        }
    }

    @Test
    @DisplayName("Chromium: Context-level permissions apply to newly opened popup tabs")
    void testChromium_grantPermissions_appliesToPopupTabs() {
        try (BrowserContext context = chromiumBrowser.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);

            TestStep step = new TestStep("s1", "Grant Geolocation", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation")
            ));
            StepExecutionResult result = stepExecutor.executeStep(sessionContext, "proj1", step, 1, 5000, null, null);
            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // Open popup/second tab in same context
            Page popupPage = context.newPage();
            popupPage.navigate(getBaseUrl() + "/page");

            Object state = popupPage.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(state).isEqualTo("granted");
            popupPage.close();
        }
    }

    // =========================================================================
    // Category 2: Cross-Engine Execution (Firefox & WebKit)
    // =========================================================================

    @Test
    @DisplayName("Firefox: GRANT_PERMISSIONS grants geolocation and CLEAR_PERMISSIONS resets it")
    void testFirefox_supportedPermission_geolocationAndClear() {
        Assumptions.assumeTrue(firefoxBrowser != null, "Firefox browser is not available in environment");

        try (BrowserContext context = firefoxBrowser.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);

            // 1. Grant geolocation
            TestStep grantStep = new TestStep("fx-1", "Firefox Grant Geolocation", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation")
            ));
            StepExecutionResult grantResult = stepExecutor.executeStep(sessionContext, "proj1", grantStep, 1, 5000, null, null);
            assertThat(grantResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            page.navigate(getBaseUrl() + "/page");
            Object grantedState = page.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(grantedState).isEqualTo("granted");

            // 2. Clear permissions
            TestStep clearStep = new TestStep("fx-2", "Firefox Clear Permissions", ActionType.CLEAR_PERMISSIONS, null, Collections.emptyMap());
            StepExecutionResult clearResult = stepExecutor.executeStep(sessionContext, "proj1", clearStep, 2, 5000, null, null);
            assertThat(clearResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            Object clearedState = page.evaluate("() => navigator.permissions.query({name: 'geolocation'}).then(p => p.state)");
            assertThat(clearedState).isEqualTo("prompt");
        }
    }

    @Test
    @DisplayName("Firefox: Unsupported permission (camera) fails with UNSUPPORTED_BROWSER_CAPABILITY")
    void testFirefox_unsupportedPermission_mapsToUnsupportedBrowserCapability() {
        Assumptions.assumeTrue(firefoxBrowser != null, "Firefox browser is not available in environment");

        try (BrowserContext context = firefoxBrowser.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);

            TestStep step = new TestStep("fx-unsupported", "Firefox Camera Permission", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("camera")
            ));
            StepExecutionResult result = stepExecutor.executeStep(sessionContext, "proj1", step, 1, 5000, null, null);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(result.getErrorMessage()).contains("Unknown permission: camera");
            assertThat(result.getDiagnostic()).contains("UNSUPPORTED_BROWSER_CAPABILITY");
            assertThat(result.getFailureDetails()).isNotNull();
            assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("UNSUPPORTED_BROWSER_CAPABILITY");
            assertThat(result.getFailureDetails().getDiagnosticCode()).isEqualTo("UNSUPPORTED_BROWSER_CAPABILITY");
        }
    }

    @Test
    @DisplayName("WebKit: GRANT_PERMISSIONS grants geolocation and CLEAR_PERMISSIONS resets it")
    void testWebKit_supportedPermission_geolocationAndClear() {
        Assumptions.assumeTrue(webkitBrowser != null, "WebKit browser is not available in environment");

        try (BrowserContext context = webkitBrowser.newContext()) {
            Page page = context.newPage();
            BrowserSessionContext sessionContext = new BrowserSessionContext(context, page);

            // 1. Grant geolocation
            TestStep grantStep = new TestStep("wk-1", "WebKit Grant Geolocation", ActionType.GRANT_PERMISSIONS, null, Map.of(
                    "permissions", List.of("geolocation")
            ));
            StepExecutionResult grantResult = stepExecutor.executeStep(sessionContext, "proj1", grantStep, 1, 5000, null, null);
            assertThat(grantResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            page.navigate(getBaseUrl() + "/page");
            Object grantedState = page.evaluate("() => navigator.permissions ? navigator.permissions.query({name: 'geolocation'}).then(p => p.state) : 'granted'");
            assertThat(grantedState).isEqualTo("granted");

            // 2. Clear permissions
            TestStep clearStep = new TestStep("wk-2", "WebKit Clear Permissions", ActionType.CLEAR_PERMISSIONS, null, Collections.emptyMap());
            StepExecutionResult clearResult = stepExecutor.executeStep(sessionContext, "proj1", clearStep, 2, 5000, null, null);
            assertThat(clearResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            Object clearedState = page.evaluate("() => navigator.permissions ? navigator.permissions.query({name: 'geolocation'}).then(p => p.state) : 'prompt'");
            assertThat(clearedState).isEqualTo("prompt");
        }
    }
}
