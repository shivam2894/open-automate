package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.options.BoundingBox;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.service.execution.wait.*;

import java.util.List;

/**
 * Condition evaluator for WAIT_FOR_ELEMENT_STABLE.
 * Evaluates geometry stability (bounding box coordinates) across a configured time window.
 */
public class ElementStabilityCondition implements WaitCondition {

    private final ScopedLocator scopedLocator;
    private final int stabilityWindowMs;

    public ElementStabilityCondition(ScopedLocator scopedLocator, int stabilityWindowMs) {
        this.scopedLocator = scopedLocator;
        this.stabilityWindowMs = Math.max(50, Math.min(1000, stabilityWindowMs > 0 ? stabilityWindowMs : 200));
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
                        BoundingBox sample1 = locator.first().boundingBox();
                        if (sample1 == null || sample1.width <= 0 || sample1.height <= 0) {
                            // Element not yet rendered or zero dimensions
                            continue;
                        }

                        // Wait the stability window
                        context.pollPause(stabilityWindowMs);
                        context.checkCancelled();

                        if (locator.count() != 1) {
                            continue;
                        }

                        BoundingBox sample2 = locator.first().boundingBox();
                        if (sample2 != null && isGeometryEqual(sample1, sample2)) {
                            return WaitResult.satisfied(
                                    context.getElapsedDurationMs(),
                                    "Element '" + scopedLocator.getTestObject().getName() +
                                            "' is geometrically stable (window=" + stabilityWindowMs + "ms, bbox=[" +
                                            sample2.x + "," + sample2.y + "," + sample2.width + "x" + sample2.height + "])",
                                    sample2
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
                        scopedLocator.getTestObject().getName() + "' to become geometrically stable",
                context.getElapsedDurationMs(),
                "geometry unchanged for " + stabilityWindowMs + "ms",
                "geometry moving or unrendered",
                scopedLocator.getFramePath()
        );
    }

    private boolean isGeometryEqual(BoundingBox b1, BoundingBox b2) {
        double delta = 0.5; // Half-pixel threshold for subpixel anti-aliasing tolerance
        return Math.abs(b1.x - b2.x) <= delta
                && Math.abs(b1.y - b2.y) <= delta
                && Math.abs(b1.width - b2.width) <= delta
                && Math.abs(b1.height - b2.height) <= delta;
    }

    @Override
    public String getDescription() {
        return "WAIT_FOR_ELEMENT_STABLE [" + scopedLocator.getTestObject().getName() + "]";
    }
}
