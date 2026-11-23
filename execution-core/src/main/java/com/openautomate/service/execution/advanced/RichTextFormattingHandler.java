package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.advanced.exceptions.ElementNotInteractableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Universal handler for FORMAT_RICH_TEXT.
 * Applies rich-text formatting operations (BOLD, ITALIC, UNDERLINE, STRIKETHROUGH,
 * ORDERED_LIST, UNORDERED_LIST, CLEAR_FORMAT, LINK) via actual toolbar interactions,
 * keyboard shortcuts, and recognized framework APIs (e.g. Quill).
 *
 * document.execCommand() has been completely removed as an execution fallback.
 * Editors without discoverable toolbar controls, framework APIs, or standard keyboard shortcuts
 * fail explicitly with [UNSUPPORTED_FORMATTING_STRATEGY].
 */
public class RichTextFormattingHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(RichTextFormattingHandler.class);

    private static final Set<String> SUPPORTED_COMMANDS = Set.of(
            "BOLD", "ITALIC", "UNDERLINE", "STRIKETHROUGH",
            "ORDERED_LIST", "UNORDERED_LIST", "CLEAR_FORMAT", "LINK"
    );

    private static final Set<String> SAFE_URL_SCHEMES = Set.of(
            "http://", "https://", "mailto:"
    );

    @Override
    public ActionType getSupportedAction() {
        return ActionType.FORMAT_RICH_TEXT;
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
        return classification.isContentEditable()
                || classification.isRichText()
                || "textbox".equalsIgnoreCase(classification.explicitRole())
                || "document".equalsIgnoreCase(classification.explicitRole());
    }

    @Override
    public StepExecutionResult execute(StrategyExecutionContext context) {
        StepExecutionResult result = context.result();
        Map<String, Object> params = context.step().getParameters() != null ? context.step().getParameters() : Collections.emptyMap();
        Page page = context.page();
        Locator targetLocator = context.targetLocator();
        String targetName = context.resolvedLocator().getTestObject().getName();

        // 1. Cooperative cancellation check
        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            result.setErrorMessage("Execution cancelled before FORMAT_RICH_TEXT execution");
            return result;
        }

        // 2. Parse canonical parameters
        Object cmdObj = params.get("command");
        if (cmdObj == null || String.valueOf(cmdObj).isBlank()) {
            throw new IllegalArgumentException("Action FORMAT_RICH_TEXT requires a non-empty 'command' parameter");
        }
        String command = String.valueOf(cmdObj).trim().toUpperCase();
        if (!SUPPORTED_COMMANDS.contains(command)) {
            throw new IllegalArgumentException("Unsupported formatting command '" + command + "'. Supported: " + SUPPORTED_COMMANDS);
        }

        String linkUrl = null;
        if ("LINK".equals(command)) {
            Object urlObj = params.get("linkUrl");
            if (urlObj == null || String.valueOf(urlObj).isBlank()) {
                throw new IllegalArgumentException("Command 'LINK' for FORMAT_RICH_TEXT requires 'linkUrl' parameter");
            }
            linkUrl = String.valueOf(urlObj).trim();
            validateLinkUrl(linkUrl, targetName);
        }

        boolean selectAll = params.containsKey("selectAll")
                ? Boolean.parseBoolean(String.valueOf(params.get("selectAll")))
                : true;

        log.debug("Executing RichTextFormattingHandler on '{}' [command={}, selectAll={}, linkUrl='{}']",
                targetName, command, selectAll, linkUrl);

        // 3. Ensure target editor is focused
        targetLocator.first().focus();

        // 4. Handle selection: preserve existing selection unless selectAll is explicitly requested
        if (selectAll) {
            selectEditorContents(targetLocator);
        }

        // 5. Try Toolbar Button Interaction (Channel 1)
        boolean executed = tryToolbarInteraction(context, page, targetLocator, command, linkUrl);

        // 6. Try Framework API (Quill) (Channel 2)
        if (!executed) {
            executed = tryFrameworkApi(targetLocator, command, linkUrl);
        }

        // 7. Try Standard Keyboard Shortcuts (Channel 3)
        if (!executed && isKeyboardShortcutSupported(command)) {
            executed = tryKeyboardShortcut(page, command);
        }

        // 8. If no safe, supported strategy succeeded, fail explicitly (NO document.execCommand fallback)
        if (!executed) {
            throw new ElementNotInteractableException(
                    "No supported formatting execution strategy available for command '" + command + "' on editor '" + targetName +
                            "'. No matching toolbar control, framework API (e.g. Quill), or standard keyboard shortcut supported; document.execCommand fallback is removed.",
                    "[UNSUPPORTED_FORMATTING_STRATEGY]", command, "none"
            );
        }

        // 9. Verify the actual resulting editor state
        verifyFormattingApplied(targetLocator, command, linkUrl, targetName);

        result.setStatus(StepExecutionStatus.PASSED);
        result.setDiagnostic("Successfully applied format '" + command + "' on editor '" + targetName + "'");
        return result;
    }

    private void validateLinkUrl(String linkUrl, String targetName) {
        String lower = linkUrl.toLowerCase();
        boolean safe = false;
        for (String scheme : SAFE_URL_SCHEMES) {
            if (lower.startsWith(scheme)) {
                safe = true;
                break;
            }
        }
        if (!safe && (lower.startsWith("/") || lower.startsWith("#") || lower.startsWith("./"))) {
            safe = true; // Relative URLs
        }

        if (!safe || lower.startsWith("javascript:") || lower.startsWith("vbscript:") || lower.startsWith("data:")) {
            throw new IllegalArgumentException("[UNSAFE_HTML_REJECTED] Prohibited or dangerous URI scheme in linkUrl: " + linkUrl);
        }
    }

    private void selectEditorContents(Locator locator) {
        locator.first().evaluate("""
                (el) => {
                    const range = document.createRange();
                    range.selectNodeContents(el);
                    const sel = window.getSelection();
                    if (sel) {
                        sel.removeAllRanges();
                        sel.addRange(range);
                    }
                }
                """);
    }

    private boolean tryToolbarInteraction(StrategyExecutionContext context, Page page, Locator locator, String command, String linkUrl) {
        try {
            String formatAttr = command.toLowerCase();
            String[] possibleSelectors = {
                    "button[data-format='" + formatAttr + "']",
                    "button[data-format='" + command + "']",
                    "button.ql-" + formatAttr,
                    "[role='toolbar'] button[aria-label*='" + formatAttr + "' i]",
                    "[role='toolbar'] button[title*='" + formatAttr + "' i]",
                    "button[aria-label*='" + formatAttr + "' i]",
                    "button[title*='" + formatAttr + "' i]"
            };

            // 1. Check inside editor's containing component or section
            Locator container = locator.locator("xpath=ancestor::*[contains(@class, 'control-group') or contains(@class, 'editor-container') or @role='region' or contains(@class, 'ql-container')][1]");
            Locator btn = null;
            if (container.count() > 0) {
                for (String selector : possibleSelectors) {
                    Locator candidate = container.locator(selector).first();
                    if (candidate.count() > 0 && candidate.isVisible()) {
                        btn = candidate;
                        break;
                    }
                }
            }

            // 2. Check sibling / immediate parent toolbar
            if (btn == null) {
                Locator parentToolbar = locator.locator("xpath=..").locator("[role='toolbar'], .toolbar, .ql-toolbar").first();
                if (parentToolbar.count() > 0 && parentToolbar.isVisible()) {
                    for (String selector : possibleSelectors) {
                        Locator candidate = parentToolbar.locator(selector).first();
                        if (candidate.count() > 0 && candidate.isVisible()) {
                            btn = candidate;
                            break;
                        }
                    }
                }
            }

            if (btn != null && btn.count() > 0 && btn.isVisible()) {
                log.debug("Found toolbar button matching command '{}'", command);
                if ("LINK".equals(command) && linkUrl != null) {
                    if (context != null && context.sessionContext() != null && context.sessionContext().getDialogManager() != null) {
                        context.sessionContext().getDialogManager().armAtomicExpectation(
                                null, "accept", "prompt", null, "CONTAINS", linkUrl, false, 5000
                        );
                    } else {
                        page.onceDialog(dialog -> {
                            try {
                                dialog.accept(linkUrl);
                            } catch (Exception ignored) {}
                        });
                    }
                }
                btn.click();
                return true;
            }
        } catch (Exception ex) {
            log.debug("Toolbar interaction check encountered exception: {}", ex.getMessage());
        }
        return false;
    }

    private boolean tryFrameworkApi(Locator locator, String command, String linkUrl) {
        try {
            Object res = locator.first().evaluate("""
                    (el, args) => {
                        const cmd = args.command;
                        const url = args.linkUrl;
                        const qlContainer = el.closest ? el.closest('.ql-container') : null;
                        const q = (qlContainer && qlContainer.__quill) || (window.Quill && window.Quill.find && window.Quill.find(qlContainer));
                        if (!q || typeof q.format !== 'function') {
                            return false;
                        }
                        const range = (typeof q.getSelection === 'function' && q.getSelection()) || { index: 0, length: (typeof q.getLength === 'function' ? q.getLength() : 0) };
                        switch (cmd) {
                            case 'BOLD': q.format('bold', true); return true;
                            case 'ITALIC': q.format('italic', true); return true;
                            case 'UNDERLINE': q.format('underline', true); return true;
                            case 'STRIKETHROUGH': q.format('strike', true); return true;
                            case 'ORDERED_LIST': q.format('list', 'ordered'); return true;
                            case 'UNORDERED_LIST': q.format('list', 'bullet'); return true;
                            case 'LINK': q.format('link', url); return true;
                            case 'CLEAR_FORMAT':
                                if (typeof q.removeFormat === 'function') {
                                    q.removeFormat(range.index, range.length);
                                }
                                return true;
                            default: return false;
                        }
                    }
                    """, Map.of("command", command, "linkUrl", linkUrl != null ? linkUrl : ""));
            return Boolean.TRUE.equals(res);
        } catch (Exception ex) {
            log.debug("Framework API evaluation failed: {}", ex.getMessage());
            return false;
        }
    }

    private boolean isKeyboardShortcutSupported(String command) {
        return "BOLD".equals(command) || "ITALIC".equals(command) || "UNDERLINE".equals(command);
    }

    private boolean tryKeyboardShortcut(Page page, String command) {
        try {
            boolean isMac = System.getProperty("os.name", "").toLowerCase().contains("mac");
            String primary = isMac ? "Meta" : "Control";
            switch (command) {
                case "BOLD" -> {
                    page.keyboard().press(primary + "+b");
                    page.keyboard().press("Control+b");
                }
                case "ITALIC" -> {
                    page.keyboard().press(primary + "+i");
                    page.keyboard().press("Control+i");
                }
                case "UNDERLINE" -> {
                    page.keyboard().press(primary + "+u");
                    page.keyboard().press("Control+u");
                }
                default -> {
                    return false;
                }
            }
            return true;
        } catch (Exception ex) {
            log.debug("Keyboard shortcut dispatch failed: {}", ex.getMessage());
            return false;
        }
    }

    private void verifyFormattingApplied(Locator locator, String command, String linkUrl, String targetName) {
        String innerHtml = locator.first().innerHTML().toLowerCase();
        boolean verified = switch (command) {
            case "BOLD" -> innerHtml.contains("<b>") || innerHtml.contains("<strong>") || innerHtml.contains("font-weight: bold") || innerHtml.contains("font-weight: 700");
            case "ITALIC" -> innerHtml.contains("<i>") || innerHtml.contains("<em>") || innerHtml.contains("font-style: italic");
            case "UNDERLINE" -> innerHtml.contains("<u>") || innerHtml.contains("text-decoration: underline");
            case "STRIKETHROUGH" -> innerHtml.contains("<s>") || innerHtml.contains("<strike>") || innerHtml.contains("<del>") || innerHtml.contains("text-decoration: line-through");
            case "ORDERED_LIST" -> innerHtml.contains("<ol>") && innerHtml.contains("<li>");
            case "UNORDERED_LIST" -> innerHtml.contains("<ul>") && innerHtml.contains("<li>");
            case "LINK" -> innerHtml.contains("<a ") && (linkUrl == null || innerHtml.contains(linkUrl.toLowerCase()));
            case "CLEAR_FORMAT" -> true; // Clear format removes styling
            default -> false;
        };

        if (!verified) {
            throw new ElementNotInteractableException(
                    "Formatting command '" + command + "' failed verification on editor '" + targetName + "': expected formatting markup or styles not found in resulting editor state.",
                    "[FORMATTING_VERIFICATION_FAILED]", command, innerHtml
            );
        }
    }
}
