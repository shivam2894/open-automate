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
import com.openautomate.service.execution.advanced.exceptions.TableCellNotFoundException;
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
public class TableGridStrategyHandlerTest {

    private Playwright playwright;
    private Browser browser;
    private Page page;
    private HttpServer server;
    private int port;

    private PlaywrightLocatorResolver locatorResolver;
    private TableGridStrategyHandler handler;
    private AdvancedElementDispatcher dispatcher;

    @BeforeAll
    void setupAll() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/table", exchange -> serveFixture(exchange, "fixtures/advanced/table-grid-widget.html"));
        server.start();
        port = server.getAddress().getPort();

        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        locatorResolver = new PlaywrightLocatorResolver();
        handler = new TableGridStrategyHandler();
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
        page.navigate("http://127.0.0.1:" + port + "/table");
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

    private TestObject createTableObject(String id, String selector) {
        return new TestObject(id, id, List.of(new TestObjectLocator("loc-1", LocatorStrategy.CSS, selector, 1, true, null)));
    }

    @Test
    @DisplayName("B4-TBL-01: Click cell by rowIndex and columnIndex")
    void testClickCellByRowAndColIndex() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s1", "Click Cell", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowIndex", 0, "columnIndex", 2, "operation", "CLICK"));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "s1", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 1, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("B4-TBL-02: Click cell by row predicate and columnHeader")
    void testClickCellByRowPredicateAndColHeader() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s2", "Click Cell", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowMatchColumn", "User", "rowMatchValue", "Bob Jones", "columnHeader", "Status", "operation", "CLICK"));
        StepExecutionResult result = new StepExecutionResult("s2", 2, "s2", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 2, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("B4-TBL-03: Click cell by rowKey")
    void testClickCellByRowKey() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s3", "Click Cell Key", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowKey", "user-2", "columnHeader", "User", "operation", "CLICK"));
        StepExecutionResult result = new StepExecutionResult("s3", 3, "s3", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 3, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("B4-TBL-04: Read cell value")
    void testReadCellValue() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s4", "Read Cell", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowIndex", 1, "columnHeader", "User", "operation", "READ"));
        StepExecutionResult result = new StepExecutionResult("s4", 4, "s4", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 4, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(result.getDiagnostic()).contains("cellText=Bob Jones");
    }

    @Test
    @DisplayName("B4-TBL-05: Verify cell value successfully")
    void testVerifyCellValueSuccess() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s5", "Verify Cell", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowMatchColumn", "User", "rowMatchValue", "Alice Smith", "columnHeader", "Role", "operation", "VERIFY_VALUE", "cellValue", "Admin"));
        StepExecutionResult result = new StepExecutionResult("s5", 5, "s5", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 5, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("B4-TBL-06: Verify cell value mismatch throws [TABLE_CELL_VALUE_MISMATCH]")
    void testVerifyCellValueMismatchThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s6", "Verify Mismatch", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowMatchColumn", "User", "rowMatchValue", "Alice Smith", "columnHeader", "Role", "operation", "VERIFY_VALUE", "cellValue", "SuperAdmin"));
        StepExecutionResult result = new StepExecutionResult("s6", 6, "s6", ActionType.INTERACT_TABLE_CELL);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 6, result, 5000,
                id -> createTableObject("users-table", "#users-table")))
                .isInstanceOf(TableCellNotFoundException.class)
                .hasMessageContaining("[TABLE_CELL_VALUE_MISMATCH]");
    }

    @Test
    @DisplayName("B4-TBL-07: Edit cell value and commit with verification")
    void testSetCellValueWithInlineEditorAndCommit() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s7", "Edit Cell", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowMatchColumn", "User", "rowMatchValue", "Alice Smith", "columnHeader", "Role", "operation", "SET_VALUE", "cellValue", "SuperUser", "commitMode", "ENTER"));
        StepExecutionResult result = new StepExecutionResult("s7", 7, "s7", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 7, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        // Verify committed DOM text
        String updatedRole = page.locator("#users-table tbody tr").first().locator(".col-role").innerText().trim();
        assertThat(updatedRole).isEqualTo("SuperUser");
    }

    @Test
    @DisplayName("B4-TBL-08: Target nested control inside cell (e.g. Delete button)")
    void testTargetNestedControlInsideCell() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s8", "Click Delete", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowIndex", 0, "columnHeader", "Actions", "targetControlSelector", "button.delete-btn", "operation", "CLICK"));
        StepExecutionResult result = new StepExecutionResult("s8", 8, "s8", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 8, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("B4-TBL-09: Row ambiguity throws [TABLE_ROW_AMBIGUOUS]")
    void testRowAmbiguityThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        // Duplicate user 'Charlie Brown' exists on rows 2 and 3
        TestStep step = new TestStep("s9", "Ambiguous Row", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowMatchColumn", "User", "rowMatchValue", "Charlie Brown", "columnHeader", "Status", "operation", "CLICK"));
        StepExecutionResult result = new StepExecutionResult("s9", 9, "s9", ActionType.INTERACT_TABLE_CELL);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 9, result, 5000,
                id -> createTableObject("users-table", "#users-table")))
                .isInstanceOf(TableCellNotFoundException.class)
                .hasMessageContaining("[TABLE_ROW_AMBIGUOUS]");
    }

    @Test
    @DisplayName("B4-TBL-10: Column not found throws [TABLE_COLUMN_NOT_FOUND]")
    void testColumnNotFoundThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s10", "Missing Col", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowIndex", 0, "columnHeader", "NonExistentHeader", "operation", "CLICK"));
        StepExecutionResult result = new StepExecutionResult("s10", 10, "s10", ActionType.INTERACT_TABLE_CELL);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 10, result, 5000,
                id -> createTableObject("users-table", "#users-table")))
                .isInstanceOf(TableCellNotFoundException.class)
                .hasMessageContaining("[TABLE_COLUMN_NOT_FOUND]");
    }

    @Test
    @DisplayName("B4-TBL-11: Row not found throws [TABLE_ROW_NOT_FOUND]")
    void testRowNotFoundThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s11", "Missing Row", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowMatchColumn", "User", "rowMatchValue", "Zoe Unknown", "columnHeader", "Status", "operation", "CLICK"));
        StepExecutionResult result = new StepExecutionResult("s11", 11, "s11", ActionType.INTERACT_TABLE_CELL);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 11, result, 5000,
                id -> createTableObject("users-table", "#users-table")))
                .isInstanceOf(TableCellNotFoundException.class)
                .hasMessageContaining("[TABLE_ROW_NOT_FOUND]");
    }

    @Test
    @DisplayName("B4-TBL-12: Cell commit failure throws [TABLE_CELL_COMMIT_FAILED]")
    void testCellCommitFailureThrowsException() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s12", "Broken Commit", ActionType.INTERACT_TABLE_CELL, "broken-table",
                Map.of("rowIndex", 0, "columnHeader", "Value", "operation", "SET_VALUE", "cellValue", "CommittedVal"));
        StepExecutionResult result = new StepExecutionResult("s12", 12, "s12", ActionType.INTERACT_TABLE_CELL);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 12, result, 5000,
                id -> createTableObject("broken-table", "#broken-table")))
                .isInstanceOf(TableCellNotFoundException.class)
                .hasMessageContaining("[TABLE_CELL_COMMIT_FAILED]");
    }

    @Test
    @DisplayName("B4-TBL-13: ARIA Data Grid cell interaction and edit")
    void testAriaGridCellInteraction() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s13", "Aria Grid", ActionType.INTERACT_TABLE_CELL, "aria-grid",
                Map.of("rowKey", "proj-alpha", "columnHeader", "Project Name", "operation", "SET_VALUE", "cellValue", "Alpha Prime"));
        StepExecutionResult result = new StepExecutionResult("s13", 13, "s13", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 13, result, 5000,
                id -> createTableObject("aria-grid", "#aria-grid"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String updated = page.locator("#aria-grid [data-row-key='proj-alpha'] .editable-gridcell").innerText().trim();
        assertThat(updated).isEqualTo("Alpha Prime");
    }

    @Test
    @DisplayName("B4-TBL-14: Select row via row checkbox")
    void testSelectRowViaCheckbox() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s14", "Select Row", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowIndex", 0, "columnIndex", 0, "operation", "SELECT_ROW"));
        StepExecutionResult result = new StepExecutionResult("s14", 14, "s14", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 14, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        boolean isChecked = page.locator("#users-table tbody tr").first().locator("input[type='checkbox']").isChecked();
        assertThat(isChecked).isTrue();
    }

    @Test
    @DisplayName("B4-TBL-15: Cooperative cancellation returns CANCELLED")
    void testCooperativeCancellation() {
        BrowserSessionContext sessionContext = createContext(page);
        sessionContext.setCancelled(true);

        TestStep step = new TestStep("s15", "Cancelled", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowIndex", 0, "columnIndex", 2, "operation", "CLICK"));
        StepExecutionResult result = new StepExecutionResult("s15", 15, "s15", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 15, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.CANCELLED);
    }

    @Test
    @DisplayName("B4-TBL-16: Framework-controlled grid inline edit and commit")
    void testFrameworkControlledGridCommit() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s16", "Framework Grid Edit", ActionType.INTERACT_TABLE_CELL, "framework-grid",
                Map.of("rowKey", "prod-1", "columnHeader", "Price", "operation", "SET_VALUE", "cellValue", "$29.99", "commitMode", "ENTER"));
        StepExecutionResult result = new StepExecutionResult("s16", 16, "s16", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 16, result, 5000,
                id -> createTableObject("framework-grid", "#framework-grid"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String price = page.locator("#fw-cell-price").innerText().trim();
        assertThat(price).isEqualTo("$29.99");
    }

    @Test
    @DisplayName("B4-TBL-17: Cell value that reverts after commit throws [TABLE_CELL_COMMIT_FAILED]")
    void testRevertingCellValueThrowsCommitFailed() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s17", "Reverting Edit", ActionType.INTERACT_TABLE_CELL, "reverting-table",
                Map.of("rowIndex", 0, "columnHeader", "Score", "operation", "SET_VALUE", "cellValue", "100", "commitMode", "ENTER"));
        StepExecutionResult result = new StepExecutionResult("s17", 17, "s17", ActionType.INTERACT_TABLE_CELL);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 17, result, 5000,
                id -> createTableObject("reverting-table", "#reverting-table")))
                .isInstanceOf(TableCellNotFoundException.class)
                .hasMessageContaining("[TABLE_CELL_COMMIT_FAILED]");
    }

    @Test
    @DisplayName("B4-TBL-18: Cancellation during editing via ESCAPE leaves cell uncommitted")
    void testCancelCellEditingViaEscape() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s18", "Cancel Edit", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowIndex", 0, "columnHeader", "Role", "operation", "SET_VALUE", "cellValue", "TemporaryDraft", "commitMode", "ESCAPE"));
        StepExecutionResult result = new StepExecutionResult("s18", 18, "s18", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 18, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String currentRole = page.locator("#users-table tbody tr").first().locator("td.col-role").innerText().trim();
        // Should not have committed TemporaryDraft
        assertThat(currentRole).isNotEqualTo("TemporaryDraft");
    }

    @Test
    @DisplayName("B4-TBL-19: Validation failure keeping active editor unclosed throws [TABLE_CELL_COMMIT_FAILED]")
    void testCommitValidationFailureLeavesEditorOpenThrowsCommitFailed() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s19", "Invalid Edit", ActionType.INTERACT_TABLE_CELL, "validation-table",
                Map.of("rowIndex", 0, "columnHeader", "Quantity", "operation", "SET_VALUE", "cellValue", "-5", "commitMode", "ENTER"));
        StepExecutionResult result = new StepExecutionResult("s19", 19, "s19", ActionType.INTERACT_TABLE_CELL);

        assertThatThrownBy(() -> dispatcher.dispatch(sessionContext, "proj-1", step, 19, result, 5000,
                id -> createTableObject("validation-table", "#validation-table")))
                .isInstanceOf(TableCellNotFoundException.class)
                .hasMessageContaining("[TABLE_CELL_COMMIT_FAILED]");
    }

    @Test
    @DisplayName("B4-TBL-20: Commit interaction that produces no value change succeeds and closes editor")
    void testCommitUnchangedCellValueSucceeds() {
        BrowserSessionContext sessionContext = createContext(page);
        TestStep step = new TestStep("s20", "Unchanged Edit", ActionType.INTERACT_TABLE_CELL, "users-table",
                Map.of("rowIndex", 0, "columnHeader", "Role", "operation", "SET_VALUE", "cellValue", "Admin", "commitMode", "ENTER"));
        StepExecutionResult result = new StepExecutionResult("s20", 20, "s20", ActionType.INTERACT_TABLE_CELL);

        dispatcher.dispatch(sessionContext, "proj-1", step, 20, result, 5000,
                id -> createTableObject("users-table", "#users-table"));

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        String currentRole = page.locator("#users-table tbody tr").first().locator("td.col-role").innerText().trim();
        assertThat(currentRole).isEqualTo("Admin");
    }
}
