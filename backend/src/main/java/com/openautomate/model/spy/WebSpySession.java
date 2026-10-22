package com.openautomate.model.spy;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Encapsulates an active, isolated Web Spy inspection session and its underlying
 * Playwright browser resources.
 */
public class WebSpySession implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(WebSpySession.class);

    private final String sessionId;
    private final String projectId;
    private WebSpySessionStatus status;
    private String currentUrl;
    private String pageTitle;
    private boolean inspectModeActive;

    private InspectedElementMetadata selectedElement;
    private List<LocatorCandidate> locatorCandidates = new ArrayList<>();

    private Playwright playwright;
    private Browser browser;
    private BrowserContext context;
    private Page page;

    private String errorMessage;
    private final Instant createdAt;
    private Instant lastActivityAt;

    public WebSpySession(String sessionId, String projectId, String initialUrl) {
        this.sessionId = sessionId;
        this.projectId = projectId;
        this.currentUrl = initialUrl;
        this.status = WebSpySessionStatus.STARTING;
        this.inspectModeActive = true;
        this.createdAt = Instant.now();
        this.lastActivityAt = Instant.now();
    }

    public synchronized void updateActivity() {
        this.lastActivityAt = Instant.now();
    }

    public synchronized void setSelectedElement(InspectedElementMetadata element, List<LocatorCandidate> candidates) {
        this.selectedElement = element;
        this.locatorCandidates = candidates != null ? new ArrayList<>(candidates) : new ArrayList<>();
        this.status = WebSpySessionStatus.ELEMENT_SELECTED;
        updateActivity();
    }

    @Override
    public synchronized void close() {
        this.status = WebSpySessionStatus.CLOSED;
        if (page != null) {
            try {
                page.close();
            } catch (Exception e) {
                log.debug("Error closing spy page: {}", e.getMessage());
            }
            page = null;
        }

        if (context != null) {
            try {
                context.close();
            } catch (Exception e) {
                log.debug("Error closing spy context: {}", e.getMessage());
            }
            context = null;
        }

        if (browser != null) {
            try {
                browser.close();
            } catch (Exception e) {
                log.debug("Error closing spy browser: {}", e.getMessage());
            }
            browser = null;
        }

        if (playwright != null) {
            try {
                playwright.close();
            } catch (Exception e) {
                log.debug("Error closing spy playwright instance: {}", e.getMessage());
            }
            playwright = null;
        }
        log.info("Closed WebSpy session: {}", sessionId);
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public synchronized WebSpySessionStatus getStatus() {
        return status;
    }

    public synchronized void setStatus(WebSpySessionStatus status) {
        this.status = status;
    }

    public synchronized String getCurrentUrl() {
        return currentUrl;
    }

    public synchronized void setCurrentUrl(String currentUrl) {
        this.currentUrl = currentUrl;
    }

    public synchronized String getPageTitle() {
        return pageTitle;
    }

    public synchronized void setPageTitle(String pageTitle) {
        this.pageTitle = pageTitle;
    }

    public synchronized boolean isInspectModeActive() {
        return inspectModeActive;
    }

    public synchronized void setInspectModeActive(boolean inspectModeActive) {
        this.inspectModeActive = inspectModeActive;
    }

    public synchronized InspectedElementMetadata getSelectedElement() {
        return selectedElement;
    }

    public synchronized List<LocatorCandidate> getLocatorCandidates() {
        return new ArrayList<>(locatorCandidates);
    }

    public synchronized void setLocatorCandidates(List<LocatorCandidate> locatorCandidates) {
        this.locatorCandidates = locatorCandidates != null ? new ArrayList<>(locatorCandidates) : new ArrayList<>();
    }

    public synchronized Playwright getPlaywright() {
        return playwright;
    }

    public synchronized void setPlaywright(Playwright playwright) {
        this.playwright = playwright;
    }

    public synchronized Browser getBrowser() {
        return browser;
    }

    public synchronized void setBrowser(Browser browser) {
        this.browser = browser;
    }

    public synchronized BrowserContext getContext() {
        return context;
    }

    public synchronized void setContext(BrowserContext context) {
        this.context = context;
    }

    public synchronized Page getPage() {
        return page;
    }

    public synchronized void setPage(Page page) {
        this.page = page;
    }

    public synchronized String getErrorMessage() {
        return errorMessage;
    }

    public synchronized void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public synchronized Instant getLastActivityAt() {
        return lastActivityAt;
    }
}
