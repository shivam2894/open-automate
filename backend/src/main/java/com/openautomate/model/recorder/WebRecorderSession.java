package com.openautomate.model.recorder;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.model.TestObject;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * State and resources of an active or stopped Web Recorder session.
 */
public class WebRecorderSession {

    private final String sessionId;
    private final String projectId;
    private final String targetUrl;
    private volatile WebRecorderSessionStatus status;
    private volatile String currentUrl;
    private volatile String pageTitle;
    private final Instant createdAt;
    private volatile Instant lastActivityAt;
    private volatile Instant stoppedAt;
    private volatile String errorMessage;

    private final List<RecordedStep> steps = new CopyOnWriteArrayList<>();
    // Maps object ID to TestObject definition created in this session
    private final Map<String, TestObject> capturedObjects = new ConcurrentHashMap<>();
    // Maps element signature (e.g. tag:id, tag:testid, or tag:css) to objectId for reuse
    private final Map<String, String> elementSignatureToObjectId = new ConcurrentHashMap<>();

    // Track pending text input to coalesce multiple keystrokes on the same input
    private volatile RecordedStep pendingTextStep;
    private volatile String pendingTextFieldSignature;

    // Track last user interaction (e.g. click) to correlate interaction-caused navigation
    private volatile RecordedStep lastInteractionStep;
    private volatile long lastInteractionTimestamp;
    private volatile long lastRedirectTimestamp;
    private volatile boolean explicitNavigationInProgress;
    private volatile String pendingNavigationUrl;
    private volatile long pendingNavigationTimestamp;
    private final Set<Long> processedClientSequences = ConcurrentHashMap.newKeySet();
    private final Set<String> processedEventIds = ConcurrentHashMap.newKeySet();

    // Transient Playwright handles (not serialized to JSON)
    @JsonIgnore
    private Playwright playwright;
    @JsonIgnore
    private Browser browser;
    @JsonIgnore
    private BrowserContext context;
    @JsonIgnore
    private Page page;

    public WebRecorderSession(String sessionId, String projectId, String targetUrl) {
        this.sessionId = sessionId;
        this.projectId = projectId;
        this.targetUrl = targetUrl;
        this.currentUrl = targetUrl;
        this.status = WebRecorderSessionStatus.INITIALIZING;
        this.createdAt = Instant.now();
        this.lastActivityAt = Instant.now();
    }

    public void touch() {
        this.lastActivityAt = Instant.now();
    }

    public String getSessionId() {
        return sessionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public String getTargetUrl() {
        return targetUrl;
    }

    public WebRecorderSessionStatus getStatus() {
        return status;
    }

    public void setStatus(WebRecorderSessionStatus status) {
        this.status = status;
        touch();
        if (status == WebRecorderSessionStatus.STOPPED) {
            this.stoppedAt = Instant.now();
        }
    }

    public String getCurrentUrl() {
        return currentUrl;
    }

    public void setCurrentUrl(String currentUrl) {
        this.currentUrl = currentUrl;
        touch();
    }

    public String getPageTitle() {
        return pageTitle;
    }

    public void setPageTitle(String pageTitle) {
        this.pageTitle = pageTitle;
        touch();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getLastActivityAt() {
        return lastActivityAt;
    }

    public Instant getStoppedAt() {
        return stoppedAt;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public List<RecordedStep> getSteps() {
        return steps;
    }

    public Map<String, TestObject> getCapturedObjects() {
        return capturedObjects;
    }

    public Map<String, String> getElementSignatureToObjectId() {
        return elementSignatureToObjectId;
    }

    public RecordedStep getPendingTextStep() {
        return pendingTextStep;
    }

    public void setPendingTextStep(RecordedStep pendingTextStep) {
        this.pendingTextStep = pendingTextStep;
    }

    public String getPendingTextFieldSignature() {
        return pendingTextFieldSignature;
    }

    public void setPendingTextFieldSignature(String pendingTextFieldSignature) {
        this.pendingTextFieldSignature = pendingTextFieldSignature;
    }

    public RecordedStep getLastInteractionStep() {
        return lastInteractionStep;
    }

    public void setLastInteractionStep(RecordedStep lastInteractionStep) {
        this.lastInteractionStep = lastInteractionStep;
    }

    public long getLastInteractionTimestamp() {
        return lastInteractionTimestamp;
    }

    public void setLastInteractionTimestamp(long lastInteractionTimestamp) {
        this.lastInteractionTimestamp = lastInteractionTimestamp;
    }

    public long getLastRedirectTimestamp() {
        return lastRedirectTimestamp;
    }

    public void setLastRedirectTimestamp(long lastRedirectTimestamp) {
        this.lastRedirectTimestamp = lastRedirectTimestamp;
    }

    public boolean isExplicitNavigationInProgress() {
        return explicitNavigationInProgress;
    }

    public void setExplicitNavigationInProgress(boolean explicitNavigationInProgress) {
        this.explicitNavigationInProgress = explicitNavigationInProgress;
    }

    public String getPendingNavigationUrl() {
        return pendingNavigationUrl;
    }

    public void setPendingNavigationUrl(String pendingNavigationUrl) {
        this.pendingNavigationUrl = pendingNavigationUrl;
    }

    public long getPendingNavigationTimestamp() {
        return pendingNavigationTimestamp;
    }

    public void setPendingNavigationTimestamp(long pendingNavigationTimestamp) {
        this.pendingNavigationTimestamp = pendingNavigationTimestamp;
    }

    public Playwright getPlaywright() {
        return playwright;
    }

    public void setPlaywright(Playwright playwright) {
        this.playwright = playwright;
    }

    public Browser getBrowser() {
        return browser;
    }

    public void setBrowser(Browser browser) {
        this.browser = browser;
    }

    public BrowserContext getContext() {
        return context;
    }

    public void setContext(BrowserContext context) {
        this.context = context;
    }

    public Page getPage() {
        return page;
    }

    public void setPage(Page page) {
        this.page = page;
    }

    private final Object stateLock = new Object();

    public Object getStateLock() {
        return stateLock;
    }

    /**
     * Safely closes Playwright browser resources associated with this session.
     */
    public void closeResources() {
        try {
            if (page != null) {
                page.close();
            }
        } catch (Exception ignored) {}
        try {
            if (context != null) {
                context.close();
            }
        } catch (Exception ignored) {}
        try {
            if (browser != null) {
                browser.close();
            }
        } catch (Exception ignored) {}
        try {
            if (playwright != null) {
                playwright.close();
            }
        } catch (Exception ignored) {}
        page = null;
        context = null;
        browser = null;
        playwright = null;
    }

    public Set<Long> getProcessedClientSequences() {
        return processedClientSequences;
    }

    public Set<String> getProcessedEventIds() {
        return processedEventIds;
    }
}
