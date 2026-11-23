package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ResolvedLocator;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.service.execution.advanced.exceptions.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Central dispatcher routing all Phase 9 advanced element actions.
 * Integrates into StepExecutor lifecycle, performs parameter validation,
 * extracts element classification, resolves strategies, and produces standardized results.
 */
@Component
public class AdvancedElementDispatcher {

    private static final Logger log = LoggerFactory.getLogger(AdvancedElementDispatcher.class);

    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    private final PlaywrightLocatorResolver locatorResolver;
    private final AdvancedElementStrategyRegistry strategyRegistry;

    public AdvancedElementDispatcher(PlaywrightLocatorResolver locatorResolver) {
        this(locatorResolver, new AdvancedElementStrategyRegistry());
    }

    @Autowired
    public AdvancedElementDispatcher(PlaywrightLocatorResolver locatorResolver,
                                     AdvancedElementStrategyRegistry strategyRegistry) {
        this.locatorResolver = locatorResolver;
        this.strategyRegistry = strategyRegistry != null ? strategyRegistry : new AdvancedElementStrategyRegistry();
    }

    public AdvancedElementStrategyRegistry getStrategyRegistry() {
        return strategyRegistry;
    }

    /**
     * Dispatches a Phase 9 advanced element test step.
     */
    public StepExecutionResult dispatch(BrowserSessionContext sessionContext, String projectId, TestStep step,
                                        int stepIndex, StepExecutionResult result, int timeoutMs,
                                        TestObjectResolver objectResolver) {
        if (step == null || step.getAction() == null) {
            throw new IllegalArgumentException("TestStep and ActionType cannot be null.");
        }

        ActionType action = step.getAction();
        if (!action.isAdvancedElement()) {
            throw new IllegalArgumentException("ActionType '" + action + "' is not a Phase 9 advanced element action.");
        }

        // 1. Cooperative cancellation check
        if (sessionContext != null && sessionContext.isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            result.setErrorMessage("Execution was cancelled before this step could execute");
            return result;
        }

        // 2. Validate step parameters
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        validateParameters(action, params);

        // 3. Resolve active page
        Page page = sessionContext != null ? sessionContext.getActivePage() : null;
        if (page == null) {
            throw new IllegalStateException("Cannot execute " + action + ": active browser page is null.");
        }

        // 4. Resolve target object
        ResolvedLocator resolved = resolveTargetObject(page, sessionContext, projectId, step.getObjectId(), result, timeoutMs, objectResolver);
        Locator targetLocator = resolved.getLocator();
        TestObject testObject = resolved.getTestObject();

        result.setResolvedObjectId(testObject.getId());
        result.setResolvedObjectName(testObject.getName());

        // 5. Auto-wait for target element visibility
        int stepTimeout = timeoutMs;
        if (params.get("timeoutMs") != null) {
            try {
                stepTimeout = Integer.parseInt(String.valueOf(params.get("timeoutMs")));
            } catch (NumberFormatException ignored) {}
        }

        try {
            targetLocator.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(stepTimeout));
        } catch (Exception ex) {
            log.debug("Target element '{}' visibility wait: {}", testObject.getName(), ex.getMessage());
        }

        // 6. Element classification
        ElementClassification classification = ElementClassifier.classify(targetLocator);

        // 7. Check closed shadow root restriction
        if (classification != null && classification.isClosedShadowRoot()) {
            throw new ClosedShadowRootException(
                    "Target element '" + testObject.getName() + "' resides inside a closed ShadowRoot which cannot be accessed per W3C web standards.",
                    "[CLOSED_SHADOW_ROOT]", "open", "closed"
            );
        }

        // 8. Pre-condition capability validation
        enforcePreconditions(action, classification, params, testObject.getName());

        // 9. Build strategy execution context
        StrategyExecutionContext context = new StrategyExecutionContext(
                sessionContext,
                page,
                targetLocator,
                resolved,
                classification,
                projectId,
                step,
                stepIndex,
                result,
                stepTimeout,
                objectResolver
        );

