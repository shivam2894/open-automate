package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.LoadState;
import com.openautomate.service.execution.wait.*;

/**
 * Condition evaluator for WAIT_FOR_PAGE_READINESS.
 * Awaits browser lifecycle load states (DOMCONTENTLOADED, LOAD, or bounded NETWORKIDLE).
 */
public class PageReadinessCondition implements WaitCondition {

    private final String stateName;
    private final LoadState loadState;

    public PageReadinessCondition(String state) {
        String s = state != null ? state.toUpperCase().trim() : "DOMCONTENTLOADED";
        this.stateName = s;
        this.loadState = switch (s) {
            case "LOAD" -> LoadState.LOAD;
            case "NETWORKIDLE" -> LoadState.NETWORKIDLE;
            default -> LoadState.DOMCONTENTLOADED;
        };
    }

    @Override
    public WaitResult evaluate(WaitExecutionContext context) {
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
                    "Timeout budget exhausted before awaiting page readiness",
                    context.getElapsedDurationMs(),
                    stateName,
                    "timeout",
                    "root"
            );
        }

        try {
            page.waitForLoadState(loadState, new Page.WaitForLoadStateOptions().setTimeout(remainingMs));
            return WaitResult.satisfied(
                    context.getElapsedDurationMs(),
                    "Page reached lifecycle readiness state: " + stateName,
                    stateName
            );
        } catch (TimeoutError te) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_TIMEOUT,
                    "Timed out after " + context.getTimeoutMs() + "ms waiting for page readiness state: " + stateName,
                    context.getElapsedDurationMs(),
                    stateName,
                    "not reached",
                    "root",
                    te
            );
        } catch (PlaywrightException pe) {
            String msg = pe.getMessage() != null ? pe.getMessage().toLowerCase() : "";
            if (msg.contains("target page, context or browser has been closed")) {
                throw new WaitExecutionException(
                        WaitFailureReason.WAIT_PAGE_CLOSED,
                        "Page or browser closed while awaiting readiness state",
                        context.getElapsedDurationMs(),
                        "page open",
                        "page closed",
                        "root",
                        pe
                );
            }
            throw pe;
        }
    }

    @Override
    public String getDescription() {
        return "WAIT_FOR_PAGE_READINESS [" + stateName + "]";
    }
}
