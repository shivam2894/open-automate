package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.advanced.exceptions.ElementNotInteractableException;
import com.openautomate.service.execution.advanced.exceptions.OptionNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Production W3C ARIA Combobox & Custom Dropdown Strategy Handler.
 * Supports:
 * - W3C ARIA 1.0, 1.1, and 1.2 Combobox patterns (role="combobox", aria-controls, aria-owns, aria-expanded).
 * - Listbox popups (role="listbox", role="option", aria-selected, aria-multiselectable).
 * - Menu-based selection popups (role="menu", role="menuitem", role="menuitemcheckbox").
 * - Native HTML5 {@code <select>} elements (single and multiple).
 * - Searchable dropdowns & autocompletes with debounced search query entry.
 * - Single-select, multi-select, and token/chip-based component selection.
 * - Portal-rendered overlays appended to document body or specified portal roots.
 * - Deterministic ambiguity resolution and disabled option rejection.
 */
@Component
public class ComboboxStrategyHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(ComboboxStrategyHandler.class);

    @Override
    public ActionType getSupportedAction() {
        return ActionType.SELECT_COMBOBOX_OPTION;
    }

    @Override
    public StrategyPriority getPriority() {
        return StrategyPriority.W3C_ARIA;
    }

    @Override
    public boolean canHandle(ElementClassification classification, StrategyExecutionContext context) {
        if (classification == null) {
            return false;
        }
        return classification.isCombobox()
                || classification.isListbox()
                || "select".equalsIgnoreCase(classification.tagName())
                || "combobox".equalsIgnoreCase(classification.explicitRole())
                || "listbox".equalsIgnoreCase(classification.explicitRole())
                || "button".equalsIgnoreCase(classification.tagName())
                || "input".equalsIgnoreCase(classification.tagName())
                || (classification.ariaHasPopup() != null && !classification.ariaHasPopup().isBlank());
    }

    @Override
    public StepExecutionResult execute(StrategyExecutionContext context) {
        StepExecutionResult result = context.result();
        Map<String, Object> params = context.step().getParameters() != null ? context.step().getParameters() : Collections.emptyMap();
        Page page = context.page();
        Locator triggerLocator = context.targetLocator();
        ElementClassification classification = context.classification();
        String targetName = context.resolvedLocator().getTestObject().getName();
        int timeoutMs = context.timeoutMs();

        // 1. Cooperative cancellation check
        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            result.setErrorMessage("Execution cancelled before SELECT_COMBOBOX_OPTION execution");
            return result;
        }

        // 2. Parse canonical parameters
        String selectionMode = params.get("selectionMode") != null
                ? String.valueOf(params.get("selectionMode")).trim().toUpperCase()
                : "SINGLE";
        String optionText = params.get("optionText") != null ? String.valueOf(params.get("optionText")).trim() : null;
        Integer optionIndex = null;
        if (params.get("optionIndex") != null) {
            try {
                optionIndex = Integer.parseInt(String.valueOf(params.get("optionIndex")).trim());
            } catch (NumberFormatException ignored) {}
        }
        boolean exactMatch = Boolean.parseBoolean(String.valueOf(params.get("exactMatch")));
        boolean preserveExisting = Boolean.parseBoolean(String.valueOf(params.get("preserveExisting")));
        String searchQuery = params.get("searchQuery") != null ? String.valueOf(params.get("searchQuery")).trim() : null;
        String portalRoot = params.get("portalRoot") != null ? String.valueOf(params.get("portalRoot")).trim() : null;

        List<String> targetValues = new ArrayList<>();
        if ("MULTI".equals(selectionMode)) {
            Object valObj = params.get("optionValues");
            if (valObj instanceof List<?> list) {
                for (Object item : list) {
                    if (item != null) {
                        targetValues.add(String.valueOf(item).trim());
                    }
                }
            } else if (optionText != null && !optionText.isBlank()) {
                targetValues.add(optionText);
            }
        }

        log.debug("Executing ComboboxStrategyHandler for '{}' [mode={}, text='{}', idx={}, query='{}']",
                targetName, selectionMode, optionText, optionIndex, searchQuery);

        // 3. Branch: Native HTML <select> Element
        if (classification != null && "select".equalsIgnoreCase(classification.tagName())) {
            return executeNativeSelect(triggerLocator, selectionMode, optionText, optionIndex, targetValues, result, targetName);
        }

        // 4. Branch: W3C ARIA Combobox / Custom Dropdown
        return executeAriaCombobox(page, triggerLocator, classification, selectionMode, optionText, optionIndex,
                exactMatch, preserveExisting, searchQuery, portalRoot, timeoutMs, result, targetName, context, targetValues);
    }

    private StepExecutionResult executeNativeSelect(Locator selectLocator, String selectionMode, String optionText,
                                                   Integer optionIndex, List<String> targetValues,
                                                   StepExecutionResult result, String targetName) {
        try {
            if ("CLEAR_ALL".equals(selectionMode)) {
                selectLocator.evaluate("(sel) => { for (let opt of sel.options) opt.selected = false; sel.dispatchEvent(new Event('change', { bubbles: true })); }");
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Cleared all selections on native select '" + targetName + "'");
                return result;
            }

            if ("SELECT_ALL".equals(selectionMode)) {
                selectLocator.evaluate("(sel) => { for (let opt of sel.options) opt.selected = true; sel.dispatchEvent(new Event('change', { bubbles: true })); }");
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Selected all options on native select '" + targetName + "'");
                return result;
            }

            if ("SINGLE".equals(selectionMode)) {
                if (optionIndex != null) {
                    selectLocator.selectOption(new com.microsoft.playwright.options.SelectOption().setIndex(optionIndex));
                } else if (optionText != null) {
                    try {
                        selectLocator.selectOption(new com.microsoft.playwright.options.SelectOption().setLabel(optionText));
                    } catch (Exception ex) {
                        selectLocator.selectOption(new com.microsoft.playwright.options.SelectOption().setValue(optionText));
                    }
                }
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Selected option on native select '" + targetName + "'");
                return result;
            }

            if ("MULTI".equals(selectionMode)) {
                if (!targetValues.isEmpty()) {
                    List<com.microsoft.playwright.options.SelectOption> opts = targetValues.stream()
                            .map(v -> new com.microsoft.playwright.options.SelectOption().setLabel(v))
                            .toList();
                    selectLocator.selectOption(opts.toArray(new com.microsoft.playwright.options.SelectOption[0]));
                }
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Selected " + targetValues.size() + " options on native multi-select '" + targetName + "'");
                return result;
            }

            result.setStatus(StepExecutionStatus.PASSED);
            return result;
        } catch (Exception ex) {
            throw new OptionNotFoundException(
                    "Failed to select option on native select '" + targetName + "': " + ex.getMessage(),
                    "[OPTION_NOT_FOUND]", optionText != null ? optionText : String.valueOf(optionIndex), "Native Option"
            );
        }
    }

    private StepExecutionResult executeAriaCombobox(Page page, Locator triggerLocator, ElementClassification classification,
                                                   String selectionMode, String optionText, Integer optionIndex,
                                                   boolean exactMatch, boolean preserveExisting, String searchQuery,
                                                   String portalRoot, int timeoutMs, StepExecutionResult result,
                                                   String targetName, StrategyExecutionContext context,
                                                   List<String> targetValues) {
        // Step A: Ensure dropdown popup is opened
        boolean isOpen = checkPopupOpen(triggerLocator, classification);
        if (!isOpen) {
            log.debug("Opening combobox popup for '{}'", targetName);
            triggerLocator.first().click();
        }

        // Step B: Resolve the options container / popup
        Locator popup = resolvePopupContainer(page, triggerLocator, classification, portalRoot, timeoutMs);
        if (popup == null || popup.count() == 0) {
            throw new ElementNotInteractableException(
                    "Could not find or open options popup for combobox '" + targetName + "'",
                    "[ELEMENT_NOT_INTERACTABLE]", "open-listbox", "closed"
            );
        }

        // Wait for popup visibility
        try {
            popup.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(Math.min(timeoutMs, 5000)));
        } catch (Exception ex) {
            log.debug("Popup wait for visible timed out for '{}', attempting options resolution", targetName);
        }

        // Wait for aria-busy to clear if present
        try {
            Locator busy = popup.locator("[aria-busy='true']");
            if (busy.count() > 0) {
                busy.first().waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.DETACHED).setTimeout(3000));
            }
        } catch (Exception ignored) {}

        // Step C: Handle Search Query
        if (searchQuery != null && !searchQuery.isBlank()) {
            handleSearchQuery(page, triggerLocator, popup, searchQuery);
        }

        // Step D: Execute Selection Modes
        switch (selectionMode) {
            case "CLEAR_ALL" -> {
                executeClearAll(triggerLocator, popup, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Cleared all selections on combobox '" + targetName + "'");
                return result;
            }
            case "SELECT_ALL" -> {
                executeSelectAll(popup, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Selected all available options on combobox '" + targetName + "'");
                return result;
            }
            case "SINGLE" -> {
                executeSingleSelect(popup, optionText, optionIndex, exactMatch, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Successfully selected option '" + (optionText != null ? optionText : optionIndex) + "' on combobox '" + targetName + "'");
                return result;
            }
            case "MULTI" -> {
                executeMultiSelect(triggerLocator, popup, targetValues, exactMatch, preserveExisting, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Successfully selected " + targetValues.size() + " options on multi-combobox '" + targetName + "'");
                return result;
            }
            default -> throw new IllegalArgumentException("Unsupported selectionMode: " + selectionMode);
        }
    }

    private boolean checkPopupOpen(Locator trigger, ElementClassification classification) {
        try {
            Boolean ariaExp = trigger.first().getAttribute("aria-expanded") != null
                    ? "true".equalsIgnoreCase(trigger.first().getAttribute("aria-expanded"))
                    : null;
            if (ariaExp != null) {
                return ariaExp;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private Locator resolvePopupContainer(Page page, Locator trigger, ElementClassification classification, String portalRoot, int timeoutMs) {
        // 1. Explicit portal root
        if (portalRoot != null && !portalRoot.isBlank()) {
            Locator portal = page.locator(portalRoot);
            if (portal.count() > 0) {
                return portal;
            }
        }

        // 2. aria-controls or aria-owns attribute
        try {
            String controls = trigger.first().getAttribute("aria-controls");
            if (controls == null || controls.isBlank()) {
                controls = trigger.first().getAttribute("aria-owns");
            }
            if (controls != null && !controls.isBlank()) {
                Locator target = page.locator("#" + controls.trim());
                if (target.count() > 0) {
                    return target;
                }
            }
        } catch (Exception ignored) {}

        // 3. Child or sibling listbox / menu
        Locator internal = trigger.locator("[role='listbox'], [role='menu'], ul.options, div.dropdown-menu");
        if (internal.count() > 0) {
            return internal;
        }

        // 4. Open portal overlay in page
        Locator activeOverlay = page.locator("[role='listbox']:visible, [role='menu']:visible, .ant-select-dropdown:visible, .MuiAutocomplete-popper:visible");
        if (activeOverlay.count() > 0) {
            return activeOverlay;
        }

        // 5. Fallback to trigger itself if options are direct descendants
        return trigger;
    }

    private void handleSearchQuery(Page page, Locator trigger, Locator popup, String query) {
        Locator searchInput = null;
        try {
            if ("input".equalsIgnoreCase(trigger.first().evaluate("(el) => el.tagName.toLowerCase()").toString())) {
                searchInput = trigger.first();
            } else {
                Locator candidate = trigger.locator("input[type='text'], input[type='search'], [role='searchbox']");
                if (candidate.count() > 0) {
                    searchInput = candidate.first();
                } else {
                    Locator popupSearch = popup.locator("input[type='text'], input[type='search'], [role='searchbox']");
                    if (popupSearch.count() > 0) {
                        searchInput = popupSearch.first();
                    }
                }
            }
        } catch (Exception ignored) {}

        if (searchInput != null && searchInput.count() > 0) {
            searchInput.fill(query);
            // Allow dynamic filter rendering to settle
            try {
                page.waitForTimeout(150);
            } catch (Exception ignored) {}
        }
    }

    private void executeClearAll(Locator trigger, Locator popup, String targetName) {
        // Try clicking clear icon on trigger
        Locator clearBtn = trigger.locator("[aria-label*='clear' i], [title*='clear' i], .clear-button, .ant-select-clear");
        if (clearBtn.count() > 0 && clearBtn.first().isVisible()) {
            clearBtn.first().click();
            return;
        }

        // Try removing tokens
        Locator removeTokens = trigger.locator("[aria-label*='remove' i], .token-remove, .chip-remove, .ant-select-selection-item-remove");
        int count = removeTokens.count();
        for (int i = 0; i < count; i++) {
            try {
                removeTokens.first().click();
            } catch (Exception ignored) {}
        }
    }

    private void executeSelectAll(Locator popup, String targetName) {
        Locator options = popup.locator("[role='option'], [role='menuitem'], [role='menuitemcheckbox'], li.option");
        int count = options.count();
        if (count == 0) {
            throw new OptionNotFoundException("No options found in popup for combobox '" + targetName + "'", "[OPTION_NOT_FOUND]", "any", "0 options");
        }
        for (int i = 0; i < count; i++) {
            Locator opt = options.nth(i);
            try {
                String selected = opt.getAttribute("aria-selected");
                String checked = opt.getAttribute("aria-checked");
                if (!"true".equalsIgnoreCase(selected) && !"true".equalsIgnoreCase(checked)) {
                    opt.scrollIntoViewIfNeeded();
                    opt.click();
                }
            } catch (Exception ignored) {}
        }
    }

    private void executeSingleSelect(Locator popup, String optionText, Integer optionIndex, boolean exactMatch, String targetName) {
        Locator options = popup.locator("[role='option'], [role='menuitem'], [role='menuitemcheckbox'], li.option");
        int count = options.count();
        if (count == 0) {
            // Attempt fallback to direct list items
            options = popup.locator("li, div.option");
            count = options.count();
        }

        if (count == 0) {
            throw new OptionNotFoundException(
                    "No options available in combobox popup for '" + targetName + "'",
                    "[OPTION_NOT_FOUND]", optionText != null ? optionText : String.valueOf(optionIndex), "0 available options"
            );
        }

        // 1. Select by index
        if (optionIndex != null) {
            if (optionIndex < 0 || optionIndex >= count) {
                throw new OptionNotFoundException(
                        "Option index " + optionIndex + " is out of bounds (available: 0.." + (count - 1) + ") for combobox '" + targetName + "'",
                        "[OPTION_NOT_FOUND]", "index=" + optionIndex, "count=" + count
                );
            }
            Locator targetOpt = options.nth(optionIndex);
            validateAndClickOption(targetOpt, targetName, "index " + optionIndex);
            return;
        }

        // 2. Select by optionText
        if (optionText == null || optionText.isBlank()) {
            throw new IllegalArgumentException("Either 'optionText' or 'optionIndex' must be specified for SELECT_COMBOBOX_OPTION");
        }

        List<Integer> exactMatches = new ArrayList<>();
        List<Integer> substringMatches = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            Locator opt = options.nth(i);
            String text = getAccessibleOptionText(opt);
            if (text != null) {
                if (text.equalsIgnoreCase(optionText.trim())) {
                    exactMatches.add(i);
                } else if (!exactMatch && text.toLowerCase().contains(optionText.trim().toLowerCase())) {
                    substringMatches.add(i);
                }
            }
        }

        // Deterministic ambiguity resolution
        if (exactMatches.size() == 1) {
            validateAndClickOption(options.nth(exactMatches.get(0)), targetName, optionText);
            return;
        }

        if (exactMatches.size() > 1) {
            throw new OptionNotFoundException(
                    "Ambiguous option text '" + optionText + "': matched " + exactMatches.size() + " distinct options in combobox '" + targetName + "'",
                    "[AMBIGUOUS_OPTION_MATCH]", optionText, exactMatches.size() + " matches"
            );
        }

        if (!exactMatch) {
            if (substringMatches.size() == 1) {
                validateAndClickOption(options.nth(substringMatches.get(0)), targetName, optionText);
                return;
            }
            if (substringMatches.size() > 1) {
                throw new OptionNotFoundException(
                        "Ambiguous substring match for '" + optionText + "': matched " + substringMatches.size() + " options in combobox '" + targetName + "'. Use exactMatch: true or optionIndex to disambiguate.",
                        "[AMBIGUOUS_OPTION_MATCH]", optionText, substringMatches.size() + " matches"
                );
            }
        }

        throw new OptionNotFoundException(
                "Option '" + optionText + "' could not be found in combobox '" + targetName + "' (scanned " + count + " options)",
                "[OPTION_NOT_FOUND]", optionText, "Not Found"
        );
    }

    private void executeMultiSelect(Locator trigger, Locator popup, List<String> targetValues,
                                   boolean exactMatch, boolean preserveExisting, String targetName) {
        if (targetValues.isEmpty()) {
            throw new IllegalArgumentException("Multi-select mode requires non-empty 'optionValues'");
        }

        // If not preserving existing selections, attempt to clear previous tokens first
        if (!preserveExisting) {
            executeClearAll(trigger, popup, targetName);
        }

        for (String val : targetValues) {
            Locator options = popup.locator("[role='option'], [role='menuitem'], [role='menuitemcheckbox'], li.option");
            int count = options.count();
            Locator matchedOpt = null;

            for (int i = 0; i < count; i++) {
                Locator opt = options.nth(i);
                String text = getAccessibleOptionText(opt);
                if (text != null) {
                    if (exactMatch && text.equalsIgnoreCase(val)) {
                        matchedOpt = opt;
                        break;
                    } else if (!exactMatch && text.toLowerCase().contains(val.toLowerCase())) {
                        matchedOpt = opt;
                        break;
                    }
                }
            }

            if (matchedOpt == null) {
                throw new OptionNotFoundException(
                        "Multi-select option '" + val + "' not found in combobox '" + targetName + "'",
                        "[OPTION_NOT_FOUND]", val, "Not Found in popup"
                );
            }

            // Check if already selected to avoid toggling off
            String ariaSel = matchedOpt.getAttribute("aria-selected");
            String ariaChk = matchedOpt.getAttribute("aria-checked");
            if (!"true".equalsIgnoreCase(ariaSel) && !"true".equalsIgnoreCase(ariaChk)) {
                validateAndClickOption(matchedOpt, targetName, val);
            }
        }
    }

    private void validateAndClickOption(Locator option, String targetName, String optionDesc) {
        // Enforce disabled option rejection
        try {
            String ariaDisabled = option.getAttribute("aria-disabled");
            String disabledAttr = option.getAttribute("disabled");
            if ("true".equalsIgnoreCase(ariaDisabled) || disabledAttr != null) {
                throw new ElementNotInteractableException(
                        "Target option '" + optionDesc + "' in combobox '" + targetName + "' is disabled and cannot be selected",
                        "[ELEMENT_DISABLED]", "enabled", "disabled"
                );
            }
        } catch (ElementNotInteractableException e) {
            throw e;
        } catch (Exception ignored) {}

        option.scrollIntoViewIfNeeded();
        try {
            option.click();
        } catch (Exception ex) {
            // Fallback to dispatch click event if standard click intercepted
            option.dispatchEvent("click");
        }
    }

    private String getAccessibleOptionText(Locator opt) {
        try {
            String ariaLabel = opt.getAttribute("aria-label");
            if (ariaLabel != null && !ariaLabel.isBlank()) {
                return ariaLabel.trim();
            }
            String inner = opt.innerText();
            if (inner != null && !inner.isBlank()) {
                return inner.trim();
            }
            String value = opt.getAttribute("value");
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        } catch (Exception ignored) {}
        return null;
    }
}
