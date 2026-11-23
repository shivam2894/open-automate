package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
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
import com.openautomate.service.execution.advanced.exceptions.VirtualizedItemNotFoundException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class VirtualizedListStrategyHandlerTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private VirtualizedListStrategyHandler handler;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/virtual", exchange -> serveFixture(exchange, "fixtures/advanced/virtual-list-widget.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        locatorResolver = new PlaywrightLocatorResolver();
        handler = new VirtualizedListStrategyHandler();
        AdvancedElementStrategyRegistry registry = new AdvancedElementStrategyRegistry(List.of(handler));
        dispatcher = new AdvancedElementDispatcher(locatorResolver, registry);
    }

    @AfterAll
    void teardownAll() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
        if (server != null) server.stop(0);
    }

    @BeforeEach
    void setupPage() {
        page = browser.newPage();
        page.navigate("http://127.0.0.1:" + port + "/virtual");
    }

    @AfterEach
    void closePage() {
        if (page != null) page.close();
    }

    private void serveFixture(com.sun.net.httpserver.HttpExchange exchange, String fixturePath) throws IOException {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(fixturePath)) {
            if (is == null) {
                exchange.sendResponseHeaders(404, -1);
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

    private BrowserSessionContext createContext(Page p) {
        return new BrowserSessionContext(p);
    }

    private TestObject createVirtualObject(String id, String selector) {
        return new TestObject(id, id, List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, selector, 1, true, null)));
    }

    @Test
    @DisplayName("B4-VIRT-01: Target item initially rendered is found immediately")
    void testInitiallyRenderedItemImmediateFound() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s1", "Initial Item", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #2", "direction", "DOWN"));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "s1", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 1, result, 5000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("B4-VIRT-02: Forward scroll materializes recycled DOM item")
    void testForwardScrollToMaterializeTargetItem() {
        BrowserSessionContext sessionContext = createContext(page);
        // Item #35 is far below viewport and does NOT exist in DOM initially
        assertThat(page.locator("#virtual-container").getByText("Item #35").count()).isEqualTo(0);

        TestStep step = new TestStep("s2", "Scroll to Item 35", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #35", "direction", "DOWN", "scrollDelta", 300, "maxScrollIterations", 25));
        StepExecutionResult result = new StepExecutionResult("s2", 2, "s2", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 2, result, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        // Verify Item #35 is now mounted and visible
        assertThat(page.locator("#virtual-container").getByText("Item #35").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-03: Backward scroll materializes previously recycled item")
    void testBackwardScrollToMaterializeTargetItem() {
        // Pre-scroll container to 2000px so Item #5 is recycled and unmounted
        page.evaluate("() => { const c = document.getElementById('virtual-container'); c.scrollTop = 2000; c.dispatchEvent(new Event('scroll')); }");
        assertThat(page.locator("#virtual-container").getByText("Item #5", new Locator.GetByTextOptions().setExact(true)).count()).isEqualTo(0);

        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s3", "Scroll Up to Item 5", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #5", "direction", "UP", "scrollDelta", 300, "maxScrollIterations", 25));
        StepExecutionResult result = new StepExecutionResult("s3", 3, "s3", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 3, result, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#virtual-container").getByText("Item #5", new Locator.GetByTextOptions().setExact(true)).isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-04: Materialize item by CSS selector")
    void testMaterializeItemBySelector() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s4", "Scroll by Selector", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetSelector", "[data-key='item-40']", "direction", "DOWN", "scrollDelta", 400));
        StepExecutionResult result = new StepExecutionResult("s4", 4, "s4", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 4, result, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("[data-key='item-40']").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-05: Materialize item by unique itemKey")
    void testMaterializeItemByKey() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s5", "Scroll by Key", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("itemKey", "item-55", "direction", "DOWN", "scrollDelta", 400));
        StepExecutionResult result = new StepExecutionResult("s5", 5, "s5", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 5, result, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("[data-key='item-55']").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-06: Alignment verification (START, CENTER, END, NEAREST)")
    void testScrollAlignmentVerification() {
        BrowserSessionContext sessionContext = createContext(page);

        // 1. Align START
        TestStep stepStart = new TestStep("s6-start", "Align Start", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #20", "direction", "DOWN", "alignment", "START"));
        StepExecutionResult resStart = new StepExecutionResult("s6-start", 6, "s6-start", ActionType.SCROLL_TO_VIRTUAL_ITEM);
        dispatcher.dispatch(sessionContext, "proj-1", stepStart, 6, resStart, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));
        assertThat(resStart.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#virtual-container").getByText("Item #20").isVisible()).isTrue();

        // 2. Align CENTER
        TestStep stepCenter = new TestStep("s6-center", "Align Center", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #22", "direction", "DOWN", "alignment", "CENTER"));
        StepExecutionResult resCenter = new StepExecutionResult("s6-center", 6, "s6-center", ActionType.SCROLL_TO_VIRTUAL_ITEM);
        dispatcher.dispatch(sessionContext, "proj-1", stepCenter, 6, resCenter, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));
        assertThat(resCenter.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#virtual-container").getByText("Item #22").isVisible()).isTrue();

        // 3. Align END
        TestStep stepEnd = new TestStep("s6-end", "Align End", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #25", "direction", "DOWN", "alignment", "END"));
        StepExecutionResult resEnd = new StepExecutionResult("s6-end", 6, "s6-end", ActionType.SCROLL_TO_VIRTUAL_ITEM);
        dispatcher.dispatch(sessionContext, "proj-1", stepEnd, 6, resEnd, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));
        assertThat(resEnd.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#virtual-container").getByText("Item #25").isVisible()).isTrue();

        // 4. Align NEAREST
        TestStep stepNearest = new TestStep("s6-nearest", "Align Nearest", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #26", "direction", "DOWN", "alignment", "NEAREST"));
        StepExecutionResult resNearest = new StepExecutionResult("s6-nearest", 6, "s6-nearest", ActionType.SCROLL_TO_VIRTUAL_ITEM);
        dispatcher.dispatch(sessionContext, "proj-1", stepNearest, 6, resNearest, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));
        assertThat(resNearest.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#virtual-container").getByText("Item #26").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-07: Infinite scroll container triggers dynamic loading")
    void testInfiniteScrollContainerLoadsMoreItems() {
        BrowserSessionContext sessionContext = createContext(page);
        // Initially only feed-0..feed-9 exist
        TestStep step = new TestStep("s7", "Scroll Feed", ActionType.SCROLL_TO_VIRTUAL_ITEM, "infinite-container",
                Map.of("targetText", "Feed Entry #25", "direction", "DOWN", "scrollDelta", 350, "maxScrollIterations", 20));
        StepExecutionResult result = new StepExecutionResult("s7", 7, "s7", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 7, result, 10000,
                id -> createVirtualObject("infinite-container", "#infinite-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#infinite-container").getByText("Feed Entry #25").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-08: Item not found at end of list throws [VIRTUAL_ITEM_NOT_FOUND]")
    void testItemNotFoundAtEndOfListThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        // Item #999 does not exist (list has 100 items: 0..99)
        TestStep step = new TestStep("s8", "Missing Item", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #999", "direction", "DOWN", "scrollDelta", 600, "maxScrollIterations", 25));
        StepExecutionResult result = new StepExecutionResult("s8", 8, "s8", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 8, result, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container")))
                .isInstanceOf(VirtualizedItemNotFoundException.class)
                .hasMessageContaining("[VIRTUAL_ITEM_NOT_FOUND]");
    }

    @Test
    @DisplayName("B4-VIRT-09: Non-scrollable container throws [VIRTUAL_CONTAINER_NOT_SCROLLABLE]")
    void testNonScrollableContainerThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s9", "Unscrollable", ActionType.SCROLL_TO_VIRTUAL_ITEM, "non-scrollable",
                Map.of("targetText", "Item #10", "direction", "DOWN"));
        StepExecutionResult result = new StepExecutionResult("s9", 9, "s9", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 9, result, 5000,
                id -> createVirtualObject("non-scrollable", "#non-scrollable-container")))
                .isInstanceOf(VirtualizedItemNotFoundException.class)
                .hasMessageContaining("[VIRTUAL_CONTAINER_NOT_SCROLLABLE]");
    }

    @Test
    @DisplayName("B4-VIRT-10: Search budget exhausted throws [VIRTUAL_SEARCH_BUDGET_EXHAUSTED]")
    void testSearchBudgetExhaustedThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        // Only 2 iterations with small delta (50px each) cannot reach Item #80
        TestStep step = new TestStep("s10", "Budget Exhausted", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #80", "direction", "DOWN", "scrollDelta", 50, "maxScrollIterations", 2));
        StepExecutionResult result = new StepExecutionResult("s10", 10, "s10", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 10, result, 5000,
                id -> createVirtualObject("virtual-container", "#virtual-container")))
                .isInstanceOf(VirtualizedItemNotFoundException.class)
                .hasMessageContaining("[VIRTUAL_SEARCH_BUDGET_EXHAUSTED]");
    }

    @Test
    @DisplayName("B4-VIRT-11: Virtual scroll cooperative cancellation returns CANCELLED")
    void testCooperativeCancellation() {
        BrowserSessionContext sessionContext = createContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s11", "Cancelled", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #50", "direction", "DOWN"));
        StepExecutionResult result = new StepExecutionResult("s11", 11, "s11", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 11, result, 5000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }

    @Test
    @DisplayName("B4-VIRT-12: Punctuation and Unicode text matching in virtual items")
    void testPunctuationAndUnicodeTextMatching() {
        BrowserSessionContext sessionContext = createContext(page);
        // Special target label: "Item #45 [Special] — «Alpha» v1.0"
        TestStep step = new TestStep("s12", "Unicode Scroll", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #45 [Special] — «Alpha» v1.0", "direction", "DOWN", "scrollDelta", 400));
        StepExecutionResult result = new StepExecutionResult("s12", 12, "s12", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 12, result, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#virtual-container").getByText("Item #45 [Special] — «Alpha» v1.0").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-13: Nested scroll container item discovery")
    void testNestedScrollContainerItemDiscovery() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s13", "Nested Scroll", ActionType.SCROLL_TO_VIRTUAL_ITEM, "nested-inner",
                Map.of("targetText", "Nested Target Item", "direction", "DOWN", "scrollDelta", 200));
        StepExecutionResult result = new StepExecutionResult("s13", 13, "s13", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 13, result, 10000,
                id -> createVirtualObject("nested-inner", "#nested-inner-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#nested-inner-target").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-14: Reverse scrolling (UP) after scrolling down")
    void testReverseScrollingUpwards() {
        BrowserSessionContext sessionContext = createContext(page);
        // First scroll down to Item #60
        TestStep stepDown = new TestStep("s14-down", "Scroll Down", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #60", "direction", "DOWN", "scrollDelta", 400));
        StepExecutionResult resDown = new StepExecutionResult("s14-down", 14, "s14-down", ActionType.SCROLL_TO_VIRTUAL_ITEM);
        dispatcher.dispatch(sessionContext, "proj-1", stepDown, 14, resDown, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));
        assertThat(resDown.getStatus()).isEqualTo(StepExecutionStatus.PASSED);

        // Now scroll back UP to Item #5
        TestStep stepUp = new TestStep("s14-up", "Scroll Up", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #5", "direction", "UP", "scrollDelta", 400));
        StepExecutionResult resUp = new StepExecutionResult("s14-up", 14, "s14-up", ActionType.SCROLL_TO_VIRTUAL_ITEM);
        dispatcher.dispatch(sessionContext, "proj-1", stepUp, 14, resUp, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(resUp.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#virtual-container").getByText("Item #5", new Locator.GetByTextOptions().setExact(true)).isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-VIRT-15: DOM recycling during alignment revalidates logical identity")
    void testDomRecyclingDuringAlignmentRevalidatesLogicalIdentity() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s15", "Align & Revalidate", ActionType.SCROLL_TO_VIRTUAL_ITEM, "virtual-container",
                Map.of("targetText", "Item #75", "direction", "DOWN", "alignment", "CENTER"));
        StepExecutionResult result = new StepExecutionResult("s15", 15, "s15", ActionType.SCROLL_TO_VIRTUAL_ITEM);

        dispatcher.dispatch(sessionContext, "proj-1", step, 15, result, 10000,
                id -> createVirtualObject("virtual-container", "#virtual-container"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        Locator alignedItem = page.locator("#virtual-container").getByText("Item #75", new Locator.GetByTextOptions().setExact(true));
        assertThat(alignedItem.isVisible()).isTrue();
        // Verify logical attribute
        assertThat(alignedItem.getAttribute("data-key")).isEqualTo("item-75");
    }
}
