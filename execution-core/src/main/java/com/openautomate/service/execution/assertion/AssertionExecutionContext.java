package com.openautomate.service.execution.assertion;

import com.microsoft.playwright.Page;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.TestObjectResolver;

/**
 * Execution context carrying active browser page, session context,
 * and cancellation hooks for Phase 7 assertion evaluation.
 */
public class AssertionExecutionContext {

    private final BrowserSessionContext sessionContext;
    private final Page page;
    private final TestObjectResolver objectResolver;
    private final int timeoutMs;

    public AssertionExecutionContext(BrowserSessionContext sessionContext, Page page,
                                    TestObjectResolver objectResolver, int timeoutMs) {
        this.sessionContext = sessionContext;
        this.page = page;
        this.objectResolver = objectResolver;
        this.timeoutMs = timeoutMs;
    }

    public BrowserSessionContext getSessionContext() {
        return sessionContext;
    }

    public Page getPage() {
        return page;
    }

    public TestObjectResolver getObjectResolver() {
        return objectResolver;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public boolean isCancelled() {
        return sessionContext != null && sessionContext.isCancelled();
    }

    public void checkCancelled() {
        if (isCancelled()) {
            throw new AssertionCancellationException("Execution was cancelled by user or scheduler");
        }
        if (page != null && page.isClosed()) {
            throw new IllegalStateException("Target page is closed");
        }
    }
}
