package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Keyboard;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.advanced.exceptions.ElementNotInteractableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Universal handler for SET_CONTENTEDITABLE_TEXT.
 * Supports plain contenteditable elements, nested structures, rich-text editor surfaces
 * with verified framework APIs (Quill), and iframe editors.
 *
 * Enforces strict tag/attribute allowlist parsing for INSERT_HTML, rejecting active content,
 * dangerous URI schemes, event handlers, and unsupported framework editors to prevent state corruption.
 */
public class ContenteditableStrategyHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(ContenteditableStrategyHandler.class);

    private static final Set<String> PERMITTED_TAGS = Set.of(
            "b", "strong", "i", "em", "u", "s", "strike", "del", "mark", "small",
            "sub", "sup", "span", "code", "pre", "p", "div", "blockquote",
            "h1", "h2", "h3", "h4", "h5", "h6", "hr", "br", "ul", "ol", "li",
            "a", "table", "thead", "tbody", "tr", "th", "td"
    );

    private static final Set<String> PERMITTED_GLOBAL_ATTRS = Set.of(
            "class", "id", "title", "dir", "lang"
    );

    private static final Map<String, Set<String>> PERMITTED_TAG_ATTRS = Map.of(
            "a", Set.of("href", "target", "rel"),
            "th", Set.of("colspan", "rowspan", "scope"),
            "td", Set.of("colspan", "rowspan")
    );

    private static final Pattern TAG_PATTERN = Pattern.compile("<(/?)(\\w+)([^>]*)>", Pattern.DOTALL);
    private static final Pattern ATTR_PATTERN = Pattern.compile("([a-zA-Z0-9_-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");

    @Override
    public ActionType getSupportedAction() {
        return ActionType.SET_CONTENTEDITABLE_TEXT;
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
                || "document".equalsIgnoreCase(classification.explicitRole())
                || "textarea".equalsIgnoreCase(classification.tagName());
    }

    @Override
    public StepExecutionResult execute(StrategyExecutionContext context) {
        StepExecutionResult result = context.result();
        Map<String, Object> params = context.step().getParameters() != null ? context.step().getParameters() : Collections.emptyMap();
        Page page = context.page();
        Locator targetLocator = context.targetLocator();
        ElementClassification classification = context.classification();
        String targetName = context.resolvedLocator().getTestObject().getName();

        // 1. Cooperative cancellation check
        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            result.setErrorMessage("Execution cancelled before SET_CONTENTEDITABLE_TEXT execution");
            return result;
        }

        // 2. Parse canonical parameters
        String mode = params.get("mode") != null
                ? String.valueOf(params.get("mode")).trim().toUpperCase()
                : "REPLACE";
        String text = params.get("text") != null ? String.valueOf(params.get("text")) : "";
        String html = params.get("html") != null ? String.valueOf(params.get("html")) : "";
        boolean clearBefore = Boolean.parseBoolean(String.valueOf(params.get("clearBefore")));
        int typingDelayMs = 0;
        if (params.get("typingDelayMs") != null) {
            try {
                typingDelayMs = Integer.parseInt(String.valueOf(params.get("typingDelayMs")).trim());
            } catch (NumberFormatException ignored) {}
        }
        boolean pressEnterAfter = Boolean.parseBoolean(String.valueOf(params.get("pressEnterAfter")));

        // 3. Validate disabled / readonly constraints
        validateInteractable(targetLocator, classification, targetName);

        // 4. Validate HTML security policy for INSERT_HTML
        if ("INSERT_HTML".equals(mode)) {
            sanitizeAndValidateHtml(html, targetName);
        }

        log.debug("Executing ContenteditableStrategyHandler on '{}' [mode={}, typingDelayMs={}, clearBefore={}]",
                targetName, mode, typingDelayMs, clearBefore);

        // 5. Ensure editor surface is focused
        targetLocator.first().focus();

        // 6. Pre-clear if requested or if in REPLACE / CLEAR mode
        if (clearBefore || "REPLACE".equals(mode) || "CLEAR".equals(mode)) {
            executeSelectAllAndClear(targetLocator, page);
        }

        // 7. Execute mode-specific interaction
        switch (mode) {
            case "CLEAR" -> {
                verifyEditorEmpty(targetLocator, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Cleared content of editor '" + targetName + "'");
                return result;
            }
            case "REPLACE" -> {
                insertTextContent(page, targetLocator, text, typingDelayMs, context);
                if (pressEnterAfter) {
                    page.keyboard().press("Enter");
                }
                verifyTextCommitted(targetLocator, text, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Replaced content of editor '" + targetName + "' with " + text.length() + " chars");
                return result;
            }
            case "APPEND" -> {
                moveCaretToEnd(targetLocator);
                insertTextContent(page, targetLocator, text, typingDelayMs, context);
                if (pressEnterAfter) {
                    page.keyboard().press("Enter");
                }
                verifyTextCommitted(targetLocator, text, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Appended " + text.length() + " chars to editor '" + targetName + "'");
                return result;
            }
            case "PREPEND" -> {
                moveCaretToStart(targetLocator);
                insertTextContent(page, targetLocator, text, typingDelayMs, context);
                if (pressEnterAfter) {
                    page.keyboard().press("Enter");
                }
                verifyTextCommitted(targetLocator, text, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Prepended " + text.length() + " chars to editor '" + targetName + "'");
                return result;
            }
            case "INSERT_HTML" -> {
                insertHtmlContent(targetLocator, html, targetName);
                if (pressEnterAfter) {
                    page.keyboard().press("Enter");
                }
                verifyHtmlCommitted(targetLocator, html, targetName);
                result.setStatus(StepExecutionStatus.PASSED);
                result.setDiagnostic("Inserted sanitized HTML structure into editor '" + targetName + "'");
                return result;
            }
            default -> throw new IllegalArgumentException("Unsupported SET_CONTENTEDITABLE_TEXT mode: " + mode);
        }
    }

    private void validateInteractable(Locator locator, ElementClassification classification, String targetName) {
        try {
            String ariaDisabled = locator.first().getAttribute("aria-disabled");
            if ("true".equalsIgnoreCase(ariaDisabled)) {
                throw new ElementNotInteractableException(
                        "Cannot edit disabled contenteditable element '" + targetName + "'",
                        "[ELEMENT_DISABLED]", "editable", "disabled"
                );
            }
            String ariaReadonly = locator.first().getAttribute("aria-readonly");
            String contentEditableAttr = locator.first().getAttribute("contenteditable");
            if ("true".equalsIgnoreCase(ariaReadonly) || "false".equalsIgnoreCase(contentEditableAttr)) {
                throw new ElementNotInteractableException(
                        "Cannot edit readonly contenteditable element '" + targetName + "'",
                        "[ELEMENT_READONLY]", "editable", "readonly"
                );
            }
        } catch (ElementNotInteractableException e) {
            throw e;
        } catch (Exception ex) {
            log.debug("Attribute inspect exception for '{}': {}", targetName, ex.getMessage());
        }
    }

    public static void sanitizeAndValidateHtml(String html, String targetName) {
        if (html == null || html.isBlank()) {
            throw new IllegalArgumentException("Parameter 'html' cannot be empty for INSERT_HTML mode");
        }

        // Structural Tag and Attribute Parser
        Matcher matcher = TAG_PATTERN.matcher(html);
        while (matcher.find()) {
            String tagName = matcher.group(2).toLowerCase();

            // 1. Tag Whitelist
            if (!PERMITTED_TAGS.contains(tagName)) {
                throw new IllegalArgumentException(
                        "[UNSAFE_HTML_REJECTED] Prohibited HTML tag <" + tagName + "> is not in permitted semantic whitelist for '" + targetName + "'"
                );
            }

            // 2. Attribute Whitelist & Scheme Validation
            String rawAttrs = matcher.group(3);
            if (rawAttrs != null && !rawAttrs.isBlank()) {
                Matcher attrMatcher = ATTR_PATTERN.matcher(rawAttrs);
                while (attrMatcher.find()) {
                    String attrName = attrMatcher.group(1).toLowerCase();
                    String attrVal = attrMatcher.group(2) != null ? attrMatcher.group(2) :
                            (attrMatcher.group(3) != null ? attrMatcher.group(3) : attrMatcher.group(4));
                    if (attrVal == null) {
                        attrVal = "";
                    }

                    // Reject all inline event handlers
                    if (attrName.startsWith("on")) {
                        throw new IllegalArgumentException(
                                "[UNSAFE_HTML_REJECTED] Dangerous inline event handler attribute '" + attrName + "' detected for '" + targetName + "'"
                        );
                    }

                    // Reject style attribute
                    if ("style".equals(attrName)) {
                        throw new IllegalArgumentException(
                                "[UNSAFE_HTML_REJECTED] Inline 'style' attribute is prohibited in INSERT_HTML for '" + targetName + "'"
                        );
                    }

                    // Verify attribute allowlist
                    boolean isGlobal = PERMITTED_GLOBAL_ATTRS.contains(attrName);
                    Set<String> tagAllowed = PERMITTED_TAG_ATTRS.getOrDefault(tagName, Collections.emptySet());
                    if (!isGlobal && !tagAllowed.contains(attrName)) {
                        throw new IllegalArgumentException(
                                "[UNSAFE_HTML_REJECTED] Disallowed attribute '" + attrName + "' on <" + tagName + "> for '" + targetName + "'"
                        );
                    }

                    // Validate URL scheme on href/src
                    if ("href".equals(attrName) || "src".equals(attrName)) {
                        String lowerVal = attrVal.trim().toLowerCase();
                        boolean safeScheme = lowerVal.startsWith("http://")
                                || lowerVal.startsWith("https://")
                                || lowerVal.startsWith("mailto:")
                                || lowerVal.startsWith("/")
                                || lowerVal.startsWith("./")
                                || lowerVal.startsWith("#");

                        if (!safeScheme || lowerVal.startsWith("javascript:") || lowerVal.startsWith("vbscript:") || lowerVal.startsWith("data:")) {
                            throw new IllegalArgumentException(
                                    "[UNSAFE_HTML_REJECTED] Dangerous or unauthorized URL scheme in attribute '" + attrName + "': " + attrVal
                            );
                        }
                    }
                }
            }
        }
    }

    private void executeSelectAllAndClear(Locator locator, Page page) {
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
        page.keyboard().press("Backspace");

        // Ensure clear
        locator.first().evaluate("""
                (el) => {
                    if (el.innerText && el.innerText.trim().length > 0) {
                        el.innerText = '';
                        el.dispatchEvent(new Event('input', { bubbles: true }));
                        el.dispatchEvent(new Event('change', { bubbles: true }));
                    }
                }
                """);
    }

    private void moveCaretToEnd(Locator locator) {
        locator.first().evaluate("""
                (el) => {
                    const range = document.createRange();
                    range.selectNodeContents(el);
                    range.collapse(false);
                    const sel = window.getSelection();
                    if (sel) {
                        sel.removeAllRanges();
                        sel.addRange(range);
                    }
                }
                """);
    }

    private void moveCaretToStart(Locator locator) {
        locator.first().evaluate("""
                (el) => {
                    const range = document.createRange();
                    range.selectNodeContents(el);
                    range.collapse(true);
                    const sel = window.getSelection();
                    if (sel) {
                        sel.removeAllRanges();
                        sel.addRange(range);
                    }
                }
                """);
    }

    private void insertTextContent(Page page, Locator locator, String text, int typingDelayMs, StrategyExecutionContext context) {
        if (text == null || text.isEmpty()) {
            return;
        }

        if (typingDelayMs > 0) {
            char[] chars = text.toCharArray();
            for (char c : chars) {
                if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
                    break;
                }
                page.keyboard().type(String.valueOf(c), new Keyboard.TypeOptions().setDelay(typingDelayMs));
            }
        } else {
            page.keyboard().insertText(text);
        }

        locator.first().evaluate("(el) => el.dispatchEvent(new Event('input', { bubbles: true }))");
    }

    private void insertHtmlContent(Locator locator, String html, String targetName) {
        // Framework safety check & insertion evaluation
        Map<String, Object> evalResult = (Map<String, Object>) locator.first().evaluate("""
                (el, sanitizedHtml) => {
                    // Check for detected but unsupported frameworks (ProseMirror, TipTap, Slate, TinyMCE, CKEditor)
                    const isProseMirror = !!el.closest('.ProseMirror');
                    const isTipTap = !!el.closest('.tiptap');
                    const isSlate = !!el.closest('[data-slate-editor]');
                    const isTinyMCE = !!el.closest('.mce-content-body');
                    const isCKEditor = !!el.closest('.ck-content');

                    if (isProseMirror || isTipTap || isSlate || isTinyMCE || isCKEditor) {
                        const frameworkName = isProseMirror ? 'ProseMirror' :
                                              isTipTap ? 'TipTap' :
                                              isSlate ? 'Slate' :
                                              isTinyMCE ? 'TinyMCE' : 'CKEditor';
                        return { status: 'UNSUPPORTED_FRAMEWORK', framework: frameworkName };
                    }

                    // Framework check: Quill (supported)
                    const qlContainer = el.closest ? el.closest('.ql-container') : null;
                    if (qlContainer && (qlContainer.__quill || (window.Quill && window.Quill.find(qlContainer)))) {
                        const q = qlContainer.__quill || window.Quill.find(qlContainer);
                        const range = (typeof q.getSelection === 'function' && q.getSelection()) || { index: (typeof q.getLength === 'function' ? q.getLength() : 0), length: 0 };
                        if (q.clipboard && typeof q.clipboard.dangerouslyPasteHTML === 'function') {
                            q.clipboard.dangerouslyPasteHTML(range.index, sanitizedHtml, 'user');
                            if (typeof q.update === 'function') q.update();
                            const modelText = typeof q.getText === 'function' ? q.getText() : '';
                            const modelHtml = q.root ? q.root.innerHTML : '';
                            return { status: 'SUCCESS', framework: 'Quill', committedModelText: modelText, committedModelHtml: modelHtml };
                        }
                    }

                    // Plain contenteditable DOM insertion via Contextual Fragment
                    const sel = window.getSelection();
                    if (sel && sel.rangeCount > 0) {
                        const range = sel.getRangeAt(0);
                        range.deleteContents();
                        const frag = document.createRange().createContextualFragment(sanitizedHtml);
                        range.insertNode(frag);
                    } else {
                        const frag = document.createRange().createContextualFragment(sanitizedHtml);
                        el.appendChild(frag);
                    }
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                    return { status: 'SUCCESS', framework: 'DOM', innerHtml: el.innerHTML };
                }
                """, html);

        if (evalResult != null) {
            String status = String.valueOf(evalResult.get("status"));
            if ("UNSUPPORTED_FRAMEWORK".equals(status)) {
                String fw = String.valueOf(evalResult.get("framework"));
                throw new ElementNotInteractableException(
                        "Editor '" + targetName + "' is managed by framework '" + fw +
                                "' which does not expose a verified programmatic HTML insertion bridge. Direct DOM insertion is prohibited to prevent internal state corruption.",
                        "[UNSUPPORTED_FRAMEWORK_INSERTION]", "supported_api", fw
                );
            }
            if ("SUCCESS".equals(status) && "Quill".equals(evalResult.get("framework"))) {
                // Verify framework state
                String committedHtml = String.valueOf(evalResult.get("committedModelHtml"));
                String committedText = String.valueOf(evalResult.get("committedModelText"));
                if (committedHtml.isEmpty() && committedText.isEmpty()) {
                    throw new ElementNotInteractableException(
                            "Quill editor model update failed after HTML insertion on '" + targetName + "'",
                            "[FRAMEWORK_MODEL_UPDATE_FAILED]", html, ""
                    );
                }
            }
        }
    }

    private void verifyEditorEmpty(Locator locator, String targetName) {
        String text = locator.first().innerText();
        if (text != null && !text.trim().isEmpty()) {
            throw new ElementNotInteractableException(
                    "Editor '" + targetName + "' was expected to be empty after CLEAR, but found: '" + text.trim() + "'",
                    "[EDITOR_CLEAR_FAILED]", "", text.trim()
            );
        }
    }

    private void verifyTextCommitted(Locator locator, String expectedText, String targetName) {
        if (expectedText == null || expectedText.isEmpty()) {
            return;
        }
        String committed = locator.first().innerText();
        if (committed == null || !committed.contains(expectedText)) {
            throw new ElementNotInteractableException(
                    "Editor '" + targetName + "' committed text did not contain expected content: '" + expectedText + "' (actual: '" + committed + "')",
                    "[EDITOR_CONTENT_MISMATCH]", expectedText, committed
            );
        }
    }

    private void verifyHtmlCommitted(Locator locator, String expectedHtml, String targetName) {
        String inner = locator.first().innerHTML();
        if (inner == null || inner.isEmpty()) {
            throw new ElementNotInteractableException(
                    "Editor '" + targetName + "' innerHTML was empty after INSERT_HTML",
                    "[EDITOR_CONTENT_MISMATCH]", expectedHtml, inner
            );
        }
    }
}
