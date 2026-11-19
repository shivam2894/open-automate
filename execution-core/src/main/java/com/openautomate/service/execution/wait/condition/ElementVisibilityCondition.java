package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.service.execution.wait.*;

import java.util.List;

/**
 * Condition evaluator for WAIT_FOR_ELEMENT_VISIBLE and WAIT_FOR_ELEMENT_HIDDEN.
 * Adheres strictly to native Playwright visibility semantics and matching-set rules.
 */
public class ElementVisibilityCondition implements WaitCondition {

    private final ScopedLocator scopedLocator;
    private final boolean waitForVisible; // true for VISIBLE, false for HIDDEN

    public ElementVisibilityCondition(ScopedLocator scopedLocator, boolean waitForVisible) {
        this.scopedLocator = scopedLocator;
        this.waitForVisible = waitForVisible;
    }

    @Override
    public WaitResult evaluate(WaitExecutionContext context) {
        List<TestObjectLocator> locators = scopedLocator.getEnabledLocators();
        if (locators.isEmpty()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_TARGET_NOT_FOUND,
                    "Target object '" + scopedLocator.getTestObject().getName() + "' has no enabled locators configured",
                    context.getElapsedDurationMs(),
                    "enabled locators > 0",
                    "0 enabled locators",
                    scopedLocator.getFramePath()
            );
        }

        while (!context.isDeadlineExhausted()) {
            context.checkCancelled();

            try {
                // Evaluate candidate locators in priority order
                for (TestObjectLocator locDef : locators) {
                    Locator locator = scopedLocator.getLocator(locDef);
                    if (locator == null) {
                        continue;
                    }

                    int count = locator.count();

                    if (waitForVisible) {
                        // VISIBLE: 0 -> wait, 1 -> evaluate isVisible(), >1 -> ambiguous
                        if (count == 1) {
                            if (locator.first().isVisible()) {
                                return WaitResult.satisfied(
                                        context.getElapsedDurationMs(),
                                        "Element '" + scopedLocator.getTestObject().getName() + "' is visible",
                                        "visible"
                                );
                            }
                        } else if (count > 1) {
                            throw new WaitExecutionException(
                                    WaitFailureReason.WAIT_TARGET_AMBIGUOUS,
                                    "Target element '" + scopedLocator.getTestObject().getName() +
                                            "' matched " + count + " elements in DOM; uniqueness required",
                                    context.getElapsedDurationMs(),
                                    "count == 1",
                                    "count == " + count,
                                    scopedLocator.getFramePath()
                            );
                        }
                    } else {
                        // HIDDEN: 0 -> success, 1 -> evaluate !isVisible(), >1 -> all must be hidden
                        if (count == 0) {
                            return WaitResult.satisfied(
                                    context.getElapsedDurationMs(),
                                    "Element '" + scopedLocator.getTestObject().getName() + "' is hidden (0 elements in DOM)",
                                    "hidden"
                            );
                        } else if (count == 1) {
                            if (!locator.first().isVisible()) {
                                return WaitResult.satisfied(
                                        context.getElapsedDurationMs(),
                                        "Element '" + scopedLocator.getTestObject().getName() + "' is hidden (non-visible)",
                                        "hidden"
                                );
                            }
                        } else {
                            // Multiple matches: verify if ALL are hidden
                            boolean anyVisible = false;
                            for (int i = 0; i < count; i++) {
                                if (locator.nth(i).isVisible()) {
                                    anyVisible = true;
                                    break;
                                }
                            }
                            if (!anyVisible) {
                                return WaitResult.satisfied(
                                        context.getElapsedDurationMs(),
                                        "All " + count + " matching elements for '" +
                                                scopedLocator.getTestObject().getName() + "' are hidden",
                                        "hidden"
                                );
                            }
                        }
                    }
                }
            } catch (PlaywrightException pe) {
                String msg = pe.getMessage() != null ? pe.getMessage().toLowerCase() : "";
                if (msg.contains("frame was detached") || msg.contains("frame has been detached")) {
                    throw new WaitExecutionException(
                            WaitFailureReason.WAIT_FRAME_DETACHED,
                            "Target frame detached during wait evaluation: " + scopedLocator.getFramePath(),
                            context.getElapsedDurationMs(),
                            "frame attached",
                            "frame detached",
                            scopedLocator.getFramePath(),
                            pe
                    );
                }
                if (msg.contains("target page, context or browser has been closed")) {
                    throw new WaitExecutionException(
                            WaitFailureReason.WAIT_PAGE_CLOSED,
                            "Page or browser closed during wait evaluation",
                            context.getElapsedDurationMs(),
                            "page open",
                            "page closed",
                            scopedLocator.getFramePath(),
                            pe
                    );
                }
                throw pe;
            }

            context.pollPause(50);
        }

        // Deadline exhausted
        String expected = waitForVisible ? "visible" : "hidden";
        throw new WaitExecutionException(
                WaitFailureReason.WAIT_TIMEOUT,
                "Timed out after " + context.getTimeoutMs() + "ms waiting for element '" +
                        scopedLocator.getTestObject().getName() + "' to become " + expected,
                context.getElapsedDurationMs(),
                expected,
                waitForVisible ? "not visible / missing" : "still visible",
                scopedLocator.getFramePath()
        );
    }

    @Override
    public String getDescription() {
        return (waitForVisible ? "WAIT_FOR_ELEMENT_VISIBLE" : "WAIT_FOR_ELEMENT_HIDDEN") +
                " [" + scopedLocator.getTestObject().getName() + "]";
    }
}
