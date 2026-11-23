package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.advanced.exceptions.VirtualizedItemNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Universal handler for SCROLL_TO_VIRTUAL_ITEM.
 * Automates discovery and incremental container scrolling for virtualized lists,
 * grids, and DOM-recycled containers across all browser engines using condition-based
 * stabilization and verified viewport visibility.
 */
public class VirtualizedListStrategyHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(VirtualizedListStrategyHandler.class);

    @Override
    public ActionType getSupportedAction() {
        return ActionType.SCROLL_TO_VIRTUAL_ITEM;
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
        return classification.isListbox()
                || classification.isGrid()
                || "div".equalsIgnoreCase(classification.tagName())
                || "ul".equalsIgnoreCase(classification.tagName())
                || "section".equalsIgnoreCase(classification.tagName())
                || "main".equalsIgnoreCase(classification.tagName());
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

        String targetText = getString(params, "targetText");
        String targetSelector = getString(params, "targetSelector");
        String itemKey = getString(params, "itemKey");

        if ((targetText == null || targetText.isBlank())
                && (targetSelector == null || targetSelector.isBlank())
                && (itemKey == null || itemKey.isBlank())) {
            throw VirtualizedItemNotFoundException.itemNotFound(
                    "Action SCROLL_TO_VIRTUAL_ITEM requires at least one of 'targetText', 'targetSelector', or 'itemKey'.",
                    "targetText or targetSelector", "none"
            );
        }

        Locator targetLocator = context.targetLocator();
        if (targetLocator == null || targetLocator.count() == 0) {
            throw VirtualizedItemNotFoundException.containerNotFound(
                    "Scroll container '" + targetName + "' not found on page.");
        }

        Locator container = targetLocator.first();

        // 1. Resolve Direction First for Direction-Aware Scrollability Verification
        String direction = getString(params, "direction");
        if (direction == null || direction.isBlank()) {
            direction = "DOWN";
        }
        direction = direction.trim().toUpperCase();

        Boolean isScrollable = (Boolean) container.evaluate("""
                (el, dir) => {
                    const style = window.getComputedStyle(el);
                    const canScrollY = (style.overflowY === 'auto' || style.overflowY === 'scroll' || style.overflow === 'auto' || style.overflow === 'scroll')
                        && (el.scrollHeight > el.clientHeight + 1);
                    const canScrollX = (style.overflowX === 'auto' || style.overflowX === 'scroll' || style.overflow === 'auto' || style.overflow === 'scroll')
                        && (el.scrollWidth > el.clientWidth + 1);
                    const isBody = el === document.body || el === document.documentElement;
                    if (dir === 'RIGHT' || dir === 'LEFT') {
                        return canScrollX || (isBody && document.documentElement.scrollWidth > window.innerWidth);
                    }
                    return canScrollY || isBody || el.scrollHeight > el.clientHeight + 1;
                }
                """, direction);

        if (Boolean.FALSE.equals(isScrollable)) {
            // Check if container has a scrollable child or parent
            Locator childScrollable = container.locator("[style*='overflow'], .virtual-list, .virtual-scroll-container, [role='feed']").first();
            if (childScrollable.count() > 0) {
                container = childScrollable;
            } else {
                throw VirtualizedItemNotFoundException.containerNotScrollable(
                        "Target element '" + targetName + "' is not scrollable in direction " + direction + " (scrollHeight <= clientHeight and overflow is not scroll/auto).",
                        "scrollable container", "non-scrollable"
                );
            }
        }

        // 2. Resolve Parameters
        int scrollDelta = 400;
        if (params.containsKey("scrollDelta") && params.get("scrollDelta") != null) {
            scrollDelta = Integer.parseInt(String.valueOf(params.get("scrollDelta")).trim());
        }

        int maxScrollIterations = 25;
        if (params.containsKey("maxScrollIterations") && params.get("maxScrollIterations") != null) {
            maxScrollIterations = Integer.parseInt(String.valueOf(params.get("maxScrollIterations")).trim());
        }

        String alignment = getString(params, "alignment");
        if (alignment == null || alignment.isBlank()) {
            alignment = "NEAREST";
        }
        alignment = alignment.trim().toUpperCase();

        int timeoutMs = context.timeoutMs() > 0 ? context.timeoutMs() : 10000;
        long deadline = System.currentTimeMillis() + timeoutMs;

        // 3. Search and Scroll Loop
        Locator matchedItem = null;
        int iteration = 0;

        while (iteration <= maxScrollIterations) {
            if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
                result.setStatus(StepExecutionStatus.CANCELLED);
                return result;
            }

            if (System.currentTimeMillis() >= deadline) {
                throw VirtualizedItemNotFoundException.searchTimeout(
                        "Search timeout expired (" + timeoutMs + "ms) while scrolling for virtual item: "
                                + (targetText != null ? targetText : targetSelector),
                        targetText != null ? targetText : targetSelector,
                        "timed out after " + iteration + " iterations"
                );
            }

            // Check if target item is currently rendered and present in container DOM
            matchedItem = findRenderedItem(container, targetText, targetSelector, itemKey);
            if (matchedItem != null && matchedItem.count() > 0 && matchedItem.first().isVisible()) {
                log.debug("Target item materialized at iteration {}", iteration);
                break;
            }

            if (iteration == maxScrollIterations) {
                throw VirtualizedItemNotFoundException.budgetExhausted(
                        "Virtualized search budget exhausted (" + maxScrollIterations + " iterations) without finding item: "
                                + (targetText != null ? targetText : targetSelector),
                        targetText != null ? targetText : targetSelector,
                        "exhausted " + maxScrollIterations + " iterations"
                );
            }

            // Scroll container by scrollDelta
            @SuppressWarnings("unchecked")
            Map<String, Object> scrollInfo = (Map<String, Object>) container.evaluate("""
                    (el, arg) => {
                        const prevTop = el.scrollTop;
                        const prevLeft = el.scrollLeft;
                        const maxTop = Math.max(0, el.scrollHeight - el.clientHeight);
                        const maxLeft = Math.max(0, el.scrollWidth - el.clientWidth);

                        if (arg.dir === 'DOWN') {
                            el.scrollTop = Math.min(el.scrollTop + arg.delta, maxTop);
                        } else if (arg.dir === 'UP') {
                            el.scrollTop = Math.max(el.scrollTop - arg.delta, 0);
                        } else if (arg.dir === 'RIGHT') {
                            el.scrollLeft = Math.min(el.scrollLeft + arg.delta, maxLeft);
                        } else if (arg.dir === 'LEFT') {
                            el.scrollLeft = Math.max(el.scrollLeft - arg.delta, 0);
                        }

                        el.dispatchEvent(new Event('scroll', { bubbles: true }));

                        const atEnd = (arg.dir === 'DOWN' && el.scrollTop >= maxTop - 2)
                                   || (arg.dir === 'UP' && el.scrollTop <= 2)
                                   || (arg.dir === 'RIGHT' && el.scrollLeft >= maxLeft - 2)
                                   || (arg.dir === 'LEFT' && el.scrollLeft <= 2);

                        return {
                            prevTop: prevTop,
                            prevLeft: prevLeft,
                            currentTop: el.scrollTop,
                            currentLeft: el.scrollLeft,
                            scrolled: el.scrollTop !== prevTop || el.scrollLeft !== prevLeft,
                            atEnd: atEnd
                        };
                    }
                    """, Map.of("delta", scrollDelta, "dir", direction));

            boolean atEnd = scrollInfo != null && Boolean.TRUE.equals(scrollInfo.get("atEnd"));
            boolean didScroll = scrollInfo != null && Boolean.TRUE.equals(scrollInfo.get("scrolled"));

            // Check if end of list reached without infinite loading
            if (atEnd && !didScroll) {
                // Check if infinite loading indicator is present
                Boolean isLoading = (Boolean) container.evaluate("""
                        (el) => {
                            return el.getAttribute('aria-busy') === 'true'
                                || el.querySelector('.loading, .spinner, [aria-busy="true"]') !== null;
                        }
                        """);

                if (!Boolean.TRUE.equals(isLoading)) {
                    // Check once more if item appeared at end of list
                    matchedItem = findRenderedItem(container, targetText, targetSelector, itemKey);
                    if (matchedItem != null && matchedItem.count() > 0 && matchedItem.first().isVisible()) {
                        break;
                    }
                    throw VirtualizedItemNotFoundException.itemNotFound(
                            "End of scrollable container reached without finding item: "
                                    + (targetText != null ? targetText : targetSelector),
                            targetText != null ? targetText : targetSelector,
                            "end of list"
                    );
                }
            }

            // Condition-based wait for DOM recycling / scroll progress without arbitrary fixed sleep
            waitForScrollProgress(container, targetText, targetSelector, deadline);

            iteration++;
        }

        if (matchedItem == null || matchedItem.count() == 0) {
            throw VirtualizedItemNotFoundException.itemNotFound(
                    "Failed to resolve materialized virtual item: " + (targetText != null ? targetText : targetSelector),
                    targetText != null ? targetText : targetSelector, "none"
            );
        }

        // 4. Align Target Item into Viewport and Revalidate Identity
        container.evaluate("""
                (c, arg) => {
                    let el = null;
                    if (arg.key) {
                        const items = c.querySelectorAll('[data-key], [data-index], [data-id]');
                        for (const it of items) {
                            if (it.getAttribute('data-key') === arg.key || it.getAttribute('data-index') === arg.key || it.getAttribute('data-id') === arg.key) {
                                el = it;
                                break;
                            }
                        }
                    } else if (arg.sel) {
                        el = c.querySelector(arg.sel);
                    } else if (arg.text) {
                        const items = c.querySelectorAll('.virtual-item, [role="listitem"], [role="row"], li, div');
                        for (const it of items) {
                            if ((it.innerText || it.textContent || '').trim() === arg.text) {
                                el = it;
                                break;
                            }
                        }
                    }
                    if (el) {
                        const block = arg.align === 'START' ? 'start' : arg.align === 'CENTER' ? 'center' : arg.align === 'END' ? 'end' : 'nearest';
                        el.scrollIntoView({ block: block, inline: 'nearest', behavior: 'instant' });
                    }
                }
                """, Map.of("key", itemKey != null ? itemKey : "",
                "sel", targetSelector != null ? targetSelector : "",
                "text", targetText != null ? targetText : "",
                "align", alignment));

        // Re-resolve item after scroll to ensure reference stability against recycled DOM nodes
        Locator finalItem = findRenderedItem(container, targetText, targetSelector, itemKey);
        if (finalItem == null || finalItem.count() == 0) {
            throw VirtualizedItemNotFoundException.itemNotFound(
                    "Virtualized item detached during alignment: " + (targetText != null ? targetText : targetSelector),
                    targetText != null ? targetText : targetSelector, "detached"
            );
        }

        // 5. Verify Item is Actually Connected and Visible in Viewport
        Boolean isAttachedAndVisible = (Boolean) finalItem.first().evaluate("""
                (el) => {
                    if (!el.isConnected) return false;
                    const rect = el.getBoundingClientRect();
                    return rect.width > 0 && rect.height > 0
                        && rect.top < window.innerHeight && rect.bottom > 0;
                }
                """);

        if (Boolean.FALSE.equals(isAttachedAndVisible)) {
            finalItem.first().scrollIntoViewIfNeeded();
        }

        result.setStatus(StepExecutionStatus.PASSED);
        return result;
    }

    private Locator findRenderedItem(Locator container, String text, String selector, String key) {
        if (key != null && !key.isBlank()) {
            Locator byKey = container.locator("[data-key='" + key + "'], [data-index='" + key + "'], [data-id='" + key + "']");
            if (byKey.count() > 0) {
                return byKey;
            }
        }

        if (selector != null && !selector.isBlank()) {
            Locator bySel = container.locator(selector);
            if (bySel.count() > 0) {
                return bySel;
            }
        }

        if (text != null && !text.isBlank()) {
            // Prefer exact text match to prevent prefix collisions (e.g. 'Item #5' matching 'Item #50')
            Locator exactText = container.getByText(text, new Locator.GetByTextOptions().setExact(true));
            if (exactText.count() > 0 && exactText.first().isVisible()) {
                return exactText.first();
            }
            Locator pageExactText = container.page().getByText(text, new Page.GetByTextOptions().setExact(true));
            if (pageExactText.count() > 0 && pageExactText.first().isVisible()) {
                return pageExactText.first();
            }

            // Trimmed or word-boundary match within list items (excludes container wrapper elements)
            Locator items = container.locator("[role='listitem'], [role='row'], [role='option'], .virtual-item, .infinite-item, li");
            int count = items.count();
            for (int i = 0; i < count; i++) {
                Locator item = items.nth(i);
                String itemText = item.innerText();
                if (itemText != null) {
                    String trimmed = itemText.trim();
                    if (trimmed.equals(text) || trimmed.equalsIgnoreCase(text)) {
                        return item;
                    }
                }
            }
            // Unicode and punctuation-safe word boundary regex with Pattern.quote
            Pattern wordPattern = Pattern.compile("(?i)(?:^|[\\s\\p{Punct}])" + Pattern.quote(text.trim()) + "(?:$|[\\s\\p{Punct}])", Pattern.UNICODE_CHARACTER_CLASS);
            for (int i = 0; i < count; i++) {
                Locator item = items.nth(i);
                String itemText = item.innerText();
                if (itemText != null && wordPattern.matcher(itemText.trim()).find()) {
                    return item;
                }
            }
        }

        return null;
    }

    private void waitForScrollProgress(Locator container, String text, String selector, long deadline) {
        long remaining = Math.max(10, Math.min(250, deadline - System.currentTimeMillis()));
        try {
            container.page().waitForFunction("""
                    (arg) => {
                        // Condition: Target item appeared in document
                        if (arg.text) {
                            const exact = Array.from(document.querySelectorAll('[role="listitem"], .virtual-item, [role="row"], li, div'))
                                .some(el => el.textContent && el.textContent.trim() === arg.text.trim());
                            if (exact) return true;
                        }
                        if (arg.selector && document.querySelector(arg.selector)) return true;
                        return false;
                    }
                    """, Map.of("text", text != null ? text : "", "selector", selector != null ? selector : ""),
                    new Page.WaitForFunctionOptions().setTimeout(remaining)
            );
        } catch (Exception ignored) {
            // Bounded wait completes or times out naturally per iteration
        }
    }

    private String getString(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val != null ? String.valueOf(val) : null;
    }
}
