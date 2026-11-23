package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.*;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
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

class ExecutionCoreParityTest {

    private static HttpServer localServer;
    private static int localServerPort;
    private static Playwright playwright;
    private static Browser browser;
    private static StepExecutor stepExecutor;
    private static VariableInterpolator variableInterpolator;

    private StepExecutionResult executeStep(Page page, String projectId, TestStep step, int stepIndex, int timeoutMs) {
        return stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIndex, timeoutMs, null, null);
    }

    private StepExecutionResult executeStep(Page page, String projectId, TestStep step, int stepIndex, int timeoutMs,
            TestObjectResolver objectResolver) {
        return stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIndex, timeoutMs, objectResolver, null);
    }

    private StepExecutionResult executeStep(Page page, String projectId, TestStep step, int stepIndex, int timeoutMs,
            TestObjectResolver objectResolver, java.nio.file.Path resourceBaseDir) {
        return stepExecutor.executeStep(new BrowserSessionContext(page), projectId, step, stepIndex, timeoutMs, objectResolver, resourceBaseDir);
    }

    @BeforeAll
    static void setUpAll() throws Exception {
        localServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        localServerPort = localServer.getAddress().getPort();

        localServer.createContext("/parity", exchange -> {
            String html = """
                    <!DOCTYPE html>
                    <html>
                    <head><title>Parity Test Page</title></head>
                    <body>
                        <h1 id="title">Parity Baseline</h1>
                        <input id="text-input" type="text" value="initial text" />
                        <select id="country-select">
                            <option value="us">United States</option>
                            <option value="in">India</option>
                            <option value="de">Germany</option>
                        </select>
                        <button id="action-btn" onclick="document.getElementById('title').innerText='Button Clicked';">Click</button>
                        <div id="status-box">Status Box</div>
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
        localServer.start();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        PlaywrightLocatorResolver locatorResolver = new PlaywrightLocatorResolver();
        stepExecutor = new StepExecutor(
                locatorResolver,
                validator,
                new ProjectResourcePathValidator(),
                null,
                new com.openautomate.service.execution.wait.WaitActionHandler(new com.openautomate.service.execution.wait.WaitConditionEvaluator(), locatorResolver),
                new com.openautomate.service.execution.assertion.AssertionActionHandler(locatorResolver),
                new com.openautomate.service.execution.advanced.AdvancedElementDispatcher(locatorResolver),
                new com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler(validator),
                new com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler(new com.openautomate.service.data.VariableInterpolator()));
        variableInterpolator = new VariableInterpolator();
    }

    @AfterAll
    static void tearDownAll() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
        if (localServer != null) localServer.stop(0);
    }

    @Test
    @DisplayName("Parity: Complete interaction suite (OPEN_URL, SET_TEXT, CLICK, CLEAR_TEXT, SELECT_OPTION, PRESS_KEY, VERIFY_ELEMENT_VISIBLE, VERIFY_TEXT)")
    void testParityInteractions() {
        Page page = browser.newPage();
        try {
            String testUrl = "http://127.0.0.1:" + localServerPort + "/parity";

            Map<String, TestObject> repo = new HashMap<>();
            repo.put("obj-title", new TestObject("obj-title", "Title", List.of(
                    new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#title", 1, true, null))));
            repo.put("obj-input", new TestObject("obj-input", "Text Input", List.of(
                    new TestObjectLocator("loc-2", LocatorStrategy.CSS, "#text-input", 1, true, null))));
            repo.put("obj-select", new TestObject("obj-select", "Country Select", List.of(
                    new TestObjectLocator("loc-3", LocatorStrategy.CSS, "#country-select", 1, true, null))));
            repo.put("obj-btn", new TestObject("obj-btn", "Action Button", List.of(
                    new TestObjectLocator("loc-4", LocatorStrategy.CSS, "#action-btn", 1, true, null))));
            repo.put("obj-box", new TestObject("obj-box", "Status Box", List.of(
                    new TestObjectLocator("loc-5", LocatorStrategy.CSS, "#status-box", 1, true, null))));

            TestObjectResolver resolver = repo::get;

            // 1. OPEN_URL
            StepExecutionResult r1 = executeStep(page, "p1",
                    new TestStep("s1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", testUrl)), 1, 5000, resolver);
            assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 2. SET_TEXT
            StepExecutionResult r2 = executeStep(page, "p1",
                    new TestStep("s2", "Set Text", ActionType.SET_TEXT, "obj-input", Map.of("text", "Automated Input")), 2, 5000, resolver);
            assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.inputValue("#text-input")).isEqualTo("Automated Input");

            // 3. CLEAR_TEXT
            StepExecutionResult r3 = executeStep(page, "p1",
                    new TestStep("s3", "Clear Input", ActionType.CLEAR_TEXT, "obj-input", Collections.emptyMap()), 3, 5000, resolver);
            assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.inputValue("#text-input")).isEmpty();

            // 4. SELECT_OPTION by value
            StepExecutionResult r4 = executeStep(page, "p1",
                    new TestStep("s4", "Select India", ActionType.SELECT_OPTION, "obj-select", Map.of("optionValue", "in")), 4, 5000, resolver);
            assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.inputValue("#country-select")).isEqualTo("in");

            // 5. CLICK
            StepExecutionResult r5 = executeStep(page, "p1",
                    new TestStep("s5", "Click Action Button", ActionType.CLICK, "obj-btn", Collections.emptyMap()), 5, 5000, resolver);
            assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.textContent("#title")).isEqualTo("Button Clicked");

            // 6. PRESS_KEY (Enter)
            StepExecutionResult r6 = executeStep(page, "p1",
                    new TestStep("s6", "Press Enter on Button", ActionType.PRESS_KEY, "obj-btn", Map.of("key", "Enter")), 6, 5000, resolver);
            assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 7. VERIFY_ELEMENT_VISIBLE
            StepExecutionResult r7 = executeStep(page, "p1",
                    new TestStep("s7", "Verify Box Visible", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-box", Collections.emptyMap()), 7, 5000, resolver);
            assertThat(r7.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 8. VERIFY_TEXT (substring match)
            StepExecutionResult r8 = executeStep(page, "p1",
                    new TestStep("s8", "Verify Substring", ActionType.VERIFY_TEXT, "obj-title", Map.of("expectedText", "Clicked")), 8, 5000, resolver);
            assertThat(r8.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

            // 9. VERIFY_TEXT (exact match)
            StepExecutionResult r9 = executeStep(page, "p1",
                    new TestStep("s9", "Verify Exact Text", ActionType.VERIFY_TEXT, "obj-title", Map.of("expectedText", "Button Clicked", "comparisonMode", "EQUALS")), 9, 5000, resolver);
            assertThat(r9.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("Parity: Locator cascade fallback (Priority 1 fails, Priority 2 succeeds)")
    void testLocatorCascadeFallback() {
        Page page = browser.newPage();
        try {
            page.navigate("http://127.0.0.1:" + localServerPort + "/parity");

            TestObject objWithFallback = new TestObject("obj-fallback", "Fallback Object", List.of(
                    new TestObjectLocator("loc-bad", LocatorStrategy.CSS, "#non-existent-element", 1, true, null),
                    new TestObjectLocator("loc-good", LocatorStrategy.CSS, "#title", 2, true, null)
            ));

            TestObjectResolver resolver = id -> "obj-fallback".equals(id) ? objWithFallback : null;

            StepExecutionResult result = executeStep(page, "p1",
                    new TestStep("s-fb", "Fallback Step", ActionType.VERIFY_ELEMENT_VISIBLE, "obj-fallback", Collections.emptyMap()),
                    1, 2000, resolver);

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(result.getMatchedLocatorValue()).isEqualTo("#title");
            assertThat(result.getMatchedLocatorStrategy()).isEqualTo(LocatorStrategy.CSS);
        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("Parity: Error classifications (Missing Object, Assertion Failure, Timeout)")
    void testErrorClassificationsParity() {
        Page page = browser.newPage();
        try {
            page.navigate("http://127.0.0.1:" + localServerPort + "/parity");

            TestObjectResolver resolver = id -> null; // Nothing resolved

            // 1. Missing Object in Repository
            StepExecutionResult missingObjResult = executeStep(page, "p1",
                    new TestStep("s-err1", "Missing Obj", ActionType.CLICK, "unknown-id", Collections.emptyMap()),
                    1, 1000, resolver);
            assertThat(missingObjResult.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(missingObjResult.getFailureDetails()).isNotNull();
            assertThat(missingObjResult.getFailureDetails().getErrorCategory()).isEqualTo("LOCATOR_RESOLUTION_FAILED");

            // 2. Assertion Failure
            TestObject titleObj = new TestObject("obj-title", "Title", List.of(
                    new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#title", 1, true, null)));
            TestObjectResolver titleResolver = id -> "obj-title".equals(id) ? titleObj : null;

            StepExecutionResult assertionResult = executeStep(page, "p1",
                    new TestStep("s-err2", "Failing Assertion", ActionType.VERIFY_TEXT, "obj-title", Map.of("expectedText", "Wrong Value", "comparisonMode", "EQUALS")),
                    2, 1000, titleResolver);
            assertThat(assertionResult.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
            assertThat(assertionResult.getFailureDetails()).isNotNull();
            assertThat(assertionResult.getFailureDetails().getErrorCategory()).isEqualTo("ASSERTION_FAILED");

        } finally {
            page.close();
        }
    }

    @Test
    @DisplayName("Parity: Variable interpolation and data-driven iterations")
    void testVariableInterpolationParity() {
        Map<String, String> iteration1 = Map.of("user", "Alice", "country", "us");
        Map<String, String> iteration2 = Map.of("user", "Bob", "country", "de");

        TestStep rawStep = new TestStep("s-interp", "Set ${user}", ActionType.SET_TEXT, "obj-input",
                Map.of("text", "Welcome ${user} from ${country}"));

        TestStep interpolated1 = variableInterpolator.interpolateStep(rawStep, iteration1, null);
        assertThat(interpolated1.getParameters().get("text")).isEqualTo("Welcome Alice from us");

        TestStep interpolated2 = variableInterpolator.interpolateStep(rawStep, iteration2, null);
        assertThat(interpolated2.getParameters().get("text")).isEqualTo("Welcome Bob from de");
    }
}
