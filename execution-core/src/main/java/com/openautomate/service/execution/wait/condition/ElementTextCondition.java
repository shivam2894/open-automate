package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.service.execution.wait.*;

import java.util.List;

/**
 * Condition evaluator for WAIT_FOR_TEXT.
 */
public class ElementTextCondition implements WaitCondition {

    private final ScopedLocator scopedLocator;
    private final String expectedText;
    private final String matchType; // "CONTAINS" (default) or "EQUALS"
    private final boolean caseSensitive;
    private final boolean trimWhitespace;

    public ElementTextCondition(ScopedLocator scopedLocator, String expectedText,
                                String matchType, boolean caseSensitive, boolean trimWhitespace) {
        this.scopedLocator = scopedLocator;
        this.expectedText = expectedText != null ? expectedText : "";
        this.matchType = "EQUALS".equalsIgnoreCase(matchType) ? "EQUALS" : "CONTAINS";
        this.caseSensitive = caseSensitive;
        this.trimWhitespace = trimWhitespace;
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

        String lastActualText = null;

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
                        String rawActual = locator.first().innerText();
                        lastActualText = rawActual;
                        if (rawActual != null && matches(rawActual)) {
                            return WaitResult.satisfied(
                                    context.getElapsedDurationMs(),
                                    "Element '" + scopedLocator.getTestObject().getName() +
                                            "' text matched expected (" + matchType + " '" + expectedText + "')",
                                    rawActual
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

        throw new WaitExecutionException(
                WaitFailureReason.WAIT_TIMEOUT,
                "Timed out after " + context.getTimeoutMs() + "ms waiting for element '" +
                        scopedLocator.getTestObject().getName() + "' text to " + matchType.toLowerCase() + " '" + expectedText + "'",
                context.getElapsedDurationMs(),
                expectedText,
                lastActualText != null ? lastActualText : "<none / element not found>",
                scopedLocator.getFramePath()
        );
    }

    private boolean matches(String actual) {
        String a = actual;
        String e = expectedText;
        if (trimWhitespace) {
            a = a.trim();
            e = e.trim();
        }
        if (!caseSensitive) {
            a = a.toLowerCase();
            e = e.toLowerCase();
        }
        if ("EQUALS".equals(matchType)) {
            return a.equals(e);
        } else {
            return a.contains(e);
        }
    }

    @Override
    public String getDescription() {
        return "WAIT_FOR_TEXT [" + scopedLocator.getTestObject().getName() + " -> " + matchType + " '" + expectedText + "']";
    }
}
