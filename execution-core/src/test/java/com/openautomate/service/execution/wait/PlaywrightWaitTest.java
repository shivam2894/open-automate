package com.openautomate.service.execution.wait;

import com.microsoft.playwright.*;
import com.openautomate.model.*;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.TestObjectResolver;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

public class PlaywrightWaitTest {

    private static HttpServer localServer;
    private static int serverPort;
    private static Playwright playwright;
    private static Browser chromiumBrowser;
    private static Browser firefoxBrowser;
    private static Browser webkitBrowser;
    private static PlaywrightLocatorResolver locatorResolver;
    private static StepExecutor stepExecutor;

    @BeforeAll
    static void setUpAll() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverPort = localServer.getAddress().getPort();

        // Main test page fixture with dynamic element manipulation
        localServer.createContext("/wait-main", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Wait Integration Page</title></head>
                    <body>
                        <h1 id="page-title">Wait Testing Ground</h1>

                        <!-- Delayed Visibility -->
                        <div id="delayed-visible" style="display: none;">Revealed Element</div>
                        <button id="show-btn" onclick="setTimeout(() => { document.getElementById('delayed-visible').style.display = 'block'; }, 300)">Show</button>

                        <!-- Spinner Fade Out -->
                        <div id="loading-spinner" style="display: block;">Loading...</div>
                        <script>
                            setTimeout(() => {
                                var s = document.getElementById('loading-spinner');
                                if (s) s.style.display = 'none';
                            }, 350);
                        </script>

                        <!-- DOM Removal -->
                        <div id="temp-banner">Temporary Notice</div>
                        <script>
                            setTimeout(() => {
                                var b = document.getElementById('temp-banner');
                                if (b) b.remove();
                            }, 350);
                        </script>

                        <!-- Dynamic Enablement -->
                        <button id="async-btn" disabled>Async Action</button>
                        <script>
                            setTimeout(() => {
                                var btn = document.getElementById('async-btn');
                                if (btn) {
                                    btn.removeAttribute('disabled');
                                    btn.disabled = false;
                                }
                            }, 350);
                        </script>

                        <!-- Dynamic Disablement -->
                        <button id="disabling-btn">Action Active</button>
                        <script>
                            setTimeout(() => {
                                var btn = document.getElementById('disabling-btn');
                                if (btn) {
                                    btn.setAttribute('disabled', 'true');
                                    btn.disabled = true;
                                }
                            }, 350);
                        </script>

                        <!-- Dynamic Text -->
                        <div id="status-text">Processing order...</div>
                        <script>
                            setTimeout(() => {
                                var t = document.getElementById('status-text');
                                if (t) t.innerText = 'Order #9876 Confirmed';
                            }, 350);
                        </script>

                        <!-- Dynamic Attribute -->
                        <div id="accordion-item" aria-expanded="false" class="closed">Section Details</div>
                        <script>
                            setTimeout(() => {
                                var a = document.getElementById('accordion-item');
                                if (a) {
                                    a.setAttribute('aria-expanded', 'true');
                                    a.className = 'open';
                                }
                            }, 350);
                        </script>

                        <!-- Sliding Element for Stability -->
                        <div id="sliding-box" style="position: absolute; left: 10px; top: 300px; width: 50px; height: 50px; background: blue;"></div>
                        <script>
                            let pos = 10;
                            let interval = setInterval(() => {
                                pos += 5;
                                var box = document.getElementById('sliding-box');
                                if (box) box.style.left = pos + 'px';
                                if (pos >= 40) clearInterval(interval);
                            }, 50);
                        </script>

                        <!-- Trigger Button for SPA Routing -->
                        <button id="spa-nav-btn" onclick="setTimeout(() => { history.pushState({ page: 2 }, 'Step 2', '/catalog/item-42'); }, 200)">Navigate SPA</button>

                        <!-- Trigger Button for Network Response -->
                        <button id="trigger-fetch-btn" onclick="fetch('/api/data?id=42').then(r => r.json())">Fetch Data</button>

                        <script>
                            // Auto fetch after 350ms for standalone listener test
                            setTimeout(() => {
                                fetch('/api/async-event').then(r => r.json());
                            }, 350);

                            // Global JS flag after 350ms
                            setTimeout(() => {
                                window.__APP_READY__ = true;
                            }, 350);
                        </script>

                        <!-- Ambiguous targets -->
                        <button class="duplicate-btn">Option A</button>
                        <button class="duplicate-btn">Option B</button>

                        <!-- Iframe container -->
                        <iframe id="test-iframe" name="testFrame" src="/wait-iframe"></iframe>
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

        // Iframe page fixture
        localServer.createContext("/wait-iframe", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Iframe Wait Target</title></head>
                    <body>
                        <h2 id="iframe-header">Iframe Content</h2>
                        <div id="iframe-delayed-target" style="display: none;">Target Inside Frame</div>
                        <script>
                            setTimeout(() => {
                                var el = document.getElementById('iframe-delayed-target');
                                if (el) el.style.display = 'block';
                            }, 350);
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

        // API endpoints
        localServer.createContext("/api/data", exchange -> {
            String json = "{\"status\": \"success\", \"payload\": 42}";
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });

        localServer.createContext("/api/async-event", exchange -> {
            String json = "{\"event\": \"triggered\"}";
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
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

        locatorResolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        stepExecutor = new StepExecutor(
                locatorResolver,
                validator,
                new ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver),
                new com.openautomate.service.execution.assertion.AssertionActionHandler(locatorResolver),
                new com.openautomate.service.execution.advanced.AdvancedElementDispatcher(locatorResolver),
                new com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler(validator),
                new com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler(new com.openautomate.service.data.VariableInterpolator()));
    }

    @AfterAll
    static void tearDownAll() {
        if (chromiumBrowser != null) chromiumBrowser.close();
        if (firefoxBrowser != null) firefoxBrowser.close();
        if (webkitBrowser != null) webkitBrowser.close();
        if (playwright != null) playwright.close();
        if (localServer != null) localServer.stop(0);
    }

    private String getBaseUrl() {
        return "http://127.0.0.1:" + serverPort;
    }

    private TestObject createObject(String id, String name, String cssSelector) {
        TestObject obj = new TestObject();
        obj.setSchemaVersion("2.0");
        obj.setId(id);
        obj.setName(name);
        obj.setTargetScope(TargetScope.ROOT_DOCUMENT);
        obj.setLocators(List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, cssSelector, 1, true, false)));
        return obj;
    }

