package com.openautomate.service.execution;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.TimeoutError;
import com.openautomate.service.execution.LocatorResolutionException.Category;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Normative classifier mapping Playwright Java 1.49.0 runtime exceptions and lifecycle states
 * into OpenAutomate Platform Error Registry categories.
 */
public final class PlaywrightErrorClassifier {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightErrorClassifier.class);

    private PlaywrightErrorClassifier() {
    }

    public static Category classify(Exception ex, Page page, boolean inFlight) {
        if (page != null) {
            try {
                if (page.isClosed()) {
                    return Category.PAGE_CLOSED;
                }
            } catch (Exception ignored) {
                return Category.PAGE_CLOSED;
            }
        }

        if (ex instanceof LocatorResolutionException lre) {
            return lre.getCategory();
        }

        if (ex instanceof TimeoutError) {
            return inFlight ? Category.EXECUTION_ERROR : Category.LOCATOR_TIMEOUT;
        }

        if (ex instanceof PlaywrightException pe) {
            String msg = pe.getMessage() != null ? pe.getMessage() : "";

            // Version-pinned driver heuristics for Playwright 1.49.0
            if (msg.contains("strict mode violation") || msg.contains("resolved to ") || msg.contains("matches ")) {
                return Category.AMBIGUOUS_ELEMENT;
            }

            if (msg.contains("Target page, context or browser has been closed") ||
                    msg.contains("Target closed") ||
                    msg.contains("page has been closed")) {
                return Category.PAGE_CLOSED;
            }

            if (msg.contains("Frame was detached") ||
                    msg.contains("Target frame, context or browser has been closed") ||
                    msg.contains("frame has been detached") ||
                    msg.contains("navigating frame was detached")) {
                return inFlight ? Category.ACTION_INTERRUPTED_NAVIGATION : Category.FRAME_DETACHED;
            }

            if (msg.contains("Element is not attached to the DOM") || msg.contains("detached from document")) {
                return Category.ELEMENT_DETACHED;
            }

            if (inFlight && (msg.contains("navigation") || msg.contains("navigated"))) {
                return Category.ACTION_INTERRUPTED_NAVIGATION;
            }
        }

        // Default unclassified error
        return Category.EXECUTION_ERROR;
    }
}
