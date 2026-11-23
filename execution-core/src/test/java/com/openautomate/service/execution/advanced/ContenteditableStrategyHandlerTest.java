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
public class ContenteditableStrategyHandlerTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private ContenteditableStrategyHandler handler;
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
        handler = new ContenteditableStrategyHandler();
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
    @DisplayName("B3-CE-01: Set text in REPLACE mode on plain contenteditable")
    void testSetTextReplaceMode() {
        TestStep step = new TestStep("s1", "Replace Text", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "REPLACE", "text", "Brand new replacement text."));

        StepExecutionResult res = executeStep(step, "#plain-editor", "Plain Contenteditable");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#plain-editor").innerText().trim()).isEqualTo("Brand new replacement text.");
    }

    @Test
    @DisplayName("B3-CE-02: Set text in APPEND mode")
    void testSetTextAppendMode() {
        TestStep step = new TestStep("s2", "Append Text", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "APPEND", "text", " Appended suffix."));

        StepExecutionResult res = executeStep(step, "#plain-editor", "Plain Contenteditable");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#plain-editor").innerText()).contains("Initial plain editor content.");
        assertThat(page.locator("#plain-editor").innerText()).endsWith("Appended suffix.");
    }

    @Test
    @DisplayName("B3-CE-03: Set text in PREPEND mode")
    void testSetTextPrependMode() {
        TestStep step = new TestStep("s3", "Prepend Text", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "PREPEND", "text", "Leading prefix: "));

        StepExecutionResult res = executeStep(step, "#plain-editor", "Plain Contenteditable");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#plain-editor").innerText()).startsWith("Leading prefix: ");
        assertThat(page.locator("#plain-editor").innerText()).contains("Initial plain editor content.");
    }

    @Test
    @DisplayName("B3-CE-04: Clear editor in CLEAR mode")
    void testClearMode() {
        TestStep step = new TestStep("s4", "Clear Text", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "CLEAR"));

        StepExecutionResult res = executeStep(step, "#plain-editor", "Plain Contenteditable");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#plain-editor").innerText().trim()).isEmpty();
    }

    @Test
    @DisplayName("B3-CE-05: Insert safe HTML in INSERT_HTML mode on plain contenteditable")
    void testInsertSafeHtml() {
        TestStep step = new TestStep("s5", "Insert Safe HTML", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "INSERT_HTML", "html", "<p>Paragraph with <b>bold text</b> and <a href=\"https://openautomate.io\">link</a></p>"));

        StepExecutionResult res = executeStep(step, "#plain-editor", "Plain Contenteditable");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#plain-editor b").innerText()).isEqualTo("bold text");
        assertThat(page.locator("#plain-editor a").getAttribute("href")).isEqualTo("https://openautomate.io");
    }

    @Test
    @DisplayName("B3-CE-06: HTML insertion into supported framework editor (Quill)")
    void testInsertHtmlIntoQuillFramework() {
        TestStep step = new TestStep("s6", "Quill Insert HTML", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-quill",
                Map.of("mode", "INSERT_HTML", "html", "<p>Formatted <b>Quill snippet</b> with <a href=\"https://example.com\">link</a></p>"));

        StepExecutionResult res = executeStep(step, "#quill-editor", "Quill Editor");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#quill-editor b").innerText()).isEqualTo("Quill snippet");
    }

    @Test
    @DisplayName("B3-CE-07: Reject HTML insertion on detected but unsupported framework (ProseMirror)")
    void testRejectUnsupportedFrameworkProseMirror() {
        TestStep step = new TestStep("s7", "Insert into ProseMirror", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-pm",
                Map.of("mode", "INSERT_HTML", "html", "<p>HTML payload</p>"));

        assertThatThrownBy(() -> executeStep(step, "#prosemirror-editor", "ProseMirror Editor"))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("[UNSUPPORTED_FRAMEWORK_INSERTION]");
    }

    @Test
    @DisplayName("B3-CE-08: Reject HTML insertion on detected but unsupported framework (TipTap)")
    void testRejectUnsupportedFrameworkTipTap() {
        TestStep step = new TestStep("s8", "Insert into TipTap", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-tt",
                Map.of("mode", "INSERT_HTML", "html", "<p>HTML payload</p>"));

        assertThatThrownBy(() -> executeStep(step, "#tiptap-editor", "TipTap Editor"))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("[UNSUPPORTED_FRAMEWORK_INSERTION]");
    }

    @Test
    @DisplayName("B3-CE-09: Fail when framework model update differs or fails ([FRAMEWORK_MODEL_UPDATE_FAILED])")
    void testFrameworkModelDivergenceFailure() {
        TestStep step = new TestStep("s9", "Divergent Quill Insert", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-div",
                Map.of("mode", "INSERT_HTML", "html", "<p>Payload that fails model sync</p>"));

        assertThatThrownBy(() -> executeStep(step, "#quill-divergent", "Divergent Quill Editor"))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("[FRAMEWORK_MODEL_UPDATE_FAILED]");
    }

    @Test
    @DisplayName("B3-CE-10: Reject sanitization bypass attempt: prohibited <script> tag")
    void testSanitizationBypassScriptTag() {
        TestStep step = new TestStep("s10", "Insert Script", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "INSERT_HTML", "html", "<p>Hello <script>alert('xss')</script></p>"));

        assertThatThrownBy(() -> executeStep(step, "#plain-editor", "Plain Contenteditable"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("[UNSAFE_HTML_REJECTED]");
    }

    @Test
    @DisplayName("B3-CE-11: Reject sanitization bypass attempt: inline event handler (onclick)")
    void testSanitizationBypassInlineEventHandler() {
        TestStep step = new TestStep("s11", "Insert Event Handler", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "INSERT_HTML", "html", "<p onclick=\"alert(1)\">Click me</p>"));

        assertThatThrownBy(() -> executeStep(step, "#plain-editor", "Plain Contenteditable"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("[UNSAFE_HTML_REJECTED]");
    }

    @Test
    @DisplayName("B3-CE-12: Reject sanitization bypass attempt: dangerous javascript: URI scheme")
    void testSanitizationBypassJavascriptScheme() {
        TestStep step = new TestStep("s12", "Insert JS Scheme", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "INSERT_HTML", "html", "<a href=\"javascript:alert(1)\">Click</a>"));

        assertThatThrownBy(() -> executeStep(step, "#plain-editor", "Plain Contenteditable"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("[UNSAFE_HTML_REJECTED]");
    }

    @Test
    @DisplayName("B3-CE-13: Reject sanitization bypass attempt: prohibited <style> tag")
    void testSanitizationBypassStyleTag() {
        TestStep step = new TestStep("s13", "Insert Style Tag", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "INSERT_HTML", "html", "<style>body{color:red;}</style><p>Text</p>"));

        assertThatThrownBy(() -> executeStep(step, "#plain-editor", "Plain Contenteditable"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("[UNSAFE_HTML_REJECTED]");
    }

    @Test
    @DisplayName("B3-CE-14: Fail when target contenteditable is readonly")
    void testRejectReadonlyEditor() {
        TestStep step = new TestStep("s14", "Type in Readonly", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-ro",
                Map.of("mode", "REPLACE", "text", "Should fail"));

        assertThatThrownBy(() -> executeStep(step, "#readonly-editor", "Readonly Editor"))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("[ELEMENT_READONLY]");
    }

    @Test
    @DisplayName("B3-CE-15: Fail when target contenteditable is disabled")
    void testRejectDisabledEditor() {
        TestStep step = new TestStep("s15", "Type in Disabled", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-dis",
                Map.of("mode", "REPLACE", "text", "Should fail"));

        assertThatThrownBy(() -> executeStep(step, "#disabled-editor", "Disabled Editor"))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("[ELEMENT_DISABLED]");
    }

    @Test
    @DisplayName("B3-CE-16: Cooperative cancellation support")
    void testCooperativeCancellation() {
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s16", "Cancelled Step", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                Map.of("mode", "REPLACE", "text", "Cancelled"));
        StepExecutionResult result = new StepExecutionResult(step.getId(), 1, step.getName(), step.getAction());

        StepExecutionResult res = dispatcher.dispatch(
                sessionContext,
                "proj-1",
                step,
                1,
                result,
                5000,
                objectId -> new TestObject(objectId, "Plain Contenteditable", List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#plain-editor", 1, true, null)))
        );

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }
}
