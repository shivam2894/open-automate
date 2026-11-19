package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.service.execution.wait.*;

import java.util.List;

/**
 * Condition evaluator for WAIT_FOR_ELEMENT_PRESENT and WAIT_FOR_ELEMENT_ABSENT.
 * Evaluates DOM attachment/detachment according to matching-set rules.
 */
public class ElementPresenceCondition implements WaitCondition {

    private final ScopedLocator scopedLocator;
    private final boolean waitForPresent; // true for PRESENT, false for ABSENT

    public ElementPresenceCondition(ScopedLocator scopedLocator, boolean waitForPresent) {
        this.scopedLocator = scopedLocator;
        this.waitForPresent = waitForPresent;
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

                    if (waitForPresent) {
                        // PRESENT: 0 -> wait, 1 -> success, >1 -> ambiguous
                        if (count == 1) {
                            return WaitResult.satisfied(
                                    context.getElapsedDurationMs(),
                                    "Element '" + scopedLocator.getTestObject().getName() + "' is present in DOM",
                                    "present"
                            );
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
                        // ABSENT: 0 -> success, >=1 -> wait
                        if (count == 0) {
                            return WaitResult.satisfied(
                                    context.getElapsedDurationMs(),
                                    "Element '" + scopedLocator.getTestObject().getName() + "' is absent from DOM (count == 0)",
                                    "absent"
                            );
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

        String expected = waitForPresent ? "present in DOM (count == 1)" : "absent from DOM (count == 0)";
        throw new WaitExecutionException(
                WaitFailureReason.WAIT_TIMEOUT,
                "Timed out after " + context.getTimeoutMs() + "ms waiting for element '" +
                        scopedLocator.getTestObject().getName() + "' to become " + expected,
                context.getElapsedDurationMs(),
                expected,
                waitForPresent ? "0 elements found" : "element still present",
                scopedLocator.getFramePath()
        );
    }

    @Override
    public String getDescription() {
        return (waitForPresent ? "WAIT_FOR_ELEMENT_PRESENT" : "WAIT_FOR_ELEMENT_ABSENT") +
                " [" + scopedLocator.getTestObject().getName() + "]";
    }
}
