package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Encapsulates a shared Playwright browser instance, context, and page
 * for sequential test case execution within a test suite running in SHARED_SESSION mode.
 * <p>
 * Ensures thread-safe idempotent closure of browser resources when the suite completes,
 * fails, or encounters an unhandled exception.
 */
public class SharedBrowserSession implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(SharedBrowserSession.class);

    private final String sessionId;
    private final Playwright playwright;
    private final Browser browser;
    private final BrowserContext context;
    private final Page page;
    private final Instant createdAt;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public SharedBrowserSession(String sessionId, Playwright playwright, Browser browser, BrowserContext context, Page page) {
        this.sessionId = sessionId;
        this.playwright = playwright;
        this.browser = browser;
        this.context = context;
        this.page = page;
        this.createdAt = Instant.now();
    }

    public String getSessionId() {
        return sessionId;
    }

    public Playwright getPlaywright() {
        return playwright;
    }

    public Browser getBrowser() {
        return browser;
    }

    public BrowserContext getContext() {
        return context;
    }

    public Page getPage() {
        return page;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            log.info("Closing shared browser session '{}'...", sessionId);
            if (page != null) {
                try {
                    page.close();
                } catch (Exception e) {
                    log.debug("Error closing page in shared session {}: {}", sessionId, e.getMessage());
                }
            }
            if (context != null) {
                try {
                    context.close();
                } catch (Exception e) {
                    log.debug("Error closing context in shared session {}: {}", sessionId, e.getMessage());
                }
            }
            if (browser != null) {
                try {
                    browser.close();
                } catch (Exception e) {
                    log.debug("Error closing browser in shared session {}: {}", sessionId, e.getMessage());
                }
            }
            if (playwright != null) {
                try {
                    playwright.close();
                } catch (Exception e) {
                    log.debug("Error closing playwright in shared session {}: {}", sessionId, e.getMessage());
                }
            }
            log.info("Shared browser session '{}' closed successfully.", sessionId);
        }
    }
}
