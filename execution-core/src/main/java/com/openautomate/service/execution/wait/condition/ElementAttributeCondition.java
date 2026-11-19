package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.service.execution.wait.*;

import java.util.List;

/**
 * Condition evaluator for WAIT_FOR_ATTRIBUTE.
 */
public class ElementAttributeCondition implements WaitCondition {

    private final ScopedLocator scopedLocator;
    private final String attributeName;
    private final String expectedValue;
    private final String matchType; // "EQUALS" (default), "CONTAINS", "ABSENT"
    private final boolean caseSensitive;

    public ElementAttributeCondition(ScopedLocator scopedLocator, String attributeName,
                                     String expectedValue, String matchType, boolean caseSensitive) {
        this.scopedLocator = scopedLocator;
        this.attributeName = attributeName != null ? attributeName.trim() : "";
        this.expectedValue = expectedValue;
        this.matchType = matchType != null ? matchType.toUpperCase().trim() : "EQUALS";
        this.caseSensitive = caseSensitive;
    }

    @Override
    public WaitResult evaluate(WaitExecutionContext context) {
        if (attributeName.isEmpty()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                    "Action WAIT_FOR_ATTRIBUTE requires a non-empty 'attributeName' parameter",
                    context.getElapsedDurationMs(),
                    "non-empty attributeName",
                    "empty/null",
                    scopedLocator != null ? scopedLocator.getFramePath() : "root"
            );
        }

        if (scopedLocator == null) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                    "Action WAIT_FOR_ATTRIBUTE requires a target object",
                    context.getElapsedDurationMs(),
                    "valid scopedLocator",
                    "null",
                    "root"
            );
        }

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

        String lastActualValue = null;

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
                        String actual = locator.first().getAttribute(attributeName);
                        lastActualValue = actual;

                        if ("ABSENT".equals(matchType)) {
                            if (actual == null) {
                                return WaitResult.satisfied(
                                        context.getElapsedDurationMs(),
                                        "Attribute '" + attributeName + "' on element '" +
                                                scopedLocator.getTestObject().getName() + "' is absent",
                                        "null"
                                );
                            }
                        } else if ("CONTAINS".equals(matchType)) {
                            if (actual != null && expectedValue != null) {
                                String a = caseSensitive ? actual : actual.toLowerCase();
                                String e = caseSensitive ? expectedValue : expectedValue.toLowerCase();
                                if (a.contains(e)) {
                                    return WaitResult.satisfied(
                                            context.getElapsedDurationMs(),
                                            "Attribute '" + attributeName + "' contains '" + expectedValue + "'",
                                            actual
                                    );
                                }
                            }
                        } else {
                            // "EQUALS"
                            if (expectedValue != null) {
                                if (actual != null) {
                                    boolean eq = caseSensitive ? actual.equals(expectedValue) : actual.equalsIgnoreCase(expectedValue);
                                    if (eq) {
                                        return WaitResult.satisfied(
                                                context.getElapsedDurationMs(),
                                                "Attribute '" + attributeName + "' equals '" + expectedValue + "'",
                                                actual
                                        );
                                    }
                                }
                            } else {
                                // If expectedValue is null, any presence of the attribute satisfies
                                if (actual != null) {
                                    return WaitResult.satisfied(
                                            context.getElapsedDurationMs(),
                                            "Attribute '" + attributeName + "' is present on element",
                                            actual
                                    );
                                }
                            }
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

        String expectedDesc = "ABSENT".equals(matchType)
                ? "attribute absent"
                : (expectedValue != null ? matchType.toLowerCase() + " '" + expectedValue + "'" : "attribute present");

        throw new WaitExecutionException(
                WaitFailureReason.WAIT_TIMEOUT,
                "Timed out after " + context.getTimeoutMs() + "ms waiting for attribute '" +
                        attributeName + "' on element '" + scopedLocator.getTestObject().getName() + "' (" + expectedDesc + ")",
                context.getElapsedDurationMs(),
                expectedDesc,
                lastActualValue != null ? "attribute='" + lastActualValue + "'" : "<attribute missing or element not found>",
                scopedLocator.getFramePath()
        );
    }

    @Override
    public String getDescription() {
        return "WAIT_FOR_ATTRIBUTE [" + scopedLocator.getTestObject().getName() + " -> " + attributeName + "=" + expectedValue + "]";
    }
}
