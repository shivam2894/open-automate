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
import com.openautomate.service.execution.advanced.exceptions.TreeNodeNotFoundException;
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
public class TreeStrategyHandlerTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private TreeExpandStrategyHandler expandHandler;
    private TreeSelectStrategyHandler selectHandler;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/tree", exchange -> serveFixture(exchange, "fixtures/advanced/tree-widget.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        locatorResolver = new PlaywrightLocatorResolver();
        expandHandler = new TreeExpandStrategyHandler();
        selectHandler = new TreeSelectStrategyHandler();
        AdvancedElementStrategyRegistry registry = new AdvancedElementStrategyRegistry(List.of(expandHandler, selectHandler));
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
        page.navigate("http://127.0.0.1:" + port + "/tree");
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

    private TestObject createTreeObject(String id, String selector) {
        return new TestObject(id, id, List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, selector, 1, true, null)));
    }

    @Test
    @DisplayName("B4-TREE-01: Expand tree node using breadcrumb path")
    void testExpandTreeNodeBreadcrumbPath() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s1", "Expand Work", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "Work"), "desiredState", "EXPAND"));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "s1", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 1, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        // Verify both ancestor and target are expanded
        assertThat(page.locator("#node-docs").getAttribute("aria-expanded")).isEqualTo("true");
        assertThat(page.locator("#node-docs-work").getAttribute("aria-expanded")).isEqualTo("true");
        // Verify child leaf items are now visible
        assertThat(page.locator("#leaf-report").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-TREE-02: Ensure expanded idempotency on already expanded node")
    void testEnsureExpandedIdempotency() {
        // Expand first
        testExpandTreeNodeBreadcrumbPath();

        // Run expand again
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s2", "Expand Again", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "Work"), "desiredState", "EXPAND"));
        StepExecutionResult result = new StepExecutionResult("s2", 2, "s2", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 2, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#node-docs-work").getAttribute("aria-expanded")).isEqualTo("true");
    }

    @Test
    @DisplayName("B4-TREE-03: Collapse expanded tree node")
    void testCollapseTreeNode() {
        // Expand first
        testExpandTreeNodeBreadcrumbPath();

        // Collapse
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s3", "Collapse Work", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "Work"), "desiredState", "COLLAPSE"));
        StepExecutionResult result = new StepExecutionResult("s3", 3, "s3", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 3, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#node-docs-work").getAttribute("aria-expanded")).isEqualTo("false");
        assertThat(page.locator("#leaf-report").isVisible()).isFalse();
    }

    @Test
    @DisplayName("B4-TREE-04: Toggle tree node expansion")
    void testToggleTreeNode() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s4", "Toggle Docs", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents"), "desiredState", "TOGGLE"));
        StepExecutionResult result = new StepExecutionResult("s4", 4, "s4", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 4, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#node-docs").getAttribute("aria-expanded")).isEqualTo("true");
    }

    @Test
    @DisplayName("B4-TREE-05: Hierarchical path disambiguation with duplicate branch names")
    void testPathDisambiguationWithDuplicateBranchNames() {
        BrowserSessionContext sessionContext = createContext(page);
        // "Archives > Work" has the same subfolder name "Work" as "Documents > Work"
        TestStep step = new TestStep("s5", "Expand Archive Work", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", "Archives > Work", "desiredState", "EXPAND"));
        StepExecutionResult result = new StepExecutionResult("s5", 5, "s5", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 5, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#node-archives-work").getAttribute("aria-expanded")).isEqualTo("true");
        assertThat(page.locator("#leaf-old-archive").isVisible()).isTrue();
        // Documents > Work should remain collapsed
        assertThat(page.locator("#node-docs").getAttribute("aria-expanded")).isEqualTo("false");
    }

    @Test
    @DisplayName("B4-TREE-06: Lazy-loading tree node expansion synchronization")
    void testLazyLoadingTreeNodeExpansion() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s6", "Lazy Load", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("LazyFolder"), "desiredState", "EXPAND", "lazyLoadTimeoutMs", 4000));
        StepExecutionResult result = new StepExecutionResult("s6", 6, "s6", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 6, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#node-lazy").getAttribute("aria-expanded")).isEqualTo("true");
        // Verify lazily loaded child is mounted
        assertThat(page.locator("#node-lazy [data-node-label='LazyLoadedChild.txt']").isVisible()).isTrue();
    }

    @Test
    @DisplayName("B4-TREE-07: Expanding non-expandable leaf throws [TREE_NODE_NOT_EXPANDABLE]")
    void testNonExpandableLeafThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s7", "Expand Leaf", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("StandaloneLeaf"), "desiredState", "EXPAND"));
        StepExecutionResult result = new StepExecutionResult("s7", 7, "s7", ActionType.EXPAND_TREE_NODE);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 7, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree")))
                .isInstanceOf(TreeNodeNotFoundException.class)
                .hasMessageContaining("[TREE_NODE_NOT_EXPANDABLE]");
    }

    @Test
    @DisplayName("B4-TREE-08: Non-existent node path throws [TREE_NODE_NOT_FOUND]")
    void testTreeNodeNotFoundThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s8", "Missing Node", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "NonExistentFolder"), "desiredState", "EXPAND"));
        StepExecutionResult result = new StepExecutionResult("s8", 8, "s8", ActionType.EXPAND_TREE_NODE);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 8, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree")))
                .isInstanceOf(TreeNodeNotFoundException.class)
                .hasMessageContaining("[TREE_NODE_NOT_FOUND]");
    }

    @Test
    @DisplayName("B4-TREE-09: Select tree node leaf with automatic ancestor expansion")
    void testSelectTreeNodeLeaf() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s9", "Select Report", ActionType.SELECT_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "Work", "Report.pdf"), "selectionMode", "SELECT"));
        StepExecutionResult result = new StepExecutionResult("s9", 9, "s9", ActionType.SELECT_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 9, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#leaf-report").getAttribute("aria-selected")).isEqualTo("true");
    }

    @Test
    @DisplayName("B4-TREE-10: Select tree node with DOUBLE_CLICK")
    void testSelectTreeNodeDoubleClick() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s10", "DblClick Budget", ActionType.SELECT_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "Work", "Budget.xlsx"), "selectionMode", "DOUBLE_CLICK"));
        StepExecutionResult result = new StepExecutionResult("s10", 10, "s10", ActionType.SELECT_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 10, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#leaf-budget").getAttribute("aria-selected")).isEqualTo("true");
    }

    @Test
    @DisplayName("B4-TREE-11: Checkbox tree node selection")
    void testCheckboxTreeSelection() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s11", "Check Write", ActionType.SELECT_TREE_NODE, "tree-chk",
                Map.of("nodePath", List.of("Administrator Permissions", "Write Access"), "selectionMode", "CHECK"));
        StepExecutionResult result = new StepExecutionResult("s11", 11, "s11", ActionType.SELECT_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 11, result, 5000,
                id -> createTreeObject("tree-chk", "#checkbox-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#perm-write").getAttribute("aria-checked")).isEqualTo("true");
    }

    @Test
    @DisplayName("B4-TREE-12: Checkbox tree node deselection (UNCHECK)")
    void testCheckboxTreeDeselection() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s12", "Uncheck Read", ActionType.SELECT_TREE_NODE, "tree-chk",
                Map.of("nodePath", List.of("Administrator Permissions", "Read Access"), "selectionMode", "UNCHECK"));
        StepExecutionResult result = new StepExecutionResult("s12", 12, "s12", ActionType.SELECT_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 12, result, 5000,
                id -> createTreeObject("tree-chk", "#checkbox-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#perm-read").getAttribute("aria-checked")).isEqualTo("false");
    }

    @Test
    @DisplayName("B4-TREE-13: Tree expand cooperative cancellation returns CANCELLED")
    void testTreeExpandCooperativeCancellation() {
        BrowserSessionContext sessionContext = createContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s13", "Cancelled Expand", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents"), "desiredState", "EXPAND"));
        StepExecutionResult result = new StepExecutionResult("s13", 13, "s13", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 13, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }

    @Test
    @DisplayName("B4-TREE-14: Tree select cooperative cancellation returns CANCELLED")
    void testTreeSelectCooperativeCancellation() {
        BrowserSessionContext sessionContext = createContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s14", "Cancelled Select", ActionType.SELECT_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Documents", "Personal"), "selectionMode", "SELECT"));
        StepExecutionResult result = new StepExecutionResult("s14", 14, "s14", ActionType.SELECT_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 14, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }

    @Test
    @DisplayName("B4-TREE-15: Expanding tree node with dedicated expander never activates unrelated action button")
    void testExpandingNodeNeverActivatesUnrelatedActionButton() {
        BrowserSessionContext sessionContext = createContext(page);
        page.evaluate("() => { window.__unrelatedActionClicked = false; }");

        TestStep step = new TestStep("s15", "Expand Projects", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("Projects"), "desiredState", "EXPAND"));
        StepExecutionResult result = new StepExecutionResult("s15", 15, "s15", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 15, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#node-with-action").getAttribute("aria-expanded")).isEqualTo("true");
        // Verify child node is visible
        assertThat(page.locator("#leaf-project-1").isVisible()).isTrue();
        // Verify unrelated menu action button was NEVER activated
        Boolean actionClicked = (Boolean) page.evaluate("() => window.__unrelatedActionClicked === true");
        assertThat(actionClicked).isFalse();
    }

    @Test
    @DisplayName("B4-TREE-16: Lazy loading completes reliably despite continuous unrelated network activity")
    void testTreeLazyLoadingWithUnrelatedContinuousNetworkActivity() {
        BrowserSessionContext sessionContext = createContext(page);
        // Start continuous background network polling simulation
        page.evaluate("""
                () => {
                    window.__bgInterval = setInterval(() => {
                        try {
                            fetch('http://127.0.0.1:' + window.location.port + '/ping').catch(() => {});
                        } catch(e) {}
                    }, 50);
                }
                """);

        TestStep step = new TestStep("s16", "Lazy Load Under Network", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("LazyFolder"), "desiredState", "EXPAND", "lazyLoadTimeoutMs", 4000));
        StepExecutionResult result = new StepExecutionResult("s16", 16, "s16", ActionType.EXPAND_TREE_NODE);

        try {
            dispatcher.dispatch(sessionContext, "proj-1", step, 16, result, 5000,
                    id -> createTreeObject("tree-fs", "#file-system-tree"));

            assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#node-lazy").getAttribute("aria-expanded")).isEqualTo("true");
            assertThat(page.locator("#node-lazy [data-node-label='LazyLoadedChild.txt']").isVisible()).isTrue();
        } finally {
            page.evaluate("() => { if (window.__bgInterval) clearInterval(window.__bgInterval); }");
        }
    }

    @Test
    @DisplayName("B4-TREE-17: Empty expandable folder is distinguished from failed expansion")
    void testEmptyExpandableFolderDistinguishedFromFailure() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s17", "Expand Empty Folder", ActionType.EXPAND_TREE_NODE, "tree-fs",
                Map.of("nodePath", List.of("EmptyFolder"), "desiredState", "EXPAND"));
        StepExecutionResult result = new StepExecutionResult("s17", 17, "s17", ActionType.EXPAND_TREE_NODE);

        dispatcher.dispatch(sessionContext, "proj-1", step, 17, result, 5000,
                id -> createTreeObject("tree-fs", "#file-system-tree"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#node-empty-folder").getAttribute("aria-expanded")).isEqualTo("true");
    }
}
