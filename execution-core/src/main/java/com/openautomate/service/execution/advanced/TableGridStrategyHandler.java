package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.MouseButton;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.advanced.exceptions.TableCellNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Universal handler for INTERACT_TABLE_CELL.
 * Automates conventional HTML tables and ARIA-based data grids with deterministic row/column
 * resolution, ambiguity detection, cell interactions, and verified inline editing commits.
 */
public class TableGridStrategyHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(TableGridStrategyHandler.class);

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
        if (classification == null) {
            return true;
        }
        return classification.isGrid()
                || classification.isGridRow()
                || classification.isGridCell()
                || "table".equalsIgnoreCase(classification.tagName())
                || "tbody".equalsIgnoreCase(classification.tagName())
                || "div".equalsIgnoreCase(classification.tagName());
    }

    @Override
    public StepExecutionResult execute(StrategyExecutionContext context) {
        StepExecutionResult result = context.result();
        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            return result;
        }

        Map<String, Object> params = context.step().getParameters() != null ? context.step().getParameters() : Collections.emptyMap();
        String targetName = context.resolvedLocator() != null && context.resolvedLocator().getTestObject() != null
                ? context.resolvedLocator().getTestObject().getName() : context.step().getObjectId();

        Locator tableLocator = context.targetLocator();
        if (tableLocator == null || tableLocator.count() == 0) {
            throw TableCellNotFoundException.tableNotFound(
                    "Table or grid container '" + targetName + "' not found on page.");
        }

        Locator container = tableLocator.first();
        // Normalize to enclosing table or grid if locator resolved to a row, cell, or header
        Locator enclosingTable = container.locator("xpath=ancestor-or-self::*[self::table or @role='grid' or @role='treegrid'][1]");
        if (enclosingTable.count() > 0) {
            container = enclosingTable.first();
        }

        // 1. Resolve Column Index
        int resolvedColIndex = resolveColumnIndex(container, params);

        // 2. Resolve Row Locator
        Locator rowLocator = resolveRowLocator(container, params, resolvedColIndex);

        // 3. Resolve Target Cell
        Locator cells = rowLocator.locator("td, [role='gridcell'], [role='cell']");
        int cellCount = cells.count();
        if (cellCount == 0 || resolvedColIndex >= cellCount) {
            throw TableCellNotFoundException.cellNotFound(
                    "Cell at column index " + resolvedColIndex + " not found in resolved row (row has " + cellCount + " cells).",
                    "column index < " + cellCount,
                    String.valueOf(resolvedColIndex)
            );
        }

        Locator targetCell = cells.nth(resolvedColIndex);

        // Check if targeting a nested control inside cell
        Locator interactionTarget = targetCell;
        String targetControlSelector = getString(params, "targetControlSelector");
        if (targetControlSelector != null && !targetControlSelector.isBlank()) {
            Locator nested = targetCell.locator(targetControlSelector).first();
            if (nested.count() == 0) {
                throw TableCellNotFoundException.cellNotFound(
                        "Nested control '" + targetControlSelector + "' not found in target cell.",
                        targetControlSelector, "none"
                );
            }
            interactionTarget = nested;
        }

        // 4. Perform Operation
        String operation = getString(params, "operation");
        if (operation == null || operation.isBlank()) {
            operation = "CLICK";
        }
        operation = operation.trim().toUpperCase();

        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            return result;
        }

        executeCellOperation(container, rowLocator, targetCell, interactionTarget, operation, params, context);

        result.setStatus(StepExecutionStatus.PASSED);
        return result;
    }

    private int resolveColumnIndex(Locator container, Map<String, Object> params) {
        if (params.containsKey("columnIndex") && params.get("columnIndex") != null) {
            try {
                int colIdx = Integer.parseInt(String.valueOf(params.get("columnIndex")).trim());
                if (colIdx < 0) {
                    throw TableCellNotFoundException.columnNotFound("Column index cannot be negative: " + colIdx, ">= 0", String.valueOf(colIdx));
                }
                return colIdx;
            } catch (NumberFormatException nfe) {
                throw TableCellNotFoundException.columnNotFound("Invalid non-numeric columnIndex: " + params.get("columnIndex"), "integer", String.valueOf(params.get("columnIndex")));
            }
        }

        String columnHeader = getString(params, "columnHeader");
        if (columnHeader == null || columnHeader.isBlank()) {
            throw TableCellNotFoundException.columnNotFound("Either 'columnIndex' or 'columnHeader' must be provided.", "columnIndex or columnHeader", "none");
        }

        String targetHeader = columnHeader.trim();

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> headers = (List<Map<String, Object>>) container.evaluate("""
                (el) => {
                    let ths = el.querySelectorAll('thead th, thead [role="columnheader"], [role="columnheader"]');
                    if (ths.length === 0) {
                        ths = el.querySelectorAll('tr:first-child th, tr:first-child td');
                    }
                    const result = [];
                    ths.forEach((th, idx) => {
                        result.push({
                            index: idx,
                            text: (th.innerText || th.textContent || '').trim(),
                            ariaLabel: (th.getAttribute('aria-label') || '').trim(),
                            colId: (th.getAttribute('data-col-id') || th.getAttribute('data-field') || th.getAttribute('id') || '').trim()
                        });
                    });
                    return result;
                }
                """);

        if (headers == null || headers.isEmpty()) {
            throw TableCellNotFoundException.columnNotFound(
                    "No column headers found in table to match header '" + targetHeader + "'.", targetHeader, "no headers found");
        }

        List<Integer> matchingIndices = new ArrayList<>();
        for (Map<String, Object> h : headers) {
            String text = (String) h.get("text");
            String ariaLabel = (String) h.get("ariaLabel");
            String colId = (String) h.get("colId");
            int idx = ((Number) h.get("index")).intValue();

            if (targetHeader.equalsIgnoreCase(text) || targetHeader.equalsIgnoreCase(ariaLabel) || targetHeader.equalsIgnoreCase(colId)) {
                matchingIndices.add(idx);
            }
        }

        if (matchingIndices.isEmpty()) {
            // Partial match fallback
            for (Map<String, Object> h : headers) {
                String text = (String) h.get("text");
                int idx = ((Number) h.get("index")).intValue();
                if (text != null && text.toLowerCase().contains(targetHeader.toLowerCase())) {
                    matchingIndices.add(idx);
                }
            }
        }

        if (matchingIndices.isEmpty()) {
            throw TableCellNotFoundException.columnNotFound(
                    "Column header '" + targetHeader + "' not found among available headers: " + headers.stream().map(h -> h.get("text")).toList(),
                    targetHeader,
                    "not found"
            );
        }

        if (matchingIndices.size() > 1) {
            throw TableCellNotFoundException.columnAmbiguous(
                    "Column header '" + targetHeader + "' is ambiguous (matches " + matchingIndices.size() + " columns at indices " + matchingIndices + ").",
                    "single matching column",
                    matchingIndices.size() + " matches"
            );
        }

        return matchingIndices.get(0);
    }

    private Locator resolveRowLocator(Locator container, Map<String, Object> params, int resolvedColIndex) {
        Locator rows = container.locator("tbody tr, [role='row']:not([role='rowgroup']:has([role='columnheader']) [role='row'])");
        if (rows.count() == 0) {
            rows = container.locator("tr:not(thead tr):not(:has(th:only-child))");
        }

        // 1. Explicit rowIndex
        if (params.containsKey("rowIndex") && params.get("rowIndex") != null) {
            int rowIndex = Integer.parseInt(String.valueOf(params.get("rowIndex")).trim());
            int totalRows = rows.count();
            if (rowIndex < 0 || rowIndex >= totalRows) {
                throw TableCellNotFoundException.rowNotFound(
                        "Row index " + rowIndex + " out of bounds for table with " + totalRows + " rows.",
                        "0 <= rowIndex < " + totalRows,
                        String.valueOf(rowIndex)
                );
            }
            return rows.nth(rowIndex);
        }

        // 2. Stable rowKey
        String rowKey = getString(params, "rowKey");
        if (rowKey != null && !rowKey.isBlank()) {
            Locator keyMatch = container.locator("[data-row-key='" + rowKey + "'], [data-id='" + rowKey + "'], [id='" + rowKey + "']");
            int matchCount = keyMatch.count();
            if (matchCount == 0) {
                throw TableCellNotFoundException.rowNotFound("Row with key '" + rowKey + "' not found in table.", rowKey, "none");
            }
            if (matchCount > 1) {
                throw TableCellNotFoundException.rowAmbiguous("Row key '" + rowKey + "' matched " + matchCount + " rows.", "single row", matchCount + " matches");
            }
            return keyMatch.first();
        }

        // 3. Row predicate matching: rowMatchColumn + rowMatchValue
        String rowMatchColumn = getString(params, "rowMatchColumn");
        String rowMatchValue = getString(params, "rowMatchValue");
        if (rowMatchColumn != null && !rowMatchColumn.isBlank() && rowMatchValue != null) {
            Map<String, Object> matchColParam = new HashMap<>(params);
            matchColParam.put("columnHeader", rowMatchColumn);
            matchColParam.remove("columnIndex");
            int matchColIdx = resolveColumnIndex(container, matchColParam);

            boolean exactMatch = !Boolean.FALSE.equals(params.get("exactMatch"));

            @SuppressWarnings("unchecked")
            List<Integer> matchingRowIndices = (List<Integer>) container.evaluate("""
                    (el, arg) => {
                        const rows = el.querySelectorAll('tbody tr, [role="row"]');
                        const matches = [];
                        let dataRowIndex = 0;
                        rows.forEach((r) => {
                            // Skip header rows
                            if (r.querySelector('th') && !r.querySelector('td')) return;
                            const cells = r.querySelectorAll('td, [role="gridcell"], [role="cell"]');
                            if (cells.length > arg.colIdx) {
                                const txt = (cells[arg.colIdx].innerText || cells[arg.colIdx].textContent || '').trim();
                                const isMatch = arg.exact ? (txt === arg.val) : txt.toLowerCase().includes(arg.val.toLowerCase());
                                if (isMatch) {
                                    matches.push(dataRowIndex);
                                }
                            }
                            dataRowIndex++;
                        });
                        return matches;
                    }
                    """, Map.of("colIdx", matchColIdx, "val", rowMatchValue.trim(), "exact", exactMatch));

            if (matchingRowIndices == null || matchingRowIndices.isEmpty()) {
                throw TableCellNotFoundException.rowNotFound(
                        "No row found matching column '" + rowMatchColumn + "' with value '" + rowMatchValue + "'.",
                        rowMatchColumn + "='" + rowMatchValue + "'",
                        "no matching row"
                );
            }

            if (matchingRowIndices.size() > 1) {
                throw TableCellNotFoundException.rowAmbiguous(
                        "Predicate " + rowMatchColumn + "='" + rowMatchValue + "' matched " + matchingRowIndices.size() + " rows (indices " + matchingRowIndices + ").",
                        "single matching row",
                        matchingRowIndices.size() + " rows"
                );
            }

            return rows.nth(matchingRowIndices.get(0));
        }

        throw TableCellNotFoundException.rowNotFound(
                "Either 'rowIndex', 'rowKey', or ('rowMatchColumn' and 'rowMatchValue') must be provided to target table row.",
                "valid row identifier", "none"
        );
    }

    private void executeCellOperation(Locator container, Locator row, Locator cell, Locator target,
                                      String operation, Map<String, Object> params, StrategyExecutionContext context) {
        target.scrollIntoViewIfNeeded();

        switch (operation) {
            case "CLICK" -> target.click();
            case "DOUBLE_CLICK" -> target.dblclick();
            case "RIGHT_CLICK" -> target.click(new Locator.ClickOptions().setButton(MouseButton.RIGHT));
            case "HOVER" -> target.hover();
            case "SELECT_ROW" -> {
                Locator checkbox = row.locator("input[type='checkbox'], [role='checkbox'], input[type='radio'], [role='radio']").first();
                if (checkbox.count() > 0) {
                    checkbox.click();
                } else {
                    row.click();
                }
            }
            case "READ", "GET_TEXT" -> {
                String text = cell.innerText().trim();
                if (context.result() != null) {
                    context.result().setDiagnostic("cellText=" + text);
                }
            }
            case "VERIFY_VALUE" -> {
                String expected = getString(params, "cellValue");
                if (expected == null) {
                    expected = getString(params, "expectedValue");
                }
                String actual = cell.innerText().trim();
                boolean exact = !Boolean.FALSE.equals(params.get("exactMatch"));
                boolean matches = exact ? actual.equals(expected) : actual.toLowerCase().contains(String.valueOf(expected).toLowerCase());
                if (!matches) {
                    throw TableCellNotFoundException.valueMismatch(
                            "Table cell value verification failed. Expected '" + expected + "', got '" + actual + "'",
                            expected, actual
                    );
                }
            }
            case "SET_VALUE", "CLEAR" -> {
                String valueToSet = "SET_VALUE".equals(operation) ? getString(params, "cellValue") : "";
                if (valueToSet == null) {
                    valueToSet = "";
                }
                performCellEdit(cell, valueToSet, params, context);
            }
            default -> throw new IllegalArgumentException("Unsupported table cell operation: " + operation);
        }
    }

    private void performCellEdit(Locator cell, String newValue, Map<String, Object> params, StrategyExecutionContext context) {
        // 0. Detect whether cell initially contained a permanent input or was static text
        boolean hadExistingInput = Boolean.TRUE.equals(cell.evaluate("el => !!el.querySelector('input:not([type=\"hidden\"]):not([type=\"checkbox\"]):not([type=\"radio\"]), textarea, select')"));

        // 1. Identify or activate editor
        Locator editor = findActiveEditor(cell);
        if (editor == null) {
            // Trigger edit mode via double-click on cell
            cell.dblclick();
            editor = waitForEditor(cell, 2000);
        }

        if (editor == null) {
            // Try single click to activate
            cell.click();
            editor = waitForEditor(cell, 1500);
        }

        if (editor == null) {
            // Check if cell itself is contenteditable
            Boolean isEditable = (Boolean) cell.evaluate("el => el.isContentEditable || el.getAttribute('contenteditable') === 'true'");
            if (Boolean.TRUE.equals(isEditable)) {
                editor = cell;
            } else {
                throw TableCellNotFoundException.cellNotEditable(
                        "Target table cell is not editable (no input/textarea mounted and cell is not contenteditable).",
                        "editable input", "read-only cell"
                );
            }
        }

        // 2. Set value
        String tagName = (String) editor.evaluate("el => el.tagName ? el.tagName.toLowerCase() : ''");
        if ("select".equals(tagName)) {
            editor.selectOption(newValue);
        } else if ("input".equals(tagName) || "textarea".equals(tagName)) {
            editor.fill(newValue);
        } else {
            // Contenteditable or framework-controlled rich editor
            editor.click();
            boolean isMac = System.getProperty("os.name", "").toLowerCase().contains("mac");
            editor.page().keyboard().press(isMac ? "Meta+A" : "Control+A");
            editor.page().keyboard().press("Backspace");
            editor.page().keyboard().type(newValue);
            editor.evaluate("(el, val) => { el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); }", newValue);
        }

        // 3. Commit edit
        String commitMode = getString(params, "commitMode");
        if (commitMode == null || commitMode.isBlank() || "AUTO".equalsIgnoreCase(commitMode)) {
            commitMode = "ENTER";
        }
        commitMode = commitMode.trim().toUpperCase();

        switch (commitMode) {
            case "ENTER" -> editor.press("Enter");
            case "TAB" -> editor.press("Tab");
            case "BLUR" -> {
                // Perform real user-facing blur transition and trigger component blur handlers
                editor.evaluate("el => { el.dispatchEvent(new Event('change', { bubbles: true })); el.dispatchEvent(new Event('blur', { bubbles: true })); }");
                try {
                    editor.page().locator("body").click(new Locator.ClickOptions().setPosition(0, 0).setTimeout(1000));
                } catch (Exception ignored) {
                    editor.page().keyboard().press("Tab");
                }
            }
            case "ESCAPE", "CANCEL" -> {
                editor.press("Escape");
                return;
            }
            default -> editor.press("Enter");
        }

        // 4. Verify committed cell value in the grid and guard against unclosed editor or deferred reversion
        boolean committed = verifyCommittedValue(cell, newValue, hadExistingInput, 2500);
        if (!committed) {
            String actual = cell.innerText().trim();
            throw TableCellNotFoundException.commitFailed(
                    "Grid failed to commit edited cell value or value was reverted. Expected committed value '" + newValue + "', but cell displays '" + actual + "'.",
                    newValue, actual
            );
        }
    }

    private Locator findActiveEditor(Locator cell) {
        String customSelector = "input:not([type='hidden']):not([type='checkbox']):not([type='radio']), textarea, select, [contenteditable='true']";
        Locator candidate = cell.locator(customSelector).first();
        if (candidate.count() > 0 && candidate.isVisible()) {
            return candidate;
        }
        return null;
    }

    private Locator waitForEditor(Locator cell, int maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        while (System.currentTimeMillis() < deadline) {
            Locator editor = findActiveEditor(cell);
            if (editor != null) {
                return editor;
            }
            cell.page().waitForTimeout(50);
        }
        return null;
    }

    private boolean verifyCommittedValue(Locator cell, String expectedValue, boolean hadExistingInput, int maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        boolean sawExpectedValue = false;
        while (System.currentTimeMillis() < deadline) {
            if (!hadExistingInput) {
                // Transient editor pattern: the editor must close (unmount or become hidden),
                // and the cell's rendered text must reflect the committed value.
                Boolean editorStillMounted = (Boolean) cell.evaluate("""
                    el => {
                        const inp = el.querySelector('input:not([type="hidden"]):not([type="checkbox"]):not([type="radio"]), textarea');
                        if (!inp) return false;
                        const style = window.getComputedStyle(inp);
                        return style.display !== 'none' && style.visibility !== 'hidden';
                    }
                """);
                if (Boolean.FALSE.equals(editorStillMounted)) {
                    String text = cell.innerText().trim();
                    if (text.equals(expectedValue) || text.contains(expectedValue)) {
                        sawExpectedValue = true;
                        break;
                    }
                }
            } else {
                // Permanent input control: verify value persisted and is not marked invalid
                Boolean validAndCommitted = (Boolean) cell.evaluate("""
                    (el, expected) => {
                        const inp = el.querySelector('input, textarea, select');
                        if (!inp) return false;
                        if (inp.getAttribute('aria-invalid') === 'true' || inp.classList.contains('is-invalid')) return false;
                        const val = inp.value ? inp.value.trim() : '';
                        return val === expected || val.includes(expected);
                    }
                """, expectedValue);
                if (Boolean.TRUE.equals(validAndCommitted)) {
                    sawExpectedValue = true;
                    break;
                }
            }

            // If cell itself is contenteditable
            Boolean isContentEditable = (Boolean) cell.evaluate("el => el.isContentEditable || el.getAttribute('contenteditable') === 'true'");
            if (Boolean.TRUE.equals(isContentEditable)) {
                String text = cell.innerText().trim();
                if (text.equals(expectedValue) || text.contains(expectedValue)) {
                    sawExpectedValue = true;
                    break;
                }
            }
            cell.page().waitForTimeout(50);
        }
        if (!sawExpectedValue) {
            return false;
        }

        // Stability / Reversion verification: wait a brief window to ensure asynchronous
        // validation or framework state machine does not revert the cell value or reopen editor
        cell.page().waitForTimeout(150);
        if (!hadExistingInput) {
            Boolean editorReappeared = (Boolean) cell.evaluate("""
                el => {
                    const inp = el.querySelector('input:not([type="hidden"]):not([type="checkbox"]):not([type="radio"]), textarea');
                    if (!inp) return false;
                    const style = window.getComputedStyle(inp);
                    return style.display !== 'none' && style.visibility !== 'hidden';
                }
            """);
            if (Boolean.TRUE.equals(editorReappeared)) {
                return false; // Editor uncommitted or reopened due to validation error
            }
            String finalText = cell.innerText().trim();
            return finalText.equals(expectedValue) || finalText.contains(expectedValue);
        } else {
            Boolean finalValid = (Boolean) cell.evaluate("""
                (el, expected) => {
                    const inp = el.querySelector('input, textarea, select');
                    if (!inp) return false;
                    if (inp.getAttribute('aria-invalid') === 'true' || inp.classList.contains('is-invalid')) return false;
                    const val = inp.value ? inp.value.trim() : '';
                    return val === expected || val.includes(expected);
                }
            """, expectedValue);
            return Boolean.TRUE.equals(finalValid);
        }
    }

    private String getString(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val != null ? String.valueOf(val) : null;
    }
}