        // 10. Check cooperative cancellation before strategy execution
        if (sessionContext != null && sessionContext.isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            result.setErrorMessage("Execution was cancelled before this step could execute");
            return result;
        }

        // 11. Resolve and execute strategy
        Optional<AdvancedElementStrategy> strategyOpt = strategyRegistry.resolveStrategy(action, classification, context);
        if (strategyOpt.isPresent()) {
            return strategyOpt.get().execute(context);
        }

        // 12. Fallback execution for Phase 9 actions
        return executeBaselineAction(action, context, params);
    }

    private void validateParameters(ActionType action, Map<String, Object> params) {
        switch (action) {
            case SET_CONTENTEDITABLE_TEXT -> {
                String mode = params.get("mode") != null ? String.valueOf(params.get("mode")).trim().toUpperCase() : "REPLACE";
                if (!Set.of("REPLACE", "APPEND", "PREPEND", "CLEAR", "INSERT_HTML").contains(mode)) {
                    throw new IllegalArgumentException("Invalid mode '" + mode + "' for SET_CONTENTEDITABLE_TEXT. Supported modes: REPLACE, APPEND, PREPEND, CLEAR, INSERT_HTML");
                }
                if (!"CLEAR".equals(mode)) {
                    Object text = params.get("text");
                    Object html = params.get("html");
                    if ((text == null || String.valueOf(text).isBlank()) && (html == null || String.valueOf(html).isBlank())) {
                        throw new IllegalArgumentException("Action SET_CONTENTEDITABLE_TEXT requires non-empty 'text' or 'html' parameter when mode is " + mode);
                    }
                }
            }
            case FORMAT_RICH_TEXT -> {
                Object cmd = params.get("command");
                if (cmd == null || String.valueOf(cmd).isBlank()) {
                    throw new IllegalArgumentException("Action FORMAT_RICH_TEXT requires a non-empty 'command' parameter.");
                }
                String command = String.valueOf(cmd).trim().toUpperCase();
                if (!Set.of("BOLD", "ITALIC", "UNDERLINE", "STRIKETHROUGH", "ORDERED_LIST", "UNORDERED_LIST", "LINK", "CLEAR_FORMAT").contains(command)) {
                    throw new IllegalArgumentException("Unsupported formatting command '" + command + "' for FORMAT_RICH_TEXT.");
                }
                if ("LINK".equals(command)) {
                    Object linkUrl = params.get("linkUrl");
                    if (linkUrl == null || String.valueOf(linkUrl).isBlank()) {
                        throw new IllegalArgumentException("Command 'LINK' for FORMAT_RICH_TEXT requires 'linkUrl' parameter.");
                    }
                }
            }
            case SELECT_COMBOBOX_OPTION -> {
                String selectionMode = params.get("selectionMode") != null ? String.valueOf(params.get("selectionMode")).trim().toUpperCase() : "SINGLE";
                if (!Set.of("SINGLE", "MULTI", "SELECT_ALL", "CLEAR_ALL").contains(selectionMode)) {
                    throw new IllegalArgumentException("Invalid selectionMode '" + selectionMode + "' for SELECT_COMBOBOX_OPTION.");
                }
                if ("SINGLE".equals(selectionMode)) {
                    boolean hasText = params.containsKey("optionText") && params.get("optionText") != null && !String.valueOf(params.get("optionText")).isBlank();
                    boolean hasIndex = params.containsKey("optionIndex") && params.get("optionIndex") != null;
                    if (!hasText && !hasIndex) {
                        throw new IllegalArgumentException("Action SELECT_COMBOBOX_OPTION in SINGLE mode requires 'optionText' or 'optionIndex'.");
                    }
                } else if ("MULTI".equals(selectionMode)) {
                    Object values = params.get("optionValues");
                    boolean hasValues = values instanceof List<?> list && !list.isEmpty();
                    boolean hasText = params.containsKey("optionText") && params.get("optionText") != null && !String.valueOf(params.get("optionText")).isBlank();
                    if (!hasValues && !hasText) {
                        throw new IllegalArgumentException("Action SELECT_COMBOBOX_OPTION in MULTI mode requires non-empty 'optionValues' or 'optionText'.");
                    }
                }
            }
            case SELECT_CALENDAR_DATE -> {
                Object dateObj = params.get("date");
                if (dateObj == null || String.valueOf(dateObj).isBlank()) {
                    throw new IllegalArgumentException("Action SELECT_CALENDAR_DATE requires a formatted 'date' parameter (YYYY-MM-DD).");
                }
                String dateStr = String.valueOf(dateObj).trim();
                if (!ISO_DATE_PATTERN.matcher(dateStr).matches()) {
                    throw new IllegalArgumentException("Invalid date format '" + dateStr + "' for SELECT_CALENDAR_DATE. Expected YYYY-MM-DD.");
                }
                if (params.containsKey("endDate") && params.get("endDate") != null) {
                    String endStr = String.valueOf(params.get("endDate")).trim();
                    if (!ISO_DATE_PATTERN.matcher(endStr).matches()) {
                        throw new IllegalArgumentException("Invalid endDate format '" + endStr + "' for SELECT_CALENDAR_DATE. Expected YYYY-MM-DD.");
                    }
                    if (endStr.compareTo(dateStr) < 0) {
                        throw new IllegalArgumentException("endDate '" + endStr + "' cannot be earlier than startDate '" + dateStr + "'.");
                    }
                }
            }
            case SET_SLIDER_VALUE -> {
                Object valObj = params.get("value");
                if (valObj == null || String.valueOf(valObj).isBlank()) {
                    throw new IllegalArgumentException("Action SET_SLIDER_VALUE requires a numeric 'value' parameter.");
                }
                try {
                    Double.parseDouble(String.valueOf(valObj).trim());
                } catch (NumberFormatException nfe) {
                    throw new IllegalArgumentException("Parameter 'value' for SET_SLIDER_VALUE must be numeric: '" + valObj + "'");
                }
            }
            case INTERACT_TABLE_CELL -> {
                boolean hasRowIndex = params.containsKey("rowIndex") && params.get("rowIndex") != null;
                boolean hasRowMatch = params.containsKey("rowMatchColumn") && params.containsKey("rowMatchValue");
                boolean hasRowKey = params.containsKey("rowKey") && params.get("rowKey") != null && !String.valueOf(params.get("rowKey")).isBlank();
                if (!hasRowIndex && !hasRowMatch && !hasRowKey) {
                    throw new IllegalArgumentException("Action INTERACT_TABLE_CELL requires either 'rowIndex', 'rowKey', or ('rowMatchColumn' and 'rowMatchValue').");
                }
                boolean hasColIndex = params.containsKey("columnIndex") && params.get("columnIndex") != null;
                boolean hasColHeader = params.containsKey("columnHeader") && params.get("columnHeader") != null && !String.valueOf(params.get("columnHeader")).isBlank();
                if (!hasColIndex && !hasColHeader) {
                    throw new IllegalArgumentException("Action INTERACT_TABLE_CELL requires either 'columnIndex' or 'columnHeader'.");
                }
                String op = params.get("operation") != null ? String.valueOf(params.get("operation")).trim().toUpperCase() : "CLICK";
                if ("SET_VALUE".equals(op) && (!params.containsKey("cellValue") || params.get("cellValue") == null)) {
                    throw new IllegalArgumentException("Action INTERACT_TABLE_CELL requires 'cellValue' when operation is SET_VALUE.");
                }
            }
            case EXPAND_TREE_NODE -> {
                Object path = params.get("nodePath");
                if (path == null || (path instanceof List<?> l && l.isEmpty()) || String.valueOf(path).isBlank()) {
                    throw new IllegalArgumentException("Action EXPAND_TREE_NODE requires a non-empty 'nodePath' parameter.");
                }
            }
            case SELECT_TREE_NODE -> {
                Object path = params.get("nodePath");
                if (path == null || (path instanceof List<?> l && l.isEmpty()) || String.valueOf(path).isBlank()) {
                    throw new IllegalArgumentException("Action SELECT_TREE_NODE requires a non-empty 'nodePath' parameter.");
                }
            }
            case SCROLL_TO_VIRTUAL_ITEM -> {
                boolean hasText = params.containsKey("targetText") && params.get("targetText") != null && !String.valueOf(params.get("targetText")).isBlank();
                boolean hasSelector = params.containsKey("targetSelector") && params.get("targetSelector") != null && !String.valueOf(params.get("targetSelector")).isBlank();
                boolean hasKey = params.containsKey("itemKey") && params.get("itemKey") != null && !String.valueOf(params.get("itemKey")).isBlank();
                int targetCount = (hasText ? 1 : 0) + (hasSelector ? 1 : 0) + (hasKey ? 1 : 0);
                if (targetCount != 1) {
                    throw new IllegalArgumentException("Action SCROLL_TO_VIRTUAL_ITEM requires exactly one of 'targetText', 'targetSelector', or 'itemKey'.");
                }
            }
            default -> throw new UnsupportedOperationException("Unsupported action: " + action);
        }
    }

    private void enforcePreconditions(ActionType action, ElementClassification classification, Map<String, Object> params, String objectName) {
        if (classification == null) {
            return;
        }

        // Disabled element check
        if (classification.isDisabled()) {
            throw new ElementNotInteractableException(
                    "Target element '" + objectName + "' is disabled and cannot be interacted with.",
                    "[ELEMENT_DISABLED]", "enabled", "disabled"
            );
        }

        // Readonly check for mutating text/slider actions
        if (classification.isReadonly() && (action == ActionType.SET_CONTENTEDITABLE_TEXT || action == ActionType.SET_SLIDER_VALUE)) {
            throw new ElementNotInteractableException(
                    "Target element '" + objectName + "' is read-only and cannot accept input.",
                    "[ELEMENT_READONLY]", "writable", "readonly"
            );
        }

        // Contenteditable validation
        if (action == ActionType.SET_CONTENTEDITABLE_TEXT || action == ActionType.FORMAT_RICH_TEXT) {
            if (!classification.isContentEditable() && !"textarea".equalsIgnoreCase(classification.tagName()) && !"input".equalsIgnoreCase(classification.tagName())) {
                throw new ElementNotInteractableException(
                        "Target element '" + objectName + "' is not a contenteditable element or rich text editor root.",
                        "[ELEMENT_NOT_CONTENTEDITABLE]", "contenteditable", classification.tagName()
                );
            }
        }

        // Slider bounds validation
        if (action == ActionType.SET_SLIDER_VALUE) {
            double targetVal = Double.parseDouble(String.valueOf(params.get("value")).trim());
            if (classification.sliderMin() != null && targetVal < classification.sliderMin()) {
                throw new SliderOutOfBoundsException(
                        "Target slider value " + targetVal + " is less than minimum " + classification.sliderMin() + " on '" + objectName + "'",
                        "[SLIDER_OUT_OF_BOUNDS]", String.valueOf(classification.sliderMin()), String.valueOf(targetVal)
                );
            }
            if (classification.sliderMax() != null && targetVal > classification.sliderMax()) {
                throw new SliderOutOfBoundsException(
                        "Target slider value " + targetVal + " is greater than maximum " + classification.sliderMax() + " on '" + objectName + "'",
                        "[SLIDER_OUT_OF_BOUNDS]", String.valueOf(classification.sliderMax()), String.valueOf(targetVal)
                );
            }
        }
    }

    private StepExecutionResult executeBaselineAction(ActionType action, StrategyExecutionContext context, Map<String, Object> params) {
        Locator locator = context.targetLocator();
        StepExecutionResult result = context.result();

        switch (action) {
            case SET_CONTENTEDITABLE_TEXT -> {
                String mode = params.get("mode") != null ? String.valueOf(params.get("mode")).trim().toUpperCase() : "REPLACE";
                String text = params.get("text") != null ? String.valueOf(params.get("text")) : "";
                String html = params.get("html") != null ? String.valueOf(params.get("html")) : "";

                locator.first().focus();
                if ("REPLACE".equals(mode) || "CLEAR".equals(mode)) {
                    locator.first().evaluate("el => { el.innerText = ''; el.dispatchEvent(new Event('input', { bubbles: true })); }");
                }
                if (!"CLEAR".equals(mode)) {
                    if ("INSERT_HTML".equals(mode) && !html.isBlank()) {
                        locator.first().evaluate("(el, h) => { el.innerHTML = h; el.dispatchEvent(new Event('input', { bubbles: true })); }", html);
                    } else if (!text.isBlank()) {
                        locator.first().evaluate("(el, t) => { el.innerText = (el.innerText || '') + t; el.dispatchEvent(new Event('input', { bubbles: true })); }", text);
                    }
                }
                result.setStatus(StepExecutionStatus.PASSED);
                return result;
            }
            case FORMAT_RICH_TEXT -> {
                String cmd = String.valueOf(params.get("command")).trim().toUpperCase();
                locator.first().focus();
                locator.first().evaluate("(el, c) => document.execCommand(c.toLowerCase(), false, null)", cmd);
                result.setStatus(StepExecutionStatus.PASSED);
                return result;
            }
            case SELECT_COMBOBOX_OPTION -> {
                // Baseline: Click trigger and locate option by text
                String optionText = params.get("optionText") != null ? String.valueOf(params.get("optionText")).trim() : null;
                locator.first().click();
                if (optionText != null) {
                    Page p = context.page();
                    Locator opt = p.locator("[role='option'], li").filter(new Locator.FilterOptions().setHasText(optionText)).first();
                    if (opt.count() > 0) {
                        try {
                            opt.click(new Locator.ClickOptions().setTimeout(Math.min(context.timeoutMs(), 3000)));
                        } catch (Exception ex) {
                            opt.dispatchEvent("click");
                        }
                    } else {
                        throw new OptionNotFoundException(
                                "Option '" + optionText + "' could not be found in combobox.",
                                "[COMBOBOX_OPTION_NOT_FOUND]", optionText, "none"
                        );
                    }
                }
                result.setStatus(StepExecutionStatus.PASSED);
                return result;
            }
            case SELECT_CALENDAR_DATE -> {
                String date = String.valueOf(params.get("date")).trim();
                locator.first().evaluate("(el, d) => { el.value = d; el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); }", date);
                result.setStatus(StepExecutionStatus.PASSED);
                return result;
            }
            case SET_SLIDER_VALUE -> {
                double val = Double.parseDouble(String.valueOf(params.get("value")).trim());
                locator.first().evaluate("(el, v) => { el.value = v; el.setAttribute('aria-valuenow', v); el.dispatchEvent(new Event('input', { bubbles: true })); el.dispatchEvent(new Event('change', { bubbles: true })); }", val);
                result.setStatus(StepExecutionStatus.PASSED);
                return result;
            }
            case INTERACT_TABLE_CELL -> {
                return new TableGridStrategyHandler().execute(context);
            }
            case EXPAND_TREE_NODE -> {
                return new TreeExpandStrategyHandler().execute(context);
            }
            case SELECT_TREE_NODE -> {
                return new TreeSelectStrategyHandler().execute(context);
            }
            case SCROLL_TO_VIRTUAL_ITEM -> {
                return new VirtualizedListStrategyHandler().execute(context);
            }
            default -> throw new UnsupportedOperationException("Unhandled action: " + action);
        }
    }

    private ResolvedLocator resolveTargetObject(Page page, BrowserSessionContext sessionContext, String projectId,
                                                String objectId, StepExecutionResult result, int timeoutMs,
                                                TestObjectResolver objectResolver) {
        if (objectId == null || objectId.isBlank()) {
            throw new IllegalArgumentException("Action requires a non-empty target objectId.");
        }
        TestObject to = objectResolver != null ? objectResolver.resolveObject(objectId) : null;
        if (to == null) {
            to = new TestObject();
            to.setId(objectId);
            to.setName(objectId);
        }
        long stepResultId = result != null ? (long) result.getStepIndex() : 0L;
        return locatorResolver.resolve(page, sessionContext, to, true, timeoutMs, stepResultId);
    }
}
