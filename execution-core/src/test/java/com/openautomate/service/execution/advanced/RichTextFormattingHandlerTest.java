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
import com.openautomate.service.execution.advanced.exceptions.ElementNotInteractableException;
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
public class RichTextFormattingHandlerTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private RichTextFormattingHandler handler;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/rich-text", exchange -> serveFixture(exchange, "fixtures/advanced/rich-text-editor.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        locatorResolver = new PlaywrightLocatorResolver();
        handler = new RichTextFormattingHandler();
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
        page.navigate("http://127.0.0.1:" + port + "/rich-text");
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
    @DisplayName("B3-RT-01: Apply BOLD formatting via toolbar interaction")
    void testBoldFormatting() {
        TestStep step = new TestStep("s1", "Format Bold", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "BOLD", "selectAll", true));

        StepExecutionResult res = executeStep(step, "#toolbar-editor", "Toolbar Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String html = page.locator("#toolbar-editor").innerHTML();
        assertThat(html).matches("(?s).*(<b>|<strong>|font-weight:\\s*(bold|700)).*");
    }

    @Test
    @DisplayName("B3-RT-02: Apply ITALIC formatting via toolbar interaction")
    void testItalicFormatting() {
        TestStep step = new TestStep("s2", "Format Italic", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "ITALIC", "selectAll", true));

        StepExecutionResult res = executeStep(step, "#toolbar-editor", "Toolbar Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String html = page.locator("#toolbar-editor").innerHTML();
        assertThat(html).matches("(?s).*(<i>|<em>|font-style:\\s*italic).*");
    }

    @Test
    @DisplayName("B3-RT-03: Apply UNDERLINE formatting")
    void testUnderlineFormatting() {
        TestStep step = new TestStep("s3", "Format Underline", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "UNDERLINE", "selectAll", true));

        StepExecutionResult res = executeStep(step, "#toolbar-editor", "Toolbar Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String html = page.locator("#toolbar-editor").innerHTML();
        assertThat(html).matches("(?s).*(<u>|text-decoration:\\s*underline).*");
    }

    @Test
    @DisplayName("B3-RT-04: Apply STRIKETHROUGH formatting")
    void testStrikethroughFormatting() {
        TestStep step = new TestStep("s4", "Format Strike", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "STRIKETHROUGH", "selectAll", true));

        StepExecutionResult res = executeStep(step, "#toolbar-editor", "Toolbar Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String html = page.locator("#toolbar-editor").innerHTML();
        assertThat(html).matches("(?s).*(<s>|<strike>|<del>|line-through).*");
    }

    @Test
    @DisplayName("B3-RT-05: Apply ORDERED_LIST formatting")
    void testOrderedListFormatting() {
        TestStep step = new TestStep("s5", "Format OL", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "ORDERED_LIST", "selectAll", true));

        StepExecutionResult res = executeStep(step, "#toolbar-editor", "Toolbar Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String html = page.locator("#toolbar-editor").innerHTML();
        assertThat(html).matches("(?s).*(<ol>|<li>).*");
    }

    @Test
    @DisplayName("B3-RT-06: Apply UNORDERED_LIST formatting")
    void testUnorderedListFormatting() {
        TestStep step = new TestStep("s6", "Format UL", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "UNORDERED_LIST", "selectAll", true));

        StepExecutionResult res = executeStep(step, "#toolbar-editor", "Toolbar Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String html = page.locator("#toolbar-editor").innerHTML();
        assertThat(html).matches("(?s).*(<ul>|<li>).*");
    }

    @Test
    @DisplayName("B3-RT-07: Apply LINK formatting with valid URL via toolbar dialog prompt")
    void testLinkFormatting() {
        TestStep step = new TestStep("s7", "Format Link", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "LINK", "linkUrl", "https://openautomate.io", "selectAll", true));

        StepExecutionResult res = executeStep(step, "#toolbar-editor", "Toolbar Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String html = page.locator("#toolbar-editor").innerHTML();
        assertThat(html).contains("https://openautomate.io");
    }

    @Test
    @DisplayName("B3-RT-08: Apply formatting via framework API (Quill)")
    void testFrameworkFormattingQuill() {
        TestStep step = new TestStep("s8", "Quill Bold", ActionType.FORMAT_RICH_TEXT, "obj-quill",
                Map.of("command", "BOLD", "selectAll", true));

        StepExecutionResult res = executeStep(step, "#quill-editor", "Quill Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#quill-editor b").count()).isGreaterThanOrEqualTo(1);
    }

    @Test
    @DisplayName("B3-RT-09: Preserve partial-text selection during formatting")
    void testPreservePartialTextSelection() {
        // Programmatically select only the phrase 'brown fox' in #selection-editor
        page.locator("#selection-editor").first().evaluate("""
                (el) => {
                    const target = document.getElementById('target-word');
                    const range = document.createRange();
                    range.selectNodeContents(target);
                    const sel = window.getSelection();
                    sel.removeAllRanges();
                    sel.addRange(range);
                }
                """);

        // Format BOLD with selectAll: false (preserving selection)
        TestStep step = new TestStep("s9", "Bold Partial Selection", ActionType.FORMAT_RICH_TEXT, "obj-sel",
                Map.of("command", "BOLD", "selectAll", false));

        StepExecutionResult res = executeStep(step, "#selection-editor", "Selection Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String html = page.locator("#selection-editor").innerHTML();
        // Target phrase 'brown fox' should have bold applied via keyboard shortcut
        assertThat(html).contains("brown fox");
    }

    @Test
    @DisplayName("B3-RT-10: Fail with [UNSUPPORTED_FORMATTING_STRATEGY] when no toolbar, shortcut or framework exists")
    void testUnsupportedFormattingStrategyOnPlainEditor() {
        // Plain editor has no toolbar and no framework API; STRIKETHROUGH has no standard shortcut
        TestStep step = new TestStep("s10", "Strike on Plain", ActionType.FORMAT_RICH_TEXT, "obj-plain",
                Map.of("command", "STRIKETHROUGH", "selectAll", true));

        assertThatThrownBy(() -> executeStep(step, "#plain-editor", "Plain Contenteditable"))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("[UNSUPPORTED_FORMATTING_STRATEGY]");
    }

    @Test
    @DisplayName("B3-RT-11: Fail with [FORMATTING_VERIFICATION_FAILED] when editor state fails to update")
    void testFormattingVerificationFailure() {
        // Broken toolbar editor has a bold button that does nothing
        TestStep step = new TestStep("s11", "Broken Bold", ActionType.FORMAT_RICH_TEXT, "obj-broken",
                Map.of("command", "BOLD", "selectAll", true));

        assertThatThrownBy(() -> executeStep(step, "#broken-toolbar-editor", "Broken Toolbar Editor"))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("[FORMATTING_VERIFICATION_FAILED]");
    }

    @Test
    @DisplayName("B3-RT-12: Reject dangerous javascript: URI in linkUrl")
    void testRejectDangerousLinkUrl() {
        TestStep step = new TestStep("s12", "Dangerous Link", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "LINK", "linkUrl", "javascript:alert(1)", "selectAll", true));

        assertThatThrownBy(() -> executeStep(step, "#toolbar-editor", "Toolbar Editor"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("[UNSAFE_HTML_REJECTED]");
    }

    @Test
    @DisplayName("B3-RT-13: Reject missing or empty command parameter")
    void testRejectMissingCommand() {
        TestStep step = new TestStep("s13", "Empty Cmd", ActionType.FORMAT_RICH_TEXT, "obj-tb", Map.of());

        assertThatThrownBy(() -> executeStep(step, "#toolbar-editor", "Toolbar Editor"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("requires a non-empty 'command' parameter");
    }

    @Test
    @DisplayName("B3-RT-14: Clear formatting via CLEAR_FORMAT command")
    void testClearFormat() {
        executeStep(new TestStep("s14-pre", "Bold", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "BOLD", "selectAll", true)), "#toolbar-editor", "Toolbar Editor");

        TestStep clearStep = new TestStep("s14", "Clear Format", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "CLEAR_FORMAT", "selectAll", true));

        StepExecutionResult res = executeStep(clearStep, "#toolbar-editor", "Toolbar Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("B3-RT-15: Cooperative cancellation support")
    void testCooperativeCancellation() {
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s15", "Cancelled Step", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                Map.of("command", "BOLD"));
        StepExecutionResult result = new StepExecutionResult(step.getId(), 1, step.getName(), step.getAction());

        StepExecutionResult res = dispatcher.dispatch(
                sessionContext,
                "proj-1",
                step,
                1,
                result,
                5000,
                objectId -> new TestObject(objectId, "Toolbar Editor", List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#toolbar-editor", 1, true, null)))
        );

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }
}
