package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.*;
import com.openautomate.service.execution.advanced.exceptions.*;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class AdvancedElementDispatcherTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private AdvancedElementStrategyRegistry strategyRegistry;
    private AdvancedElementDispatcher dispatcher;
    private BrowserSessionContext sessionContext;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/classification", exchange -> serveFixture(exchange, "fixtures/advanced/classification-test.html"));
        server.createContext("/shadow", exchange -> serveFixture(exchange, "fixtures/advanced/shadow-dom-test.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        locatorResolver = new PlaywrightLocatorResolver();
        strategyRegistry = new AdvancedElementStrategyRegistry();
        dispatcher = new AdvancedElementDispatcher(locatorResolver, strategyRegistry);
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
        sessionContext = new BrowserSessionContext(page);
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

    private TestObjectResolver createResolver(Map<String, String> objectSelectors) {
        return objectId -> {
            String sel = objectSelectors.getOrDefault(objectId, "#" + objectId);
            TestObject to = new TestObject();
            to.setId(objectId);
            to.setName(objectId);
            to.setLocators(List.of(new TestObjectLocator(null, LocatorStrategy.CSS, sel, 1, true, false)));
            return to;
        };
    }

    @Test
    @DisplayName("B1-DISP-01: Dispatch all nine Phase 9 ActionTypes successfully")
    void testDispatchAllNineActions() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of(
                "editor", "#rich-editor",
                "combobox", "#aria-combobox-trigger",
                "date", "#input-date",
                "slider", "#input-range",
                "table", "#test-table",
                "tree", "#aria-tree",
                "item", "#tree-node-1-1",
                "virtual", "#virtual-container"
        ));

        // 1. SET_CONTENTEDITABLE_TEXT
        TestStep s1 = new TestStep("s1", "Rich Text", ActionType.SET_CONTENTEDITABLE_TEXT, "editor",
                Map.of("mode", "REPLACE", "text", "Updated content"));
        StepExecutionResult r1 = new StepExecutionResult("s1", 1, "s1", ActionType.SET_CONTENTEDITABLE_TEXT);
        dispatcher.dispatch(sessionContext, "p1", s1, 1, r1, 3000, resolver);
        assertThat(r1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 2. FORMAT_RICH_TEXT
        TestStep s2 = new TestStep("s2", "Format", ActionType.FORMAT_RICH_TEXT, "editor",
                Map.of("command", "BOLD"));
        StepExecutionResult r2 = new StepExecutionResult("s2", 2, "s2", ActionType.FORMAT_RICH_TEXT);
        dispatcher.dispatch(sessionContext, "p1", s2, 2, r2, 3000, resolver);
        assertThat(r2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 3. SELECT_COMBOBOX_OPTION
        TestStep s3 = new TestStep("s3", "Combobox", ActionType.SELECT_COMBOBOX_OPTION, "combobox",
                Map.of("selectionMode", "SINGLE", "optionText", "United States"));
        StepExecutionResult r3 = new StepExecutionResult("s3", 3, "s3", ActionType.SELECT_COMBOBOX_OPTION);
        dispatcher.dispatch(sessionContext, "p1", s3, 3, r3, 3000, resolver);
        assertThat(r3.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 4. SELECT_CALENDAR_DATE
        TestStep s4 = new TestStep("s4", "Calendar", ActionType.SELECT_CALENDAR_DATE, "date",
                Map.of("date", "2026-12-25"));
        StepExecutionResult r4 = new StepExecutionResult("s4", 4, "s4", ActionType.SELECT_CALENDAR_DATE);
        dispatcher.dispatch(sessionContext, "p1", s4, 4, r4, 3000, resolver);
        assertThat(r4.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 5. SET_SLIDER_VALUE
        TestStep s5 = new TestStep("s5", "Slider", ActionType.SET_SLIDER_VALUE, "slider",
                Map.of("value", 80.0));
        StepExecutionResult r5 = new StepExecutionResult("s5", 5, "s5", ActionType.SET_SLIDER_VALUE);
        dispatcher.dispatch(sessionContext, "p1", s5, 5, r5, 3000, resolver);
        assertThat(r5.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 6. INTERACT_TABLE_CELL
        TestStep s6 = new TestStep("s6", "Table", ActionType.INTERACT_TABLE_CELL, "table",
                Map.of("rowIndex", 0, "columnIndex", 1, "operation", "CLICK"));
        StepExecutionResult r6 = new StepExecutionResult("s6", 6, "s6", ActionType.INTERACT_TABLE_CELL);
        dispatcher.dispatch(sessionContext, "p1", s6, 6, r6, 3000, resolver);
        assertThat(r6.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 7. EXPAND_TREE_NODE
        TestStep s7 = new TestStep("s7", "Expand Tree", ActionType.EXPAND_TREE_NODE, "tree",
                Map.of("nodePath", List.of("Folder A")));
        StepExecutionResult r7 = new StepExecutionResult("s7", 7, "s7", ActionType.EXPAND_TREE_NODE);
        dispatcher.dispatch(sessionContext, "p1", s7, 7, r7, 3000, resolver);
        assertThat(r7.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 8. SELECT_TREE_NODE
        TestStep s8 = new TestStep("s8", "Select Tree", ActionType.SELECT_TREE_NODE, "tree",
                Map.of("nodePath", List.of("Folder A", "File A1")));
        StepExecutionResult r8 = new StepExecutionResult("s8", 8, "s8", ActionType.SELECT_TREE_NODE);
        dispatcher.dispatch(sessionContext, "p1", s8, 8, r8, 3000, resolver);
        assertThat(r8.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // 9. SCROLL_TO_VIRTUAL_ITEM
        TestStep s9 = new TestStep("s9", "Scroll Virtual", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual",
                Map.of("targetText", "Submit Button", "direction", "DOWN"));
        StepExecutionResult r9 = new StepExecutionResult("s9", 9, "s9", ActionType.SCROLL_TO_VIRTUAL_ITEM);
        dispatcher.dispatch(sessionContext, "p1", s9, 9, r9, 3000, resolver);
        assertThat(r9.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("B1-DISP-02: Target element disabled throws ElementNotInteractableException")
    void testDisabledElementThrows() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of("disabled", "#input-disabled"));

        TestStep step = new TestStep("s-dis", "Disabled", ActionType.SET_SLIDER_VALUE, "disabled", Map.of("value", 10.0));
        StepExecutionResult result = new StepExecutionResult("s-dis", 1, "s", ActionType.SET_SLIDER_VALUE);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "p1", step, 1, result, 3000, resolver))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("is disabled and cannot be interacted with");
    }

    @Test
    @DisplayName("B1-DISP-03: Target element readonly throws ElementNotInteractableException")
    void testReadonlyElementThrows() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of("readonly", "#input-readonly"));

        TestStep step = new TestStep("s-ro", "Readonly", ActionType.SET_CONTENTEDITABLE_TEXT, "readonly",
                Map.of("mode", "REPLACE", "text", "new text"));
        StepExecutionResult result = new StepExecutionResult("s-ro", 1, "s", ActionType.SET_CONTENTEDITABLE_TEXT);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "p1", step, 1, result, 3000, resolver))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("is read-only and cannot accept input");
    }

    @Test
    @DisplayName("B1-DISP-04: Non-contenteditable element for rich text action throws ElementNotInteractableException")
    void testNotContenteditableThrows() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of("table", "#test-table"));

        TestStep step = new TestStep("s-nce", "Not CE", ActionType.SET_CONTENTEDITABLE_TEXT, "table",
                Map.of("mode", "REPLACE", "text", "new text"));
        StepExecutionResult result = new StepExecutionResult("s-nce", 1, "s", ActionType.SET_CONTENTEDITABLE_TEXT);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "p1", step, 1, result, 3000, resolver))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("is not a contenteditable element or rich text editor root");
    }

    @Test
    @DisplayName("B1-DISP-05: Slider value out of bounds throws SliderOutOfBoundsException")
    void testSliderOutOfBoundsThrows() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of("slider", "#input-range")); // min: 10, max: 200

        TestStep stepUnder = new TestStep("s-under", "Slider", ActionType.SET_SLIDER_VALUE, "slider", Map.of("value", 5.0));
        StepExecutionResult rUnder = new StepExecutionResult("s-under", 1, "s", ActionType.SET_SLIDER_VALUE);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "p1", stepUnder, 1, rUnder, 3000, resolver))
                .isInstanceOf(SliderOutOfBoundsException.class)
                .hasMessageContaining("less than minimum 10.0");

        TestStep stepOver = new TestStep("s-over", "Slider", ActionType.SET_SLIDER_VALUE, "slider", Map.of("value", 250.0));
        StepExecutionResult rOver = new StepExecutionResult("s-over", 2, "s", ActionType.SET_SLIDER_VALUE);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "p1", stepOver, 2, rOver, 3000, resolver))
                .isInstanceOf(SliderOutOfBoundsException.class)
                .hasMessageContaining("greater than maximum 200.0");
    }

    @Test
    @DisplayName("B1-DISP-06: Combobox option not found throws OptionNotFoundException")
    void testComboboxOptionNotFoundThrows() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of("combobox", "#aria-combobox-trigger"));

        TestStep step = new TestStep("s-opt", "Combobox", ActionType.SELECT_COMBOBOX_OPTION, "combobox",
                Map.of("selectionMode", "SINGLE", "optionText", "NonExistentCountry"));
        StepExecutionResult result = new StepExecutionResult("s-opt", 1, "s", ActionType.SELECT_COMBOBOX_OPTION);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "p1", step, 1, result, 3000, resolver))
                .isInstanceOf(OptionNotFoundException.class)
                .hasMessageContaining("Option 'NonExistentCountry' could not be found");
    }

    @Test
    @DisplayName("B1-DISP-07: Virtualized item not found throws VirtualizedItemNotFoundException")
    void testVirtualizedItemNotFoundThrows() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of("virtual", "#virtual-container"));

        TestStep step = new TestStep("s-virt", "Virtual", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual",
                Map.of("targetText", "Missing Item 999", "direction", "DOWN"));
        StepExecutionResult result = new StepExecutionResult("s-virt", 1, "s", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "p1", step, 1, result, 3000, resolver))
                .isInstanceOf(VirtualizedItemNotFoundException.class)
                .hasMessageContaining("Missing Item 999");
    }

    @Test
    @DisplayName("B1-DISP-08: Strategy registry priority resolution resolves W3C ARIA before Behavioral")
    void testStrategyPriorityResolution() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of("cell", "#td-user"));

        AtomicBoolean ariaExecuted = new AtomicBoolean(false);
        AtomicBoolean behavioralExecuted = new AtomicBoolean(false);

        // Register behavioral strategy
        strategyRegistry.register(new AdvancedElementStrategy() {
            @Override
            public ActionType getSupportedAction() {
                return ActionType.INTERACT_TABLE_CELL;
            }

            @Override
            public StrategyPriority getPriority() {
                return StrategyPriority.BEHAVIORAL_SYNTHETIC;
            }

            @Override
            public boolean canHandle(ElementClassification classification, StrategyExecutionContext context) {
                return true;
            }

            @Override
            public StepExecutionResult execute(StrategyExecutionContext context) {
                behavioralExecuted.set(true);
                context.result().setStatus(StepExecutionStatus.PASSED);
                return context.result();
            }
        });

        // Register W3C ARIA strategy
        strategyRegistry.register(new AdvancedElementStrategy() {
            @Override
            public ActionType getSupportedAction() {
                return ActionType.INTERACT_TABLE_CELL;
            }

            @Override
            public StrategyPriority getPriority() {
                return StrategyPriority.W3C_ARIA;
            }

            @Override
            public boolean canHandle(ElementClassification classification, StrategyExecutionContext context) {
                return true;
            }

            @Override
            public StepExecutionResult execute(StrategyExecutionContext context) {
                ariaExecuted.set(true);
                context.result().setStatus(StepExecutionStatus.PASSED);
                return context.result();
            }
        });

        TestStep step = new TestStep("s-strat", "Table Strategy", ActionType.INTERACT_TABLE_CELL, "cell",
                Map.of("rowIndex", 0, "columnHeader", "Name"));
        StepExecutionResult result = new StepExecutionResult("s-strat", 1, "s", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "p1", step, 1, result, 3000, resolver);

        assertThat(ariaExecuted.get()).isTrue();
        assertThat(behavioralExecuted.get()).isFalse();
    }

    @Test
    @DisplayName("B1-DISP-09: Cooperative cancellation aborts step before execution")
    void testCancellationTokenAborts() {
        page.navigate("http://127.0.0.1:" + port + "/classification");
        TestObjectResolver resolver = createResolver(Map.of("editor", "#rich-editor"));

        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s-canc", "Cancelled", ActionType.SET_CONTENTEDITABLE_TEXT, "editor",
                Map.of("mode", "REPLACE", "text", "Aborted"));
        StepExecutionResult result = new StepExecutionResult("s-canc", 1, "s", ActionType.SET_CONTENTEDITABLE_TEXT);

        StepExecutionResult r = dispatcher.dispatch(sessionContext, "p1", step, 1, result, 3000, resolver);
        assertThat(r.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
        assertThat(r.getErrorMessage()).contains("Execution was cancelled");
    }
}
