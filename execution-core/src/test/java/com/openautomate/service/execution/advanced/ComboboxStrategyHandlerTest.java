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
import com.openautomate.service.execution.advanced.exceptions.OptionNotFoundException;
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
public class ComboboxStrategyHandlerTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private ComboboxStrategyHandler handler;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/combobox", exchange -> serveFixture(exchange, "fixtures/advanced/aria-combobox.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        locatorResolver = new PlaywrightLocatorResolver();
        handler = new ComboboxStrategyHandler();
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
        page.navigate("http://127.0.0.1:" + port + "/combobox");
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
    @DisplayName("B2-CB-01: Select option in W3C ARIA combobox by accessible optionText")
    void testSelectOptionByText() {
        TestStep step = new TestStep("s1", "Select Country", ActionType.SELECT_COMBOBOX_OPTION, "obj-cb",
                Map.of("optionText", "Canada", "selectionMode", "SINGLE"));

        StepExecutionResult res = executeStep(step, "#w3c-cb-input", "Country Combobox");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#opt-ca").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#w3c-cb-input").inputValue()).isEqualTo("Canada");
    }

    @Test
    @DisplayName("B2-CB-02: Select option in W3C ARIA combobox by 0-based optionIndex")
    void testSelectOptionByIndex() {
        TestStep step = new TestStep("s2", "Select Index 4", ActionType.SELECT_COMBOBOX_OPTION, "obj-cb",
                Map.of("optionIndex", 4, "selectionMode", "SINGLE"));

        StepExecutionResult res = executeStep(step, "#w3c-cb-input", "Country Combobox");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#opt-in").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#w3c-cb-input").inputValue()).isEqualTo("India");
    }

    @Test
    @DisplayName("B2-CB-03: Searchable autocomplete combobox types query and selects filtered option")
    void testSearchableComboboxQueryAndSelect() {
        TestStep step = new TestStep("s3", "Search Fruit", ActionType.SELECT_COMBOBOX_OPTION, "obj-search",
                Map.of("searchQuery", "blue", "optionText", "Blueberry", "selectionMode", "SINGLE"));

        StepExecutionResult res = executeStep(step, "#search-input", "Fruit Search Combobox");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#fruit-blueberry").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#search-input").inputValue()).isEqualTo("Blueberry");
    }

    @Test
    @DisplayName("B2-CB-04: Multi-select token dropdown selects multiple options and verifies chip rendering")
    void testMultiSelectWithTokens() {
        TestStep step = new TestStep("s4", "Select Skills", ActionType.SELECT_COMBOBOX_OPTION, "obj-multi",
                Map.of("selectionMode", "MULTI", "optionValues", List.of("Java", "TypeScript", "Rust")));

        StepExecutionResult res = executeStep(step, "#multi-trigger", "Skills Multi Combobox");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#skill-java").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#skill-typescript").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#skill-rust").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#multi-tokens .token-chip").count()).isEqualTo(3);
    }

    @Test
    @DisplayName("B2-CB-05: Multi-select with preserveExisting retains earlier tokens without duplicates")
    void testMultiSelectPreserveExisting() {
        // Step A: Select initial
        TestStep step1 = new TestStep("s4a", "Initial Skills", ActionType.SELECT_COMBOBOX_OPTION, "obj-multi",
                Map.of("selectionMode", "MULTI", "optionValues", List.of("Java")));
        executeStep(step1, "#multi-trigger", "Skills Multi Combobox");

        // Step B: Select with preserveExisting: true
        TestStep step2 = new TestStep("s4b", "Append Skill", ActionType.SELECT_COMBOBOX_OPTION, "obj-multi",
                Map.of("selectionMode", "MULTI", "optionValues", List.of("Playwright"), "preserveExisting", true));
        StepExecutionResult res2 = executeStep(step2, "#multi-trigger", "Skills Multi Combobox");

        assertThat(res2.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#skill-java").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#skill-playwright").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#multi-tokens .token-chip").count()).isEqualTo(2);
    }

    @Test
    @DisplayName("B2-CB-06: Clear all mode removes all active tokens")
    void testClearAllTokens() {
        TestStep step1 = new TestStep("s5a", "Select Multi", ActionType.SELECT_COMBOBOX_OPTION, "obj-multi",
                Map.of("selectionMode", "MULTI", "optionValues", List.of("Java", "Python")));
        executeStep(step1, "#multi-trigger", "Skills Multi Combobox");
        assertThat(page.locator("#multi-tokens .token-chip").count()).isEqualTo(2);

        TestStep clearStep = new TestStep("s5b", "Clear All", ActionType.SELECT_COMBOBOX_OPTION, "obj-multi",
                Map.of("selectionMode", "CLEAR_ALL"));
        StepExecutionResult clearRes = executeStep(clearStep, "#multi-trigger", "Skills Multi Combobox");

        assertThat(clearRes.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#multi-tokens .token-chip").count()).isEqualTo(0);
    }

    @Test
    @DisplayName("B2-CB-07: Portal-rendered overlay resolved via explicit portalRoot")
    void testPortalRenderedDropdown() {
        TestStep step = new TestStep("s6", "Select Org", ActionType.SELECT_COMBOBOX_OPTION, "obj-portal",
                Map.of("portalRoot", "#portal-container", "optionText", "Globex International", "selectionMode", "SINGLE"));

        StepExecutionResult res = executeStep(step, "#portal-trigger", "Organization Combobox");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#org-globex").getAttribute("aria-selected")).isEqualTo("true");
        assertThat(page.locator("#portal-trigger").innerText()).isEqualTo("Globex International");
    }

    @Test
    @DisplayName("B2-CB-08: Native <select> element handled cleanly")
    void testNativeSelectElement() {
        TestStep step = new TestStep("s7", "Select Mercedes", ActionType.SELECT_COMBOBOX_OPTION, "obj-native",
                Map.of("optionText", "Mercedes", "selectionMode", "SINGLE"));

        StepExecutionResult res = executeStep(step, "#native-select", "Native Car Select");

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(page.locator("#native-select").inputValue()).isEqualTo("mercedes");
    }

    @Test
    @DisplayName("B2-CB-09: Disabled option rejected with typed ElementNotInteractableException [ELEMENT_DISABLED]")
    void testDisabledOptionRejection() {
        TestStep step = new TestStep("s8", "Select Disabled Option", ActionType.SELECT_COMBOBOX_OPTION, "obj-cb",
                Map.of("optionText", "North Korea (Disabled)", "selectionMode", "SINGLE"));

        assertThatThrownBy(() -> executeStep(step, "#w3c-cb-input", "Country Combobox"))
                .isInstanceOf(ElementNotInteractableException.class)
                .hasMessageContaining("[ELEMENT_DISABLED]");
    }

    @Test
    @DisplayName("B2-CB-10: Non-existent option throws typed OptionNotFoundException [OPTION_NOT_FOUND]")
    void testOptionNotFound() {
        TestStep step = new TestStep("s9", "Select NonExistent", ActionType.SELECT_COMBOBOX_OPTION, "obj-cb",
                Map.of("optionText", "Atlantis", "selectionMode", "SINGLE"));

        assertThatThrownBy(() -> executeStep(step, "#w3c-cb-input", "Country Combobox"))
                .isInstanceOf(OptionNotFoundException.class)
                .hasMessageContaining("[OPTION_NOT_FOUND]");
    }

    @Test
    @DisplayName("B2-CB-11: Ambiguous option match without exactMatch throws typed OptionNotFoundException [AMBIGUOUS_OPTION_MATCH]")
    void testAmbiguousOptionMatch() {
        TestStep step = new TestStep("s10", "Select Duplicate", ActionType.SELECT_COMBOBOX_OPTION, "obj-ambig",
                Map.of("optionText", "Duplicate Label", "selectionMode", "SINGLE"));

        assertThatThrownBy(() -> executeStep(step, "#ambiguous-input", "Ambiguous Combobox"))
                .isInstanceOf(OptionNotFoundException.class)
                .hasMessageContaining("[AMBIGUOUS_OPTION_MATCH]");
    }

    @Test
    @DisplayName("B2-CB-12: Cooperative cancellation before execution returns CANCELLED")
    void testCooperativeCancellation() {
        BrowserSessionContext sessionContext = new BrowserSessionContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s11", "Cancel Step", ActionType.SELECT_COMBOBOX_OPTION, "obj-cb",
                Map.of("optionText", "Canada", "selectionMode", "SINGLE"));
        StepExecutionResult result = new StepExecutionResult("s11", 1, "Cancel Step", ActionType.SELECT_COMBOBOX_OPTION);

        StepExecutionResult res = dispatcher.dispatch(
                sessionContext,
                "proj-1",
                step,
                1,
                result,
                5000,
                objectId -> new TestObject(objectId, "CB", List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, "#w3c-cb-input", 1, true, null)))
        );

        assertThat(res.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }
}
