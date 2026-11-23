package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Cross-Browser Integration Suite verifying Stage B2 Combobox and Slider handlers across
 * Chromium, Firefox, and WebKit browser engines to complete the 27-combination parity matrix.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class CrossBrowserStageB7ParityIntegrationTest {

    private Playwright playwright;
    private final Map<BrowserEngine, Browser> browsers = new EnumMap<>(BrowserEngine.class);
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/combobox", exchange -> serveFixture(exchange, "fixtures/advanced/aria-combobox.html"));
        server.createContext("/slider", exchange -> serveFixture(exchange, "fixtures/advanced/slider-controls.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        for (BrowserEngine engine : BrowserEngine.values()) {
            BrowserType browserType = engine.resolveBrowserType(playwright);
            browsers.put(engine, browserType.launch(new BrowserType.LaunchOptions().setHeadless(true)));
        }

        locatorResolver = new PlaywrightLocatorResolver();
        AdvancedElementStrategyRegistry registry = new AdvancedElementStrategyRegistry(List.of(
                new ComboboxStrategyHandler(),
                new SliderStrategyHandler()
        ));
        dispatcher = new AdvancedElementDispatcher(locatorResolver, registry);
    }

    private void serveFixture(com.sun.net.httpserver.HttpExchange exchange, String fixturePath) throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(fixturePath)) {
            if (is == null) {
                byte[] notFound = "Fixture not found".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, notFound.length);
                exchange.getResponseBody().write(notFound);
                exchange.close();
                return;
            }
            byte[] bytes = is.readAllBytes();
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }
    }

    @AfterAll
    void teardownAll() {
        for (Browser browser : browsers.values()) {
            if (browser != null) {
                browser.close();
            }
        }
        if (playwright != null) {
            playwright.close();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    private StepExecutionResult executeStep(Page page, TestStep step, String selector, String objectName) {
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        StepExecutionResult result = new StepExecutionResult(step.getId(), 1, step.getName(), step.getAction());
        return dispatcher.dispatch(
                sessionContext,
                "proj-b7-parity",
                step,
                1,
                result,
                10000,
                objectId -> new TestObject(objectId, objectName, List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, selector, 1, true, null)))
        );
    }

    // ==========================================
    // 1. SELECT_COMBOBOX_OPTION Tests
    // ==========================================

    @ParameterizedTest(name = "[{index}] {0} - Combobox Option Selection by Text")
    @EnumSource(BrowserEngine.class)
    @DisplayName("Stage B7 Cross-Browser: SELECT_COMBOBOX_OPTION by text across engines")
    void testSelectComboboxOptionByText(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/combobox");

            TestStep step = new TestStep("step-cb-text", "Select Germany", ActionType.SELECT_COMBOBOX_OPTION, "obj-cb",
                    Map.of("optionText", "Germany"));

            StepExecutionResult result = executeStep(page, step, "#w3c-cb-input", "Country Combobox");

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#opt-de").getAttribute("aria-selected")).isEqualTo("true");
            assertThat(page.locator("#w3c-cb-input").inputValue()).isEqualTo("Germany");
        }
    }

    @ParameterizedTest(name = "[{index}] {0} - Combobox Option Selection by Index")
    @EnumSource(BrowserEngine.class)
    @DisplayName("Stage B7 Cross-Browser: SELECT_COMBOBOX_OPTION by index across engines")
    void testSelectComboboxOptionByIndex(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/combobox");

            TestStep step = new TestStep("step-cb-idx", "Select Option by Index 4 (India)", ActionType.SELECT_COMBOBOX_OPTION, "obj-cb",
                    Map.of("optionIndex", 4));

            StepExecutionResult result = executeStep(page, step, "#w3c-cb-input", "Country Combobox");

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#opt-in").getAttribute("aria-selected")).isEqualTo("true");
            assertThat(page.locator("#w3c-cb-input").inputValue()).isEqualTo("India");
        }
    }

    @ParameterizedTest(name = "[{index}] {0} - Searchable Autocomplete Combobox")
    @EnumSource(BrowserEngine.class)
    @DisplayName("Stage B7 Cross-Browser: SELECT_COMBOBOX_OPTION with search filter across engines")
    void testSearchableCombobox(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/combobox");

            TestStep step = new TestStep("step-search-cb", "Select Blueberry", ActionType.SELECT_COMBOBOX_OPTION, "obj-search-cb",
                    Map.of("searchQuery", "Blue", "optionText", "Blueberry"));

            StepExecutionResult result = executeStep(page, step, "#search-input", "Search Fruit Combobox");

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#fruit-blueberry").getAttribute("aria-selected")).isEqualTo("true");
        }
    }

    // ==========================================
    // 2. SET_SLIDER_VALUE Tests
    // ==========================================

    @ParameterizedTest(name = "[{index}] {0} - Native HTML5 Range Slider")
    @EnumSource(BrowserEngine.class)
    @DisplayName("Stage B7 Cross-Browser: SET_SLIDER_VALUE native range input across engines")
    void testNativeRangeSlider(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/slider");

            TestStep step = new TestStep("step-range", "Set Range to 75", ActionType.SET_SLIDER_VALUE, "obj-range",
                    Map.of("value", 75, "tolerance", 0.0));

            StepExecutionResult result = executeStep(page, step, "#native-range", "Native Slider");

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(Double.parseDouble(page.locator("#native-range").inputValue())).isEqualTo(75.0);
            assertThat(page.locator("#native-val").innerText().trim()).isEqualTo("75");
        }
    }

    @ParameterizedTest(name = "[{index}] {0} - Custom Horizontal ARIA Slider")
    @EnumSource(BrowserEngine.class)
    @DisplayName("Stage B7 Cross-Browser: SET_SLIDER_VALUE custom ARIA slider across engines")
    void testCustomHorizontalSlider(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/slider");

            TestStep step = new TestStep("step-aria-slider", "Set ARIA Slider to 120", ActionType.SET_SLIDER_VALUE, "obj-aria-slider",
                    Map.of("value", 120.0, "interactionMode", "KEYBOARD", "tolerance", 5.0));

            StepExecutionResult result = executeStep(page, step, "#custom-h-handle", "Horizontal Volume Slider");

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            double actualVal = Double.parseDouble(page.locator("#custom-h-handle").getAttribute("aria-valuenow"));
            assertThat(actualVal).isBetween(115.0, 125.0);
            assertThat(page.locator("#custom-h-val").innerText().trim()).isEqualTo("120");
        }
    }

    @ParameterizedTest(name = "[{index}] {0} - Dual-Handle Range Slider")
    @EnumSource(BrowserEngine.class)
    @DisplayName("Stage B7 Cross-Browser: SET_SLIDER_VALUE dual handle slider across engines")
    void testDualHandleSlider(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/slider");

            TestStep step = new TestStep("step-dual-slider", "Set Max Handle to 90", ActionType.SET_SLIDER_VALUE, "obj-dual-slider",
                    Map.of("value", 90, "handle", "MAX", "tolerance", 10.0));

            StepExecutionResult result = executeStep(page, step, "#dual-range-container", "Dual Range Slider");

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            double actualMax = Double.parseDouble(page.locator("#dual-thumb-max").getAttribute("aria-valuenow"));
            assertThat(actualMax).isBetween(80.0, 100.0);
        }
    }
}
