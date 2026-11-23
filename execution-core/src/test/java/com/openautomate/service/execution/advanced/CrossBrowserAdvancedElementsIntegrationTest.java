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
import com.openautomate.service.execution.advanced.exceptions.CalendarTraversalException;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cross-Browser Integration Suite verifying Phase 9 Stage B3 handlers across
 * Chromium, Firefox, and WebKit browser engines.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public class CrossBrowserAdvancedElementsIntegrationTest {

    private Playwright playwright;
    private final Map<BrowserEngine, Browser> browsers = new EnumMap<>(BrowserEngine.class);
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/rich-text", exchange -> serveFixture(exchange, "fixtures/advanced/rich-text-editor.html"));
        server.createContext("/calendar", exchange -> serveFixture(exchange, "fixtures/advanced/calendar-widget.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        for (BrowserEngine engine : BrowserEngine.values()) {
            BrowserType browserType = engine.resolveBrowserType(playwright);
            browsers.put(engine, browserType.launch(new BrowserType.LaunchOptions().setHeadless(true)));
        }

        locatorResolver = new PlaywrightLocatorResolver();
        AdvancedElementStrategyRegistry registry = new AdvancedElementStrategyRegistry(List.of(
                new ContenteditableStrategyHandler(),
                new RichTextFormattingHandler(),
                new CalendarStrategyHandler()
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
                "proj-cross-browser",
                step,
                1,
                result,
                10000,
                objectId -> new TestObject(objectId, objectName, List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, selector, 1, true, null)))
        );
    }

    @ParameterizedTest(name = "Engine: {0} - Contenteditable Plain Text Insertion")
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-01: Contenteditable plain text REPLACE and APPEND across browser engines")
    void testContenteditablePlainText(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/rich-text");

            TestStep stepReplace = new TestStep("s1", "Replace Text", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                    Map.of("text", "CrossBrowser Testing Text", "mode", "REPLACE"));
            StepExecutionResult res1 = executeStep(page, stepReplace, "#plain-editor", "Plain Contenteditable");
            assertThat(res1.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#plain-editor").innerText().trim()).isEqualTo("CrossBrowser Testing Text");

            TestStep stepAppend = new TestStep("s2", "Append Text", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-plain",
                    Map.of("text", " - Appended Tail", "mode", "APPEND"));
            StepExecutionResult res2 = executeStep(page, stepAppend, "#plain-editor", "Plain Contenteditable");
            assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#plain-editor").innerText().trim()).isEqualTo("CrossBrowser Testing Text - Appended Tail");
        }
    }

    @ParameterizedTest(name = "Engine: {0} - Quill Safe HTML Insertion")
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-02: Framework-safe HTML insertion into Quill editor across browser engines")
    void testQuillHtmlInsertion(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/rich-text");

            TestStep step = new TestStep("s3", "Insert Safe HTML", ActionType.SET_CONTENTEDITABLE_TEXT, "obj-quill",
                    Map.of("html", "<p>Cross-engine <b>strong</b> statement</p>", "mode", "INSERT_HTML"));
            StepExecutionResult res = executeStep(page, step, "#quill-editor", "Quill Editor");

            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#quill-editor b").innerText()).isEqualTo("strong");
            assertThat(page.locator("#quill-editor").innerText()).contains("Cross-engine");
        }
    }

    @ParameterizedTest(name = "Engine: {0} - Rich-Text Formatting Strategies")
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-03: Rich-text formatting operations across browser engines")
    void testRichTextFormatting(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/rich-text");

            // 1. Toolbar strategy: Bold via #btn-bold
            TestStep stepBold = new TestStep("s4", "Format Bold", ActionType.FORMAT_RICH_TEXT, "obj-tb",
                    Map.of("command", "BOLD", "selectAll", true));
            StepExecutionResult resBold = executeStep(page, stepBold, "#toolbar-editor", "Toolbar Editor");
            assertThat(resBold.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#toolbar-editor").innerHTML()).matches("(?s).*(<b>|<strong>|font-weight:\\s*(bold|700)).*");

            // 2. Framework API strategy: Quill Italic via quill.format('italic', true)
            TestStep stepItalic = new TestStep("s5", "Format Italic", ActionType.FORMAT_RICH_TEXT, "obj-quill",
                    Map.of("command", "ITALIC", "selectAll", true));
            StepExecutionResult resItalic = executeStep(page, stepItalic, "#quill-editor", "Quill Editor");
            assertThat(resItalic.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#quill-editor").innerHTML()).matches("(?s).*(<i>|<em>|font-style:\\s*italic).*");
        }
    }

    @ParameterizedTest(name = "Engine: {0} - Native Date and DateTime Inputs")
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-04: Native date and datetime-local input handling across browser engines")
    void testNativeDateInputs(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/calendar");

            // Native Date Input
            TestStep stepDate = new TestStep("s6", "Set Date", ActionType.SELECT_CALENDAR_DATE, "obj-date",
                    Map.of("date", "2026-12-25", "interactionMode", "AUTO"));
            StepExecutionResult resDate = executeStep(page, stepDate, "#native-date", "Native Date Input");
            assertThat(resDate.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#native-date").inputValue()).isEqualTo("2026-12-25");

            // Native DateTime Input with time preservation (initial: 2026-11-20T14:30)
            TestStep stepDateTime = new TestStep("s7", "Set DateTime", ActionType.SELECT_CALENDAR_DATE, "obj-datetime",
                    Map.of("date", "2026-12-31", "interactionMode", "AUTO"));
            StepExecutionResult resDateTime = executeStep(page, stepDateTime, "#native-datetime", "Native DateTime Input");
            assertThat(resDateTime.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#native-datetime").inputValue()).isEqualTo("2026-12-31T14:30");
        }
    }

    @ParameterizedTest(name = "Engine: {0} - Custom Calendar Month Traversal")
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-05: Custom calendar popover month traversal across browser engines")
    void testCustomCalendarTraversal(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/calendar");

            // Forward navigation from November 2026 to February 2027
            TestStep step = new TestStep("s8", "Forward Traversal", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                    Map.of("date", "2027-02-14", "interactionMode", "AUTO"));
            StepExecutionResult res = executeStep(page, step, "#custom-date-input", "Custom Date Input");
            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#custom-date-input").inputValue()).isEqualTo("2027-02-14");
        }
    }

    @ParameterizedTest(name = "Engine: {0} - Full Date Identity with Spillover Days")
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-06: Full Date Identity spillover day differentiation across browser engines")
    void testFullDateIdentitySpillover(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/calendar");

            // October 31 is visible in November view as .other-month spillover
            TestStep step = new TestStep("s9", "Select Spillover Day", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                    Map.of("date", "2026-10-31", "interactionMode", "AUTO"));
            StepExecutionResult res = executeStep(page, step, "#custom-date-input", "Custom Date Input");
            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#custom-date-input").inputValue()).isEqualTo("2026-10-31");
        }
    }

    @ParameterizedTest(name = "Engine: {0} - Date Range Selection")
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-07: Date range selection across browser engines")
    void testDateRangeSelection(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/calendar");

            TestStep step = new TestStep("s10", "Select Date Range", ActionType.SELECT_CALENDAR_DATE, "obj-range",
                    Map.of("date", "2026-11-10", "endDate", "2026-11-20", "interactionMode", "AUTO"));
            StepExecutionResult res = executeStep(page, step, "#range-date-input", "Range Date Input");
            assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
            assertThat(page.locator("#range-date-input").inputValue()).contains("2026-11-10 to 2026-11-20");
        }
    }

    @ParameterizedTest(name = "Engine: {0} - Disabled Date Cell Rejection")
    @EnumSource(BrowserEngine.class)
    @DisplayName("CB-08: Disabled date rejection throws [DATE_DISABLED] across browser engines")
    void testDisabledDateRejection(BrowserEngine engine) {
        Browser browser = browsers.get(engine);
        try (BrowserContext ctx = browser.newContext(); Page page = ctx.newPage()) {
            page.navigate("http://127.0.0.1:" + port + "/calendar");

            // 2026-11-15 is disabled
            TestStep step = new TestStep("s11", "Select Disabled Date", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                    Map.of("date", "2026-11-15", "interactionMode", "AUTO"));

            assertThatThrownBy(() -> executeStep(page, step, "#custom-date-input", "Custom Date Input"))
                    .isInstanceOf(CalendarTraversalException.class)
                    .hasMessageContaining("[DATE_DISABLED]");
        }
    }
}
