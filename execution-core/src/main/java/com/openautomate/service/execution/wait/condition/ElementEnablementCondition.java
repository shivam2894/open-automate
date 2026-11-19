package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.service.execution.wait.*;

import java.util.List;

/**
 * Condition evaluator for WAIT_FOR_ELEMENT_ENABLED and WAIT_FOR_ELEMENT_DISABLED.
 */
public class ElementEnablementCondition implements WaitCondition {

    private final ScopedLocator scopedLocator;
    private final boolean waitForEnabled; // true for ENABLED, false for DISABLED

    public ElementEnablementCondition(ScopedLocator scopedLocator, boolean waitForEnabled) {
        this.scopedLocator = scopedLocator;
        this.waitForEnabled = waitForEnabled;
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
                for (TestObjectLocator locDef : locators) {
                    Locator locator = scopedLocator.getLocator(locDef);
                    if (locator == null) {
                        continue;
                    }

                    int count = locator.count();
                    if (count == 1) {
                        boolean isDisabledAttr = locator.first().isDisabled();
                        String ariaDisabled = null;
                        try {
                            ariaDisabled = locator.first().getAttribute("aria-disabled");
                        } catch (Exception ignored) {}
                        boolean isAriaDisabled = "true".equalsIgnoreCase(ariaDisabled);

                        boolean effectiveDisabled = isDisabledAttr || isAriaDisabled;
                        boolean effectiveEnabled = !effectiveDisabled && locator.first().isEnabled();

                        if (waitForEnabled && effectiveEnabled) {
                            return WaitResult.satisfied(
                                    context.getElapsedDurationMs(),
                                    "Element '" + scopedLocator.getTestObject().getName() + "' is enabled",
                                    "enabled"
                            );
                        } else if (!waitForEnabled && effectiveDisabled) {
                            return WaitResult.satisfied(
                                    context.getElapsedDurationMs(),
                                    "Element '" + scopedLocator.getTestObject().getName() + "' is disabled",
                                    "disabled"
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

        String expected = waitForEnabled ? "enabled" : "disabled";
        throw new WaitExecutionException(
                WaitFailureReason.WAIT_TIMEOUT,
                "Timed out after " + context.getTimeoutMs() + "ms waiting for element '" +
                        scopedLocator.getTestObject().getName() + "' to become " + expected,
                context.getElapsedDurationMs(),
                expected,
                waitForEnabled ? "disabled or missing" : "enabled or missing",
                scopedLocator.getFramePath()
        );
    }

    @Override
    public String getDescription() {
        return (waitForEnabled ? "WAIT_FOR_ELEMENT_ENABLED" : "WAIT_FOR_ELEMENT_DISABLED") +
                " [" + scopedLocator.getTestObject().getName() + "]";
    }
}
