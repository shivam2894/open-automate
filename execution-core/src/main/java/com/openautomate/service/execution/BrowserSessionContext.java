package com.openautomate.service.execution;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.openautomate.model.execution.DownloadArtifact;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Execution-scoped session context encapsulating Playwright browser context, multi-tab lifecycle,
 * dialog policy management, and download artifact capturing.
 * Single source of truth for step execution targeting and event coordination.
 */
public class BrowserSessionContext implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(BrowserSessionContext.class);

    private final BrowserContext browserContext;
    private final BrowserTabManager tabManager;
    private final BrowserDialogManager dialogManager;
    private final BrowserFrameManager frameManager;
    private final DownloadArtifactSink downloadSink;
    private final Path artifactBaseDir;
    private final String executionId;
    private final List<DownloadArtifact> recordedDownloads = new CopyOnWriteArrayList<>();
    private final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean(false);
    private final java.util.concurrent.atomic.AtomicLong testCaseDeadlineNano = new java.util.concurrent.atomic.AtomicLong(0L);

    public BrowserSessionContext(BrowserContext browserContext, Page initialPage, Path artifactBaseDir, String executionId) {
        this.browserContext = browserContext;
        this.executionId = executionId != null ? executionId : UUID.randomUUID().toString();
        this.artifactBaseDir = resolveArtifactBaseDir(artifactBaseDir);
        this.tabManager = new BrowserTabManager(browserContext, initialPage);
        this.dialogManager = new BrowserDialogManager();
        this.frameManager = new BrowserFrameManager();
        this.downloadSink = new DownloadArtifactSink(this.artifactBaseDir);

        if (initialPage != null) {
            this.dialogManager.attachToPage(initialPage, "main");
            this.frameManager.registerPage(initialPage, "main", this.tabManager.getPageGeneration("main"));
        }

        // Bind dialog and frame listeners to dynamically opened tabs and popups
        this.tabManager.addPageCreatedListener(page -> {
            String pageId = tabManager.findIdForPage(page);
            long gen = tabManager.getPageGeneration(pageId);
            this.dialogManager.attachToPage(page, pageId);
            this.frameManager.registerPage(page, pageId, gen);
        });

        // Fail pending expectations and unregister frame manager if target page closes
        this.tabManager.addPageClosedListener((page, pageId) -> {
            this.dialogManager.onPageClosed(pageId);
            this.frameManager.unregisterPage(pageId);
        });
    }

    public BrowserSessionContext(BrowserContext browserContext, Page initialPage, Path artifactBaseDir) {
        this(browserContext, initialPage, artifactBaseDir, null);
    }

    public BrowserSessionContext(BrowserContext browserContext, Page initialPage) {
        this(browserContext, initialPage, null, null);
    }

    public BrowserSessionContext(Page initialPage) {
        this(initialPage != null ? initialPage.context() : null, initialPage, null, null);
    }

    private static Path resolveArtifactBaseDir(Path artifactBaseDir) {
        if (artifactBaseDir != null) {
            try {
                Files.createDirectories(artifactBaseDir);
                return artifactBaseDir.toAbsolutePath().normalize();
            } catch (IOException e) {
                log.warn("Could not create artifactBaseDir {}: {}", artifactBaseDir, e.getMessage());
                return artifactBaseDir;
            }
        }
        try {
            return Files.createTempDirectory("openautomate_session_artifacts_").toAbsolutePath().normalize();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create temporary session artifact directory", e);
        }
    }

    public BrowserContext getBrowserContext() {
        return browserContext;
    }

    public BrowserTabManager getTabManager() {
        return tabManager;
    }

    public BrowserDialogManager getDialogManager() {
        return dialogManager;
    }

    public BrowserFrameManager getFrameManager() {
        return frameManager;
    }

    public DownloadArtifactSink getDownloadSink() {
        return downloadSink;
    }

    public Path getArtifactBaseDir() {
        return artifactBaseDir;
    }

    public String getExecutionId() {
        return executionId;
    }

    public Page getActivePage() {
        return tabManager.getActivePage();
    }

    public String getActivePageId() {
        return tabManager.getActivePageId();
    }

    public List<DownloadArtifact> getRecordedDownloads() {
        return Collections.unmodifiableList(recordedDownloads);
    }

    public void recordDownload(DownloadArtifact artifact) {
        if (artifact != null) {
            recordedDownloads.add(artifact);
        }
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public void setCancelled(boolean val) {
        cancelled.set(val);
    }

    public long getTestCaseDeadlineNano() {
        return testCaseDeadlineNano.get();
    }

    public void setTestCaseDeadlineNano(long deadline) {
        testCaseDeadlineNano.set(deadline);
    }

    @Override
    public void close() {
        try {
            dialogManager.disarmExpectation();
        } catch (Exception ex) {
            log.warn("Error disarming dialog expectation on session close: {}", ex.getMessage());
        }
        try {
            frameManager.clearAll();
        } catch (Exception ex) {
            log.warn("Error clearing frame manager on session close: {}", ex.getMessage());
        }
    }
}
