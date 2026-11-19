package com.openautomate.service.execution.wait;

import com.microsoft.playwright.Page;
import com.openautomate.service.execution.BrowserSessionContext;

/**
 * Execution context carrying monotonic deadlines, cancellation hooks,
 * and page/frame state for a Phase 6 wait condition evaluation.
 */
public class WaitExecutionContext {

    private final BrowserSessionContext sessionContext;
    private final Page page;
    private final long startNano;
    private final long deadlineNano;
    private final int timeoutMs;
    private final String targetObjectName;
    private final String framePath;

    public WaitExecutionContext(BrowserSessionContext sessionContext, Page page, int timeoutMs,
                                String targetObjectName, String framePath) {
        this(sessionContext, page, timeoutMs, targetObjectName, framePath, 0L);
    }

    public WaitExecutionContext(BrowserSessionContext sessionContext, Page page, int timeoutMs,
                                String targetObjectName, String framePath, long testCaseDeadlineNano) {
        this.sessionContext = sessionContext;
        this.page = page;
        this.startNano = System.nanoTime();
        long stepDeadline = this.startNano + ((long) timeoutMs * 1_000_000L);
        // Clamp to test-case deadline if valid
        if (testCaseDeadlineNano > 0 && testCaseDeadlineNano < stepDeadline) {
            this.deadlineNano = testCaseDeadlineNano;
        } else {
            this.deadlineNano = stepDeadline;
        }
        this.timeoutMs = timeoutMs;
        this.targetObjectName = targetObjectName;
        this.framePath = framePath != null ? framePath : "root";
    }

    public BrowserSessionContext getSessionContext() {
        return sessionContext;
    }

    public Page getPage() {
        return page;
    }

    public long getStartNano() {
        return startNano;
    }

    public long getDeadlineNano() {
        return deadlineNano;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public String getTargetObjectName() {
        return targetObjectName;
    }

    public String getFramePath() {
        return framePath;
    }

    public long getRemainingNano() {
        return Math.max(0L, deadlineNano - System.nanoTime());
    }

    public int getRemainingTimeoutMs() {
        long remainingMs = getRemainingNano() / 1_000_000L;
        return (int) Math.min((long) Integer.MAX_VALUE, Math.max(0L, remainingMs));
    }

    public long getElapsedDurationMs() {
        return (System.nanoTime() - startNano) / 1_000_000L;
    }

    public boolean isDeadlineExhausted() {
        return System.nanoTime() >= deadlineNano;
    }

    public void checkCancelled() {
        if (sessionContext != null && sessionContext.isCancelled()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_EXECUTION_CANCELLED,
                    "Execution was cancelled by user or scheduler",
                    getElapsedDurationMs(),
                    null,
                    "CANCELLED",
                    framePath
            );
        }
        if (page != null && page.isClosed()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_PAGE_CLOSED,
                    "Target page was closed during wait evaluation",
                    getElapsedDurationMs(),
                    "page open",
                    "page closed",
                    framePath
            );
        }
    }

    public void pollPause(long intervalMs) {
        checkCancelled();
        long remainingMs = getRemainingTimeoutMs();
        if (remainingMs <= 0) {
            return;
        }
        long sleepTime = Math.min(intervalMs, remainingMs);
        if (sleepTime <= 0) {
            return;
        }
        try {
            Thread.sleep(sleepTime);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_EXECUTION_CANCELLED,
                    "Wait thread interrupted during poll interval",
                    getElapsedDurationMs(),
                    null,
                    "INTERRUPTED",
                    framePath,
                    ie
            );
        }
        checkCancelled();
    }
}
