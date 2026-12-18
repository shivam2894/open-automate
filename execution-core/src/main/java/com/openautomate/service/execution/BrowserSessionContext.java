package com.openautomate.service.execution;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.openautomate.model.execution.DownloadArtifact;
import com.openautomate.model.execution.VideoArtifact;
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
 * Execution-scoped session context encapsulating Playwright browser context,
 * multi-tab lifecycle,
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
    private final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean(
            false);
    private final java.util.concurrent.atomic.AtomicLong testCaseDeadlineNano = new java.util.concurrent.atomic.AtomicLong(
            0L);
    private final ManagedRouteRegistry routeRegistry = new ManagedRouteRegistry();
    private final java.util.Map<String, String> iterationVariables = new java.util.concurrent.ConcurrentHashMap<>();
    private final ConsoleMessageCollector consoleMessageCollector = new ConsoleMessageCollector();
    private final BrowserVideoManager videoManager;

    public BrowserSessionContext(BrowserContext browserContext, Page initialPage, Path artifactBaseDir,
            String executionId, boolean recordVideo) {
        this.browserContext = browserContext;
        this.executionId = executionId != null ? executionId : UUID.randomUUID().toString();
        this.artifactBaseDir = resolveArtifactBaseDir(artifactBaseDir);
        this.tabManager = new BrowserTabManager(browserContext, initialPage);
        this.dialogManager = new BrowserDialogManager();
        this.frameManager = new BrowserFrameManager();
        this.downloadSink = new DownloadArtifactSink(this.artifactBaseDir);
        this.videoManager = new BrowserVideoManager(browserContext, this.artifactBaseDir, recordVideo);

        if (browserContext != null) {
            this.consoleMessageCollector.attachToContext(browserContext);
        }

        if (initialPage != null) {
            this.dialogManager.attachToPage(initialPage, "main");
            this.frameManager.registerPage(initialPage, "main", this.tabManager.getPageGeneration("main"));
            if (browserContext == null) {
                this.consoleMessageCollector.attachToPage(initialPage);
            }
            if (recordVideo) {
                this.videoManager.registerInitialPage(initialPage);
            }
        }

        // Bind dialog, frame, and console telemetry listeners to dynamically opened
        // tabs and popups
        this.tabManager.addPageCreatedListener(page -> {
            String pageId = tabManager.findIdForPage(page);
            long gen = tabManager.getPageGeneration(pageId);
            this.dialogManager.attachToPage(page, pageId);
            this.frameManager.registerPage(page, pageId, gen);
            if (browserContext == null) {
                this.consoleMessageCollector.attachToPage(page);
            }
            if (recordVideo) {
                this.videoManager.registerPopupPage(page, pageId);
            }
        });

        // Fail pending expectations and unregister frame manager if target page closes
        this.tabManager.addPageClosedListener((page, pageId) -> {
            this.dialogManager.onPageClosed(pageId);
            this.frameManager.unregisterPage(pageId);
            if (browserContext == null) {
                this.consoleMessageCollector.detachFromPage(page);
            }
        });
    }

    public BrowserSessionContext(BrowserContext browserContext, Page initialPage, Path artifactBaseDir,
            String executionId) {
        this(browserContext, initialPage, artifactBaseDir, executionId,
                initialPage != null && initialPage.video() != null);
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

    public ManagedRouteRegistry getRouteRegistry() {
        return routeRegistry;
    }

    public java.util.Map<String, String> getIterationVariables() {
        return Collections.unmodifiableMap(iterationVariables);
    }

    public void setIterationVariables(java.util.Map<String, String> variables) {
        this.iterationVariables.clear();
        if (variables != null) {
            this.iterationVariables.putAll(variables);
        }
    }

    public ConsoleMessageCollector getConsoleMessageCollector() {
        return consoleMessageCollector;
    }

    public BrowserVideoManager getVideoManager() {
        return videoManager;
    }

    public boolean isRecordVideo() {
        return videoManager != null && videoManager.isRecordVideo();
    }

    public List<VideoArtifact> finalizeVideos(Path directory) throws IOException {
        if (videoManager != null) {
            return videoManager.finalizeVideos(directory, executionId);
        }
        return Collections.emptyList();
    }

    public Path saveConsoleLogArtifact(Path directory) throws IOException {
        Path targetDir = directory != null ? directory : this.artifactBaseDir;
        Files.createDirectories(targetDir);
        Path targetFile = targetDir.resolve("console-logs.json");
        this.consoleMessageCollector.writeToFile(targetFile);
        return targetFile;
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
        try {
            routeRegistry.clearRegistryOnly();
        } catch (Exception ex) {
            log.warn("Error clearing route registry on session close: {}", ex.getMessage());
        }
        try {
            consoleMessageCollector.detachAll();
        } catch (Exception ex) {
            log.warn("Error detaching console telemetry listeners on session close: {}", ex.getMessage());
        }
    }

    private PauseCheckpointHandler pauseCheckpointHandler;
    private com.openautomate.service.execution.healing.SelfHealingEngine selfHealingEngine;
    private java.util.function.Function<String, com.openautomate.model.healing.ElementFingerprint> referenceFingerprintLookup;
    private java.util.function.Function<String, UUID> referenceFingerprintIdLookup;
    private String testCaseId;
    private String executionTarget;
    private String workerId;
    private String objectRevision;

    public PauseCheckpointHandler getPauseCheckpointHandler() {
        return pauseCheckpointHandler;
    }

    public void setPauseCheckpointHandler(PauseCheckpointHandler pauseCheckpointHandler) {
        this.pauseCheckpointHandler = pauseCheckpointHandler;
    }

    public com.openautomate.service.execution.healing.SelfHealingEngine getSelfHealingEngine() {
        return selfHealingEngine;
    }

    public void setSelfHealingEngine(com.openautomate.service.execution.healing.SelfHealingEngine selfHealingEngine) {
        this.selfHealingEngine = selfHealingEngine;
    }

    public java.util.function.Function<String, com.openautomate.model.healing.ElementFingerprint> getReferenceFingerprintLookup() {
        return referenceFingerprintLookup;
    }

    public void setReferenceFingerprintLookup(
            java.util.function.Function<String, com.openautomate.model.healing.ElementFingerprint> referenceFingerprintLookup) {
        this.referenceFingerprintLookup = referenceFingerprintLookup;
    }

    public java.util.function.Function<String, UUID> getReferenceFingerprintIdLookup() {
        return referenceFingerprintIdLookup;
    }

    public void setReferenceFingerprintIdLookup(java.util.function.Function<String, UUID> referenceFingerprintIdLookup) {
        this.referenceFingerprintIdLookup = referenceFingerprintIdLookup;
    }

    public String getTestCaseId() {
        return testCaseId;
    }

    public void setTestCaseId(String testCaseId) {
        this.testCaseId = testCaseId;
    }

    public String getExecutionTarget() {
        return executionTarget;
    }

    public void setExecutionTarget(String executionTarget) {
        this.executionTarget = executionTarget;
    }

    public String getWorkerId() {
        return workerId;
    }

    public void setWorkerId(String workerId) {
        this.workerId = workerId;
    }

    public String getObjectRevision() {
        return objectRevision;
    }

    public void setObjectRevision(String objectRevision) {
        this.objectRevision = objectRevision;
    }
}