    private StepExecutionResult executeWait(BrowserSessionContext sessionContext, TestStep step, int timeoutMs, TestObjectResolver resolver) {
        return stepExecutor.executeStep(sessionContext, "proj-1", step, 1, timeoutMs, resolver, null);
    }

    @Test
    @DisplayName("BROWSER-01: WAIT_FOR_ELEMENT_VISIBLE succeeds after delayed appearance")
    void testWaitForElementVisible_delayedAppearance() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject obj = createObject("obj-delayed-visible", "Delayed Visible Element", "#delayed-visible");
            Map<String, TestObject> repo = Map.of(obj.getId(), obj);

            // Trigger the show action
            page.click("#show-btn");

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_VISIBLE);
            waitStep.setObjectId(obj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 4000));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-02: WAIT_FOR_ELEMENT_HIDDEN succeeds after spinner fades out")
    void testWaitForElementHidden_spinnerFadeOut() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject obj = createObject("obj-spinner", "Spinner", "#loading-spinner");
            Map<String, TestObject> repo = Map.of(obj.getId(), obj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_HIDDEN);
            waitStep.setObjectId(obj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 4000));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-03: WAIT_FOR_ELEMENT_ABSENT succeeds when element removed from DOM")
    void testWaitForElementAbsent_domRemoval() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject obj = createObject("obj-temp-banner", "Temp Banner", "#temp-banner");
            Map<String, TestObject> repo = Map.of(obj.getId(), obj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_ABSENT);
            waitStep.setObjectId(obj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 4000));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-04: WAIT_FOR_ELEMENT_ENABLED succeeds after async enablement")
    void testWaitForElementEnabled_asyncValidation() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject obj = createObject("obj-async-btn", "Async Button", "#async-btn");
            Map<String, TestObject> repo = Map.of(obj.getId(), obj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_ENABLED);
            waitStep.setObjectId(obj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 4000));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-05: WAIT_FOR_ELEMENT_DISABLED succeeds after element becomes disabled")
    void testWaitForElementDisabled_actionInProgress() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject obj = createObject("obj-disabling-btn", "Disabling Button", "#disabling-btn");
            Map<String, TestObject> repo = Map.of(obj.getId(), obj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_DISABLED);
            waitStep.setObjectId(obj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 4000));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-06: WAIT_FOR_TEXT succeeds on dynamic content update")
    void testWaitForText_dynamicUpdate() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject obj = createObject("obj-status-text", "Status Text", "#status-text");
            Map<String, TestObject> repo = Map.of(obj.getId(), obj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_TEXT);
            waitStep.setObjectId(obj.getId());
            waitStep.setParameters(Map.of(
                    "expectedText", "Confirmed",
                    "matchType", "CONTAINS",
                    "timeoutMs", 4000
            ));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-07: WAIT_FOR_ATTRIBUTE succeeds when attribute updates")
    void testWaitForAttribute_accordionExpansion() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject obj = createObject("obj-accordion", "Accordion Item", "#accordion-item");
            Map<String, TestObject> repo = Map.of(obj.getId(), obj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ATTRIBUTE);
            waitStep.setObjectId(obj.getId());
            waitStep.setParameters(Map.of(
                    "attributeName", "aria-expanded",
                    "expectedValue", "true",
                    "matchType", "EQUALS",
                    "timeoutMs", 4000
            ));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-08: WAIT_FOR_ELEMENT_STABLE succeeds after CSS animation completes")
    void testWaitForElementStable_animationComplete() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject obj = createObject("obj-sliding-box", "Sliding Box", "#sliding-box");
            Map<String, TestObject> repo = Map.of(obj.getId(), obj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_STABLE);
            waitStep.setObjectId(obj.getId());
            waitStep.setParameters(Map.of(
                    "stabilityWindowMs", 200,
                    "timeoutMs", 4000
            ));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-09: WAIT_FOR_URL succeeds on client-side SPA history.pushState")
    void testWaitForUrl_spaRouting() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            page.click("#spa-nav-btn");

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_URL);
            waitStep.setParameters(Map.of(
                    "url", "/catalog/item-42",
                    "matchType", "CONTAINS",
                    "timeoutMs", 4000
            ));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, null);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.url()).contains("/catalog/item-42");
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-10: WAIT_FOR_PAGE_READINESS succeeds on domcontentloaded")
    void testWaitForPageReadiness_domContentLoaded() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_PAGE_READINESS);
            waitStep.setParameters(Map.of(
                    "state", "DOMCONTENTLOADED",
                    "timeoutMs", 4000
            ));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, null);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-11: WAIT_FOR_FUNCTION succeeds when JS global flag resolves to true")
    void testWaitForFunction_globalFlag() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_FUNCTION);
            waitStep.setParameters(Map.of(
                    "predicate", "() => window.__APP_READY__ === true",
                    "pollingIntervalMs", 50,
                    "timeoutMs", 4000
            ));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, null);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-12: WAIT_FOR_NETWORK_RESPONSE succeeds with coordinated trigger click")
    void testWaitForNetworkResponse_coordinatedTrigger() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject triggerBtn = createObject("trigger-btn", "Trigger Button", "#trigger-fetch-btn");
            Map<String, TestObject> repo = Map.of(triggerBtn.getId(), triggerBtn);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_NETWORK_RESPONSE);
            waitStep.setObjectId(triggerBtn.getId());
            waitStep.setParameters(Map.of(
                    "urlPattern", "/api/data",
                    "httpMethod", "GET",
                    "expectedStatus", 200,
                    "timeoutMs", 4000
            ));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDiagnostic()).contains("/api/data");
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-13: WAIT_FOR_NETWORK_RESPONSE succeeds as standalone listener")
    void testWaitForNetworkResponse_standaloneListener() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_NETWORK_RESPONSE);
            waitStep.setParameters(Map.of(
                    "urlPattern", "/api/async-event",
                    "expectedStatus", 200,
                    "timeoutMs", 4000
            ));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, null);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDiagnostic()).contains("/api/async-event");
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-14: WAIT_FOR_ELEMENT_VISIBLE inside iframe via ACTIVE_FRAME_SCOPE")
    void testWaitForElement_insideIframe_activeScope() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            // Switch to iframe active scope
            TestStep switchStep = new TestStep();
            switchStep.setAction(ActionType.SWITCH_FRAME);
            switchStep.setParameters(Map.of("frameName", "testFrame"));
            stepExecutor.executeStep(sessionContext, "proj-1", switchStep, 1, 4000, null, null);

            // Create target object with ACTIVE_FRAME_SCOPE
            TestObject iframeObj = new TestObject();
            iframeObj.setSchemaVersion("2.0");
            iframeObj.setId("obj-iframe-target");
            iframeObj.setName("Iframe Delayed Target");
            iframeObj.setTargetScope(TargetScope.ACTIVE_FRAME_SCOPE);
            iframeObj.setLocators(List.of(new TestObjectLocator("loc-if", LocatorStrategy.CSS, "#iframe-delayed-target", 1, true, false)));

            Map<String, TestObject> repo = Map.of(iframeObj.getId(), iframeObj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_VISIBLE);
            waitStep.setObjectId(iframeObj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 4000));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-15: WAIT_FOR_ELEMENT_VISIBLE inside iframe via EXPLICIT_FRAME_ANCESTRY")
    void testWaitForElement_insideIframe_explicitAncestry() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            FrameAncestryEntry frameEntry = new FrameAncestryEntry(
                    1, "testFrame", null,
                    List.of(new TestObjectLocator("l1", LocatorStrategy.CSS, "#test-iframe", 1, true, false))
            );

            TestObject iframeObj = new TestObject();
            iframeObj.setSchemaVersion("2.0");
            iframeObj.setId("obj-explicit-iframe-target");
            iframeObj.setName("Explicit Iframe Target");
            iframeObj.setTargetScope(TargetScope.EXPLICIT_FRAME_ANCESTRY);
            iframeObj.setFrameAncestry(List.of(frameEntry));
            iframeObj.setLocators(List.of(new TestObjectLocator("loc-if", LocatorStrategy.CSS, "#iframe-delayed-target", 1, true, false)));

            Map<String, TestObject> repo = Map.of(iframeObj.getId(), iframeObj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_VISIBLE);
            waitStep.setObjectId(iframeObj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 4000));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(200);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-16: WAIT_FOR_ELEMENT_VISIBLE fails deterministically when locator is ambiguous")
    void testWaitForElement_ambiguityFailsAmbiguous() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject ambiguousObj = createObject("obj-ambiguous", "Ambiguous Buttons", ".duplicate-btn");
            Map<String, TestObject> repo = Map.of(ambiguousObj.getId(), ambiguousObj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_VISIBLE);
            waitStep.setObjectId(ambiguousObj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 2000));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 2000, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(result.getFailureDetails()).isNotNull();
            assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo(WaitFailureReason.WAIT_TARGET_AMBIGUOUS.name());
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-17: WAIT_FOR_ELEMENT_VISIBLE fails with WAIT_TIMEOUT when element never appears")
    void testWaitForElement_timeoutExceeded() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject missingObj = createObject("obj-missing", "Non-existent", "#element-does-not-exist");
            Map<String, TestObject> repo = Map.of(missingObj.getId(), missingObj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_VISIBLE);
            waitStep.setObjectId(missingObj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 600));

            StepExecutionResult result = executeWait(sessionContext, waitStep, 600, repo::get);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(result.getFailureDetails()).isNotNull();
            assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo(WaitFailureReason.WAIT_TIMEOUT.name());
            assertThat(result.getDurationMs()).isGreaterThanOrEqualTo(500);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("BROWSER-18: Cooperative cancellation immediately aborts in-flight wait")
    void testWaitForElement_cancellationAbortsInFlight() {
        Page page = chromiumBrowser.newPage();
        try {
            page.navigate(getBaseUrl() + "/wait-main");
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);

            TestObject missingObj = createObject("obj-cancel", "Cancel Element", "#never-exists-cancel");
            Map<String, TestObject> repo = Map.of(missingObj.getId(), missingObj);

            TestStep waitStep = new TestStep();
            waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_VISIBLE);
            waitStep.setObjectId(missingObj.getId());
            waitStep.setParameters(Map.of("timeoutMs", 8000));

            // Set up background thread to cancel session after 150ms
            Thread cancelThread = new Thread(() -> {
                try {
                    Thread.sleep(150);
                    sessionContext.setCancelled(true);
                } catch (InterruptedException ignored) {}
            });
            cancelThread.start();

            long start = System.currentTimeMillis();
            StepExecutionResult result = executeWait(sessionContext, waitStep, 8000, repo::get);
            long elapsed = System.currentTimeMillis() - start;

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(result.getFailureDetails()).isNotNull();
            assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo(WaitFailureReason.WAIT_EXECUTION_CANCELLED.name());
            assertThat(elapsed).isLessThan(2000); // Aborted swiftly, not waiting the full 8000ms
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("XBROWSER-01: Cross-browser verification on Firefox and WebKit if available")
    void testCrossBrowser_firefoxAndWebkit() {
        List<Browser> browsers = new ArrayList<>();
        if (firefoxBrowser != null) browsers.add(firefoxBrowser);
        if (webkitBrowser != null) browsers.add(webkitBrowser);

        for (Browser browser : browsers) {
            Page page = browser.newPage();
            try {
                page.navigate(getBaseUrl() + "/wait-main");
                BrowserSessionContext sessionContext = new BrowserSessionContext(page);

                TestObject obj = createObject("obj-cross-btn", "Async Button", "#async-btn");
                Map<String, TestObject> repo = Map.of(obj.getId(), obj);

                TestStep waitStep = new TestStep();
                waitStep.setAction(ActionType.WAIT_FOR_ELEMENT_ENABLED);
                waitStep.setObjectId(obj.getId());
                waitStep.setParameters(Map.of("timeoutMs", 4000));

                StepExecutionResult result = executeWait(sessionContext, waitStep, 4000, repo::get);

                assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            } finally {
                page.close();
            }
        }
    }
}
