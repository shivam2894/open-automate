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
 * Cross-Browser Integration Suite verifying Phase 9 Stage B4 handlers across
 * Chromium, Firefox, and WebKit browser engines.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class CrossBrowserStageB4IntegrationTest {

    private Playwright playwright;
    private final Map<BrowserEngine, Browser> browsers = new EnumMap<>(BrowserEngine.class);
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/table", exchange -> serveFixture(exchange, "fixtures/advanced/table-grid-widget.html"));
        server.createContext("/tree", exchange -> serveFixture(exchange, "fixtures/advanced/tree-widget.html"));
        server.createContext("/virtual", exchange -> serveFixture(exchange, "fixtures/advanced/virtual-list-widget.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        for (BrowserEngine engine : BrowserEngine.values()) {
            BrowserType browserType = engine.resolveBrowserType(playwright);
            browsers.put(engine, browserType.launch(new BrowserType.LaunchOptions().setHeadless(true)));
        }

        locatorResolver = new PlaywrightLocatorResolver();
        AdvancedElementStrategyRegistry registry = new AdvancedElementStrategyRegistry(List.of(
                new TableGridStrategyHandler(),
                new TreeExpandStrategyHandler(),
                new TreeSelectStrategyHandler(),
                new VirtualizedListStrategyHandler()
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

    private StepExecutionResult executeOnEngine(BrowserEngine engine, String pagePath, TestStep step, String selector, String objectName) {
        Browser browser = browsers.get(engine);
        assertThat(browser).as("Browser for " + engine + " must be initialized").isNotNull();

        BrowserContext context = browser.newContext();
        Page page = context.newPage();
        try {
            page.navigate("http://127.0.0.1:" + port + pagePath);
            BrowserSessionContext sessionContext = new BrowserSessionContext(page);
            StepExecutionResult result = new StepExecutionResult(step.getId(), 1, step.getName(), step.getAction());

            return dispatcher.dispatch(
                    sessionContext,
                    "proj-xb",
                    step,
                    1,
                    result,
                    10000,
                    objectId -> new TestObject(objectId, objectName, List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, selector, 1, true, null)))
            );
        } finally {
            context.close();
        }
    }

    @ParameterizedTest
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-B4-01: Table Cell Click by row predicate and column header across engines")
    void testTableClickCell(BrowserEngine engine) {
        TestStep step = new TestStep("step-tbl-click", "Click Table Cell", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowMatchColumn", "User", "rowMatchValue", "Bob Jones", "columnHeader", "Status", "operation", "CLICK"));

        StepExecutionResult res = executeOnEngine(engine, "/table", step, "#users-table", "Users Table");
        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @ParameterizedTest
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-B4-02: Table Cell Inline Edit and Commit across engines")
    void testTableEditCell(BrowserEngine engine) {
        TestStep step = new TestStep("step-tbl-edit", "Edit Table Cell", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowMatchColumn", "User", "rowMatchValue", "Alice Smith", "columnHeader", "Role", "operation", "SET_VALUE", "cellValue", "LeadAdmin", "commitMode", "ENTER"));

        StepExecutionResult res = executeOnEngine(engine, "/table", step, "#users-table", "Users Table");
        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @ParameterizedTest
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-B4-03: Tree Node Expansion across engines")
    void testTreeExpand(BrowserEngine engine) {
        TestStep step = new TestStep("step-tree-exp", "Expand Work", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "Work"), "desiredState", "EXPAND"));

        StepExecutionResult res = executeOnEngine(engine, "/tree", step, "#file-system-tree", "File System Tree");
        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @ParameterizedTest
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-B4-04: Tree Node Selection across engines")
    void testTreeSelect(BrowserEngine engine) {
        TestStep step = new TestStep("step-tree-sel", "Select Report", ActionType.SELECT_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "Work", "Report.pdf"), "selectionMode", "SELECT"));

        StepExecutionResult res = executeOnEngine(engine, "/tree", step, "#file-system-tree", "File System Tree");
        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @ParameterizedTest
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-B4-05: Virtualized Item Scrolling across engines")
    void testScrollToVirtualItem(BrowserEngine engine) {
        TestStep step = new TestStep("step-virt-scroll", "Scroll to Item #25", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #25", "direction", "DOWN", "scrollDelta", 350, "maxScrollIterations", 25));

        StepExecutionResult res = executeOnEngine(engine, "/virtual", step, "#virtual-container", "Virtual Container");
        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @ParameterizedTest
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-B4-06: Tree expansion using dedicated expander without triggering action button across engines")
    void testTreeExpandWithDedicatedExpander(BrowserEngine engine) {
        TestStep step = new TestStep("step-tree-exp-ded", "Expand Projects", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Projects"), "desiredState", "EXPAND"));

        StepExecutionResult res = executeOnEngine(engine, "/tree", step, "#file-system-tree", "File System Tree");
        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @ParameterizedTest
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-B4-07: Nested scrolling and final viewport visibility across engines")
    void testNestedScrollAndVisibility(BrowserEngine engine) {
        TestStep step = new TestStep("step-nested-scroll", "Nested Scroll", ActionType.SCROLL_TO_VIRTUAL_ITEM, "nested-inner",
                Map.of("targetText", "Nested Target Item", "direction", "DOWN", "scrollDelta", 200));

        StepExecutionResult res = executeOnEngine(engine, "/virtual", step, "#nested-inner-container", "Nested Inner Container");
        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }
}
