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
import com.openautomate.service.execution.advanced.exceptions.CalendarTraversalException;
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
public class CalendarStrategyHandlerTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private CalendarStrategyHandler handler;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/calendar", exchange -> serveFixture(exchange, "fixtures/advanced/calendar-widget.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        locatorResolver = new PlaywrightLocatorResolver();
        handler = new CalendarStrategyHandler();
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
        page.navigate("http://127.0.0.1:" + port + "/calendar");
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
    @DisplayName("B3-CA-01: Set value on native HTML5 <input type='date'>")
    void testNativeDateInput() {
        TestStep step = new TestStep("s1", "Set Native Date", ActionType.SELECT_CALENDAR_DATE, "obj-native",
                Map.of("date", "2026-12-25", "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#native-date", "Native Date Input");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#native-date").inputValue()).isEqualTo("2026-12-25");
    }

    @Test
    @DisplayName("B3-CA-02: Set value on native HTML5 <input type='datetime-local'> with time preservation")
    void testNativeDateTimeInput() {
        // Initially 2026-11-20T14:30. Changing date to 2026-12-31 should preserve T14:30
        TestStep step = new TestStep("s2", "Set Native DateTime", ActionType.SELECT_CALENDAR_DATE, "obj-dt",
                Map.of("date", "2026-12-31", "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#native-datetime", "Native DateTime Input");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#native-datetime").inputValue()).isEqualTo("2026-12-31T14:30");
    }

    @Test
    @DisplayName("B3-CA-03: Framework-controlled native date input synchronizes application state")
    void testFrameworkControlledNativeDate() {
        TestStep step = new TestStep("s3", "Set Framework Date", ActionType.SELECT_CALENDAR_DATE, "obj-fw",
                Map.of("date", "2026-12-15", "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#framework-date", "Framework Date Input");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#framework-date").inputValue()).isEqualTo("2026-12-15");
        assertThat(page.locator("#framework-date").getAttribute("data-app-committed")).isEqualTo("2026-12-15");
        assertThat(page.locator("#framework-state-display").innerText()).contains("2026-12-15");
    }

    @Test
    @DisplayName("B3-CA-04: Application validation failure on native date input throws [DATE_COMMIT_VERIFICATION_FAILED]")
    void testNativeDateValidationFailure() {
        // #validating-date has max="2026-12-01". Setting 2026-12-25 fails validation.
        TestStep step = new TestStep("s4", "Set Invalid Date", ActionType.SELECT_CALENDAR_DATE, "obj-val",
                Map.of("date", "2026-12-25", "interactionMode", "AUTO"));

        assertThatThrownBy(() -> executeStep(step, "#validating-date", "Validating Date Input"))
                .isInstanceOf(CalendarTraversalException.class)
                .hasMessageContaining("[DATE_COMMIT_VERIFICATION_FAILED]");
    }

    @Test
    @DisplayName("B3-CA-05: Select date in custom calendar widget (same month)")
    void testCustomCalendarSameMonth() {
        TestStep step = new TestStep("s5", "Select Date Same Month", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                Map.of("date", "2026-11-25", "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#custom-date-input", "Custom Date Input");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#custom-date-input").inputValue()).isEqualTo("2026-11-25");
    }

    @Test
    @DisplayName("B3-CA-06: Select date in custom calendar widget with forward month navigation")
    void testCustomCalendarForwardMonth() {
        TestStep step = new TestStep("s6", "Select Future Date", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                Map.of("date", "2027-02-14", "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#custom-date-input", "Custom Date Input");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#custom-date-input").inputValue()).isEqualTo("2027-02-14");
    }

    @Test
    @DisplayName("B3-CA-07: Select date in custom calendar widget with backward month navigation")
    void testCustomCalendarBackwardMonth() {
        TestStep step = new TestStep("s7", "Select Past Date", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                Map.of("date", "2026-08-15", "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#custom-date-input", "Custom Date Input");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#custom-date-input").inputValue()).isEqualTo("2026-08-15");
    }

    @Test
    @DisplayName("B3-CA-08: Full Date Identity distinguishes spillover days with duplicate day numbers")
    void testFullDateIdentitySpilloverDifferentiation() {
        // In November 2026 view, October 31 is rendered as a spillover day with .other-month
        TestStep step = new TestStep("s8", "Select Spillover Day", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                Map.of("date", "2026-10-31", "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#custom-date-input", "Custom Date Input");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#custom-date-input").inputValue()).isEqualTo("2026-10-31");
    }

    @Test
    @DisplayName("B3-CA-09: Reject disabled date cell with [DATE_DISABLED]")
    void testDisabledDateRejection() {
        // 2026-11-15 is explicitly marked disabled in fixture
        TestStep step = new TestStep("s9", "Select Disabled Date", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                Map.of("date", "2026-11-15", "interactionMode", "AUTO"));

        assertThatThrownBy(() -> executeStep(step, "#custom-date-input", "Custom Date Input"))
                .isInstanceOf(CalendarTraversalException.class)
                .hasMessageContaining("[DATE_DISABLED]");
    }

    @Test
    @DisplayName("B3-CA-10: Select date range (start and end date)")
    void testDateRangeSelection() {
        TestStep step = new TestStep("s10", "Select Date Range", ActionType.SELECT_CALENDAR_DATE, "obj-range",
                Map.of("date", "2026-11-10", "endDate", "2026-11-20", "interactionMode", "AUTO"));

        StepExecutionResult res = executeStep(step, "#range-date-input", "Range Date Input");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#range-date-input").inputValue()).contains("2026-11-10 to 2026-11-20");
    }

    @Test
    @DisplayName("B3-CA-11: Broken calendar popover closure without commit throws [DATE_COMMIT_VERIFICATION_FAILED]")
    void testBrokenCalendarCommitVerificationFailure() {
        TestStep step = new TestStep("s11", "Broken Calendar Step", ActionType.SELECT_CALENDAR_DATE, "obj-broken",
                Map.of("date", "2026-11-25", "interactionMode", "AUTO"));

        assertThatThrownBy(() -> executeStep(step, "#broken-calendar-input", "Broken Calendar Input"))
                .isInstanceOf(CalendarTraversalException.class)
                .hasMessageContaining("[DATE_COMMIT_VERIFICATION_FAILED]");
    }

    @Test
    @DisplayName("B3-CA-12: Reject endDate preceding date parameter")
    void testRejectEndDatePrecedingDate() {
        TestStep step = new TestStep("s12", "Inverted Range", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                Map.of("date", "2026-11-20", "endDate", "2026-11-10"));

        assertThatThrownBy(() -> executeStep(step, "#custom-date-input", "Custom Date Input"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be earlier than startDate");
    }

    @Test
    @DisplayName("B3-CA-13: Reject non-ISO date format parameter")
    void testRejectMalformedDateFormat() {
        TestStep step = new TestStep("s13", "Bad Format Date", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                Map.of("date", "11/20/2026"));

        assertThatThrownBy(() -> executeStep(step, "#custom-date-input", "Custom Date Input"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Expected YYYY-MM-DD");
    }

    @Test
    @DisplayName("B3-CA-14: CALENDAR_ONLY rejection on pure native input without popover")
    void testCalendarOnlyModeOnPureNativeInput() {
        TestStep step = new TestStep("s14", "Calendar Only on Native", ActionType.SELECT_CALENDAR_DATE, "obj-native",
                Map.of("date", "2026-12-25", "interactionMode", "CALENDAR_ONLY"));

        assertThatThrownBy(() -> executeStep(step, "#native-date", "Native Date Input"))
                .isInstanceOf(CalendarTraversalException.class)
                .hasMessageContaining("[CALENDAR_TRAVERSAL_FAILED]");
    }

    @Test
    @DisplayName("B3-CA-15: Cooperative cancellation support")
    void testCooperativeCancellation() {
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s15", "Cancelled Step", ActionType.SELECT_CALENDAR_DATE, "obj-custom",
                Map.of("date", "2026-11-25"));
        StepExecutionResult result = new StepExecutionResult(step.getId(), 1, step.getName(), step.getAction());

        StepExecutionResult res = dispatcher.dispatch(
                sessionContext,
                "proj-1",
                step,
                1,
                result,
                5000,
                objectId -> new TestObject(objectId, "Custom Date Input", List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#custom-date-input", 1, true, null)))
        );

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }
}
