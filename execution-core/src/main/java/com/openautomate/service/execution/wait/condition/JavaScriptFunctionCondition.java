package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.TimeoutError;
import com.openautomate.service.execution.wait.*;

/**
 * Condition evaluator for WAIT_FOR_FUNCTION.
 * Evaluates a safe JavaScript boolean predicate strictly within the page context.
 */
public class JavaScriptFunctionCondition implements WaitCondition {

    private static final int MAX_PREDICATE_LENGTH = 2048;

    private final String predicate;
    private final int pollingIntervalMs;

    public JavaScriptFunctionCondition(String predicate, int pollingIntervalMs) {
        this.predicate = predicate != null ? predicate.trim() : "";
        this.pollingIntervalMs = Math.max(25, Math.min(2000, pollingIntervalMs > 0 ? pollingIntervalMs : 100));
    }

    @Override
    public WaitResult evaluate(WaitExecutionContext context) {
        if (predicate.isEmpty()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                    "Action WAIT_FOR_FUNCTION requires a non-empty 'predicate' parameter",
                    context.getElapsedDurationMs(),
                    "non-empty predicate",
                    "empty/null",
                    "root"
            );
        }

        if (predicate.length() > MAX_PREDICATE_LENGTH) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                    "JavaScript predicate length (" + predicate.length() +
                            ") exceeds maximum permitted limit (" + MAX_PREDICATE_LENGTH + ")",
                    context.getElapsedDurationMs(),
                    "length <= " + MAX_PREDICATE_LENGTH,
                    "length=" + predicate.length(),
                    "root"
            );
        }

        Page page = context.getPage();
        if (page == null || page.isClosed()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_PAGE_CLOSED,
                    "Target page is closed or null",
                    context.getElapsedDurationMs(),
                    "page open",
                    "page closed",
                    "root"
            );
        }

        context.checkCancelled();
        int remainingMs = context.getRemainingTimeoutMs();
        if (remainingMs <= 0) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_TIMEOUT,
                    "Timeout budget exhausted before evaluating function predicate",
                    context.getElapsedDurationMs(),
                    "truthy",
                    "timeout",
                    "root"
            );
        }

        try {
            page.waitForFunction(
                    predicate,
                    null,
                    new Page.WaitForFunctionOptions()
                            .setTimeout(remainingMs)
                            .setPollingInterval(pollingIntervalMs)
            );
            return WaitResult.satisfied(
                    context.getElapsedDurationMs(),
                    "JavaScript function predicate evaluated to truthy",
                    "true"
            );
        } catch (TimeoutError te) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_TIMEOUT,
                    "Timed out after " + context.getTimeoutMs() + "ms waiting for JavaScript function predicate to return truthy",
                    context.getElapsedDurationMs(),
                    "truthy",
                    "falsy / timeout",
                    "root",
                    te
            );
        } catch (PlaywrightException pe) {
            String msg = pe.getMessage() != null ? pe.getMessage() : "";
            String lower = msg.toLowerCase();
            if (lower.contains("target page, context or browser has been closed")) {
                throw new WaitExecutionException(
                        WaitFailureReason.WAIT_PAGE_CLOSED,
                        "Page or browser closed while evaluating JavaScript predicate",
                        context.getElapsedDurationMs(),
                        "page open",
                        "page closed",
                        "root",
                        pe
                );
            }
            if (lower.contains("navigation") || lower.contains("execution context was destroyed")) {
                throw new WaitExecutionException(
                        WaitFailureReason.WAIT_NAVIGATION_INTERRUPTED,
                        "Page navigation interrupted JavaScript function evaluation: " + msg,
                        context.getElapsedDurationMs(),
                        "stable context",
                        "context destroyed / navigated",
                        "root",
                        pe
                );
            }
            // Syntax or evaluation error
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                    "JavaScript predicate syntax error or unhandled exception: " + msg,
                    context.getElapsedDurationMs(),
                    "valid JS expression",
                    msg,
                    "root",
                    pe
            );
        }
    }

    @Override
    public String getDescription() {
        return "WAIT_FOR_FUNCTION [" + (predicate.length() > 60 ? predicate.substring(0, 57) + "..." : predicate) + "]";
    }
}
