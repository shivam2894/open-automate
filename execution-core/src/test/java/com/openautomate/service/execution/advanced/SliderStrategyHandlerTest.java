package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.advanced.exceptions.SliderOutOfBoundsException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class SliderStrategyHandlerTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private SliderStrategyHandler handler;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/slider", exchange -> serveFixture(exchange, "fixtures/advanced/slider-controls.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        locatorResolver = new PlaywrightLocatorResolver();
        handler = new SliderStrategyHandler();
        AdvancedElementStrategyRegistry registry = new AdvancedElementStrategyRegistry(List.of(handler));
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

    @BeforeEach
    void setup() {
        page = browser.newPage();
        page.navigate("http://127.0.0.1:" + port + "/slider");
    }

    @AfterEach
    void teardown() {
        if (page != null) {
            page.close();
        }
    }

    @AfterAll
    void teardownAll() {
        if (browser != null) {
            browser.close();
        }
        if (playwright != null) {
            playwright.close();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    private StepExecutionResult executeStep(TestStep step, String selector, String objectName) {
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        StepExecutionResult result = new StepExecutionResult(step.getId(), 1, step.getName(), step.getAction());
        return dispatcher.dispatch(
                sessionContext,
                "proj-1",
                step,
                1,
                result,
                5000,
                objectId -> new TestObject(objectId, objectName, List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, selector, 1, true, null)))
        );
    }

    @Test
    @DisplayName("B2-SL-01: Set value on native HTML5 <input type='range'>")
    void testSetNativeRangeValue() {
        TestStep step = new TestStep("s1", "Set Native Slider", ActionType.SET_SLIDER_VALUE, "obj-range",
                Map.of("value", 65.0, "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#native-range", "Native Range");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(Double.parseDouble(page.locator("#native-range").inputValue())).isEqualTo(65.0);
        assertThat(page.locator("#native-val").innerText()).isEqualTo("65");
    }

    @Test
    @DisplayName("B2-SL-02: Set value on custom horizontal ARIA slider with keyboard/drag auto mode")
    void testSetCustomHorizontalSlider() {
        TestStep step = new TestStep("s2", "Set Volume", ActionType.SET_SLIDER_VALUE, "obj-h-slider",
                Map.of("value", 120.0, "interactionMode", "KEYBOARD"));

        StepExecutionResult res = executeStep(step, "#custom-h-handle", "Horizontal Volume Slider");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(Double.parseDouble(page.locator("#custom-h-handle").getAttribute("aria-valuenow"))).isEqualTo(120.0);
        assertThat(page.locator("#custom-h-val").innerText()).isEqualTo("120");
    }

    @Test
    @DisplayName("B2-SL-03: Set value on custom vertical ARIA slider")
    void testSetCustomVerticalSlider() {
        TestStep step = new TestStep("s3", "Set Brightness", ActionType.SET_SLIDER_VALUE, "obj-v-slider",
                Map.of("value", 75.0, "interactionMode", "KEYBOARD"));

        StepExecutionResult res = executeStep(step, "#custom-v-handle", "Vertical Brightness Slider");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(Double.parseDouble(page.locator("#custom-v-handle").getAttribute("aria-valuenow"))).isEqualTo(75.0);
        assertThat(page.locator("#custom-v-val").innerText()).isEqualTo("75");
    }

    @Test
    @DisplayName("B2-SL-04: Dual-handle slider adjusts START / MIN thumb correctly")
    void testDualHandleAdjustStart() {
        TestStep step = new TestStep("s4", "Set Price Min", ActionType.SET_SLIDER_VALUE, "obj-dual",
                Map.of("value", 35.0, "handle", "START", "interactionMode", "KEYBOARD"));

        StepExecutionResult res = executeStep(step, "#dual-range-container", "Dual Price Slider");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(Double.parseDouble(page.locator("#dual-thumb-min").getAttribute("aria-valuenow"))).isEqualTo(35.0);
        assertThat(page.locator("#dual-min-val").innerText()).isEqualTo("35");
    }

    @Test
    @DisplayName("B2-SL-05: Dual-handle slider adjusts END / MAX thumb correctly")
    void testDualHandleAdjustEnd() {
        TestStep step = new TestStep("s5", "Set Price Max", ActionType.SET_SLIDER_VALUE, "obj-dual",
                Map.of("value", 90.0, "handle", "END", "interactionMode", "KEYBOARD"));

        StepExecutionResult res = executeStep(step, "#dual-range-container", "Dual Price Slider");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(Double.parseDouble(page.locator("#dual-thumb-max").getAttribute("aria-valuenow"))).isEqualTo(90.0);
        assertThat(page.locator("#dual-max-val").innerText()).isEqualTo("90");
    }

    @Test
    @DisplayName("B2-SL-06: Value below minimum throws typed SliderOutOfBoundsException [SLIDER_OUT_OF_BOUNDS]")
    void testValueBelowMinThrowsException() {
        TestStep step = new TestStep("s6", "Underflow Slider", ActionType.SET_SLIDER_VALUE, "obj-h-slider",
                Map.of("value", -10.0));

        assertThatThrownBy(() -> executeStep(step, "#custom-h-handle", "Horizontal Volume Slider"))
                .isInstanceOf(SliderOutOfBoundsException.class)
                .hasMessageContaining("[SLIDER_OUT_OF_BOUNDS]");
    }

    @Test
    @DisplayName("B2-SL-07: Value above maximum throws typed SliderOutOfBoundsException [SLIDER_OUT_OF_BOUNDS]")
    void testValueAboveMaxThrowsException() {
        TestStep step = new TestStep("s7", "Overflow Slider", ActionType.SET_SLIDER_VALUE, "obj-h-slider",
                Map.of("value", 250.0));

        assertThatThrownBy(() -> executeStep(step, "#custom-h-handle", "Horizontal Volume Slider"))
                .isInstanceOf(SliderOutOfBoundsException.class)
                .hasMessageContaining("[SLIDER_OUT_OF_BOUNDS]");
    }

    @Test
    @DisplayName("B2-SL-08: Dual-handle crossing constraint throws SliderOutOfBoundsException [SLIDER_HANDLE_CROSSING_VIOLATION]")
    void testDualHandleCrossingConstraint() {
        // Current: min=20, max=80. Setting min to 85 should fail!
        TestStep step = new TestStep("s8", "Cross Slider", ActionType.SET_SLIDER_VALUE, "obj-dual",
                Map.of("value", 85.0, "handle", "START"));

        assertThatThrownBy(() -> executeStep(step, "#dual-range-container", "Dual Price Slider"))
                .isInstanceOf(SliderOutOfBoundsException.class)
                .hasMessageContaining("[SLIDER_HANDLE_CROSSING_VIOLATION]");
    }

    @Test
    @DisplayName("B2-SL-09: Cooperative cancellation before execution returns CANCELLED")
    void testCooperativeCancellation() {
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s9", "Cancel Slider", ActionType.SET_SLIDER_VALUE, "obj-range",
                Map.of("value", 50.0));
        StepExecutionResult result = new StepExecutionResult("s9", 1, "Cancel Slider", ActionType.SET_SLIDER_VALUE);

        StepExecutionResult res = dispatcher.dispatch(
                sessionContext,
                "proj-1",
                step,
                1,
                result,
                5000,
                objectId -> new TestObject(objectId, "Range", List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#native-range", 1, true, null)))
        );

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }
}
