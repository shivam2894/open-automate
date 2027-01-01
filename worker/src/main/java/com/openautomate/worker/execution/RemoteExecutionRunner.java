package com.openautomate.worker.execution;

import com.microsoft.playwright.*;
import com.openautomate.dto.grid.AssignmentCompleteRequestDto;
import com.openautomate.dto.grid.AssignmentProgressRequestDto;
import com.openautomate.dto.grid.AssignmentProgressResponseDto;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.model.*;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.DownloadArtifact;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.execution.VideoArtifact;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.flow.TestNodeTreeWalker;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.BrowserVideoManager;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.ResourceSecurityException;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.service.execution.flow.*;
import com.openautomate.worker.WorkerLifecycleManager.ActiveAssignmentContext;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.openautomate.worker.staging.WorkerStagingManager;
import com.openautomate.worker.telemetry.WorkerTelemetryExportService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Autonomous Playwright test runner executing assigned test cases on the remote
 * worker host.
 * Uses shared execution-core StepExecutor, enforces generation fencing on
 * progress telemetry,
 * and reports final execution outcomes to the Control Plane.
 */
@Component
public class RemoteExecutionRunner {

    private static final Logger log = LoggerFactory.getLogger(RemoteExecutionRunner.class);

    private final WorkerControlPlaneClient client;
    private final WorkerProperties properties;
    private final StepExecutor stepExecutor;
    private final VariableInterpolator variableInterpolator;
    private final WorkerTelemetryExportService telemetryExportService;
    private final WorkerStagingManager stagingManager;
    private final ProjectResourcePathValidator pathValidator;
    private final ExecutorService executionThreadPool;
    private volatile long startBackoffMs = 2000L;
    private volatile int startMaxAttempts = 3;
    private volatile long startOverallTimeoutMs = 10000L;
    private java.time.Clock clock = java.time.Clock.systemUTC();

    public void setStartBackoffMs(long startBackoffMs) {
        this.startBackoffMs = startBackoffMs;
    }

    public void setStartMaxAttempts(int startMaxAttempts) {
        this.startMaxAttempts = startMaxAttempts;
    }

    public void setStartOverallTimeoutMs(long startOverallTimeoutMs) {
        this.startOverallTimeoutMs = startOverallTimeoutMs;
    }

    public long getStartOverallTimeoutMs() {
        return startOverallTimeoutMs;
    }

    public void setClock(java.time.Clock clock) {
        this.clock = clock;
    }

    public WorkerStagingManager getStagingManager() {
        return stagingManager;
    }

    public RemoteExecutionRunner(WorkerControlPlaneClient client,
            WorkerProperties properties,
            StepExecutor stepExecutor,
            VariableInterpolator variableInterpolator) {
        this(client, properties, stepExecutor, variableInterpolator, null, null, null);
    }

    public RemoteExecutionRunner(WorkerControlPlaneClient client,
            WorkerProperties properties,
            StepExecutor stepExecutor,
            VariableInterpolator variableInterpolator,
            WorkerTelemetryExportService telemetryExportService) {
        this(client, properties, stepExecutor, variableInterpolator, telemetryExportService, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public RemoteExecutionRunner(WorkerControlPlaneClient client,
            WorkerProperties properties,
            StepExecutor stepExecutor,
            @org.springframework.beans.factory.annotation.Autowired(required = false) VariableInterpolator variableInterpolator,
            @org.springframework.beans.factory.annotation.Autowired(required = false) WorkerTelemetryExportService telemetryExportService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) WorkerStagingManager stagingManager,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ProjectResourcePathValidator pathValidator) {
        this.client = client;
        this.properties = properties;
        this.stepExecutor = stepExecutor;
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new VariableInterpolator();
        this.telemetryExportService = telemetryExportService;
        this.stagingManager = stagingManager != null ? stagingManager : new WorkerStagingManager(properties);
        this.pathValidator = pathValidator != null ? pathValidator : new ProjectResourcePathValidator();
        int maxConcurrency = Math.max(1, properties.getMaxConcurrency());
        this.executionThreadPool = Executors.newFixedThreadPool(maxConcurrency, r -> {
            Thread t = new Thread(r, "worker-exec-thread");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Executes an acknowledged assignment asynchronously on the worker execution
     * thread pool.
     */
    public CompletableFuture<Void> runExecutionAsync(ExecutionAssignmentPackage pkg,
            ActiveAssignmentContext context,
            Runnable onFinished) {
        return CompletableFuture.runAsync(() -> {
            try {
                executeAssignment(pkg, context);
            } catch (Throwable t) {
                log.error("Fatal unhandled error during execution of assignment [{}]: {}",
                        pkg.getAssignmentId(), t.getMessage(), t);
            } finally {
                if (onFinished != null) {
                    try {
                        onFinished.run();
                    } catch (Exception e) {
                        log.warn("Error running onFinished callback for assignment [{}]: {}", pkg.getAssignmentId(),
                                e.getMessage());
                    }
                }
            }
        }, executionThreadPool);
    }

    private void executeAssignment(ExecutionAssignmentPackage pkg, ActiveAssignmentContext context) {
        if (context != null) {
            context.setExecutionThread(Thread.currentThread());
        }
        String traceparent = pkg != null ? pkg.getTraceparent() : null;
        String prevTraceId = org.slf4j.MDC.get("trace_id");
        String prevSpanId = org.slf4j.MDC.get("span_id");
        String prevExecId = org.slf4j.MDC.get("executionId");
        String traceId = com.openautomate.telemetry.W3cTraceContext.extractTraceId(traceparent);
        String spanId = com.openautomate.telemetry.W3cTraceContext.extractSpanId(traceparent);
        if (traceId != null) {
            org.slf4j.MDC.put("trace_id", traceId);
        }
        if (spanId != null) {
            org.slf4j.MDC.put("span_id", spanId);
        }
        if (pkg != null && pkg.getExecutionId() != null) {
            org.slf4j.MDC.put("executionId", pkg.getExecutionId());
        }
        com.openautomate.worker.net.WorkerControlPlaneClient.setActiveTraceparent(traceparent);
        try {
            executeAssignmentInternal(pkg, context);
        } finally {
            com.openautomate.worker.net.WorkerControlPlaneClient.clearActiveTraceparent();
            if (prevTraceId == null) org.slf4j.MDC.remove("trace_id"); else org.slf4j.MDC.put("trace_id", prevTraceId);
            if (prevSpanId == null) org.slf4j.MDC.remove("span_id"); else org.slf4j.MDC.put("span_id", prevSpanId);
            if (prevExecId == null) org.slf4j.MDC.remove("executionId"); else org.slf4j.MDC.put("executionId", prevExecId);
            if (context != null) {
                context.setExecutionThread(null);
            }
        }
    }

    private void executeAssignmentInternal(ExecutionAssignmentPackage pkg, ActiveAssignmentContext context) {
        long startTime = System.currentTimeMillis();
        Instant startInstant = Instant.now();
        String executionId = pkg.getExecutionId();
        String assignmentId = pkg.getAssignmentId();
        long claimGeneration = pkg.getClaimGeneration();
        String incarnationId = context.getIncarnationId();

        log.info("Starting remote browser execution for assignment [{}] (execution: {}, generation: {})",
                assignmentId, executionId, claimGeneration);

        // 1. Initial Cancellation Check
        if (context.isCancellationRequested()) {
            log.info("Assignment [{}] was cancelled before execution started. Finalizing as CANCELLED.", assignmentId);
            submitCompletion(assignmentId, executionId, incarnationId, claimGeneration,
                    "CANCELLED", startInstant, Instant.now(), 0, null, "Execution cancelled before startup",
                    "CLEAN_EXIT", Collections.emptyList());
            return;
        }

        // 2. Validate Payload
        if (pkg.getTestCase() == null || pkg.getExecutionConfiguration() == null) {
            log.error("Assignment [{}] has invalid payload: missing testCase or configuration", assignmentId);
            submitCompletion(assignmentId, executionId, incarnationId, claimGeneration,
                    "ERROR", startInstant, Instant.now(), 0, null,
                    "Invalid assignment payload: missing testCase or configuration",
                    "CLEAN_EXIT", Collections.emptyList());
            return;
        }

        // 3. Resolve Browser Engine
        BrowserEngine engine;
        try {
            engine = BrowserEngine.fromString(pkg.getExecutionConfiguration().getBrowserEngine());
        } catch (Exception ex) {
            log.error("Assignment [{}] requested unsupported browser engine '{}': {}",
                    assignmentId, pkg.getExecutionConfiguration().getBrowserEngine(), ex.getMessage());
            submitCompletion(assignmentId, executionId, incarnationId, claimGeneration,
                    "ERROR", startInstant, Instant.now(), 0, null, "Unsupported browser engine: " + ex.getMessage(),
                    "CLEAN_EXIT", Collections.emptyList());
            return;
        }

        // 4. In-Memory TestObjectResolver
        Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> objectMap = pkg.getTestObjects();
        TestObjectResolver objectResolver = objectId -> {
            if (objectId == null || objectMap == null)
                return null;
            ExecutionAssignmentPackage.TestObjectPayloadDto dto = objectMap.get(objectId);
            if (dto == null)
                return null;
            TestObject obj = new TestObject();
            obj.setId(dto.getId());
            obj.setName(dto.getName());
            obj.setSchemaVersion(dto.getSchemaVersion() != null ? dto.getSchemaVersion() : "2.0");
            try {
                obj.setTargetScope(
                        dto.getTargetScope() != null ? com.openautomate.model.TargetScope.valueOf(dto.getTargetScope())
                                : com.openautomate.model.TargetScope.ROOT_DOCUMENT);
            } catch (Exception e) {
                obj.setTargetScope(com.openautomate.model.TargetScope.ROOT_DOCUMENT);
            }
            obj.setIframeContainer(dto.isIframeContainer());
            if (dto.getFrameAncestry() != null && !dto.getFrameAncestry().isEmpty()) {
                List<com.openautomate.model.FrameAncestryEntry> ancestryList = new ArrayList<>();
                for (ExecutionAssignmentPackage.FrameAncestryPayloadDto ancDto : dto.getFrameAncestry()) {
                    List<TestObjectLocator> ancLocators = new ArrayList<>();
                    if (ancDto.getLocators() != null) {
                        for (ExecutionAssignmentPackage.LocatorPayloadDto locDto : ancDto.getLocators()) {
                            try {
                                LocatorStrategy strat = LocatorStrategy.valueOf(locDto.getStrategy());
                                ancLocators.add(new TestObjectLocator(null, strat, locDto.getValue(),
                                        locDto.getPriority(), locDto.isEnabled(), locDto.getExact()));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    ancestryList.add(new com.openautomate.model.FrameAncestryEntry(
                            ancDto.getLevel(), ancDto.getFrameName(), ancDto.getExpectedUrlPattern(), ancLocators));
                }
                obj.setFrameAncestry(ancestryList);
            }
            List<TestObjectLocator> locators = new ArrayList<>();
            if (dto.getLocators() != null) {
                for (ExecutionAssignmentPackage.LocatorPayloadDto locDto : dto.getLocators()) {
                    try {
                        LocatorStrategy strat = LocatorStrategy.valueOf(locDto.getStrategy());
                        locators.add(new TestObjectLocator(
                                null,
                                strat,
                                locDto.getValue(),
                                locDto.getPriority(),
                                locDto.isEnabled(),
                                locDto.getExact()));
                    } catch (Exception ignored) {
                    }
                }
            }
            obj.setLocators(locators);
            return obj;
        };

        // 5. Launch Playwright & Execute Steps
        Playwright playwright = null;
        Browser browser = null;
        BrowserContext browserContext = null;
        Page page = null;
        Runnable cancelHook = null;
        List<StepExecutionResult> stepResults = new ArrayList<>();
        List<TestNode> flowNodes = (pkg.getTestCase() != null && pkg.getTestCase().getNodes() != null)
                ? pkg.getTestCase().getNodes()
                : Collections.emptyList();
        boolean hadFailure = false;
        boolean hadError = false;
        Integer failedStepIndex = null;
        String failedInvocationId = null;
        String errorMessage = null;
        int timeoutMs = pkg.getExecutionConfiguration().getTimeoutMs() > 0
                ? pkg.getExecutionConfiguration().getTimeoutMs()
                : 30000;

        final Path[] failureScreenshotPathRef = new Path[1];
        Path tracePath = null;
        Path consoleLogPath = null;
        Path consoleLogsJsonPath = null;
        List<VideoArtifact> finalizedVideos = Collections.emptyList();
        Exception videoFinalizationEx = null;
        final java.util.concurrent.atomic.AtomicReference<BrowserSessionContext> activeSessionContextRef = new java.util.concurrent.atomic.AtomicReference<>();
        Path assignmentResourcesDir = stagingManager.resolveAssignmentResourcesDir(assignmentId);
        boolean tracingActive = false;
        List<String> consoleLogs = properties.getArtifacts().isConsoleLogsEnabled()
                ? Collections.synchronizedList(new ArrayList<>())
                : null;

        boolean recordVideo = pkg.getExecutionConfiguration() != null && pkg.getExecutionConfiguration().isRecordVideo();
        Path videoStagingDir = null;
        Path videoDestDir = null;
        if (recordVideo) {
            videoStagingDir = stagingManager.resolveAssignmentStagingDir(assignmentId).resolve("video-staging");
            videoDestDir = stagingManager.resolveAssignmentStagingDir(assignmentId).resolve("videos");
            try {
                Files.createDirectories(videoStagingDir);
                Files.createDirectories(videoDestDir);
            } catch (Exception ex) {
                log.warn("Failed to create video staging directories for assignment [{}]: {}", assignmentId, ex.getMessage());
            }
        }

        try {
            playwright = Playwright.create();
            BrowserType browserType = engine.resolveBrowserType(playwright);
            BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                    .setHeadless(pkg.getExecutionConfiguration().isHeadless())
                    .setSlowMo(pkg.getExecutionConfiguration().getSlowMoMs());
            browser = browserType.launch(launchOptions);

            Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                    .setIgnoreHTTPSErrors(true);
            if (recordVideo && videoStagingDir != null) {
                contextOptions.setRecordVideoDir(videoStagingDir)
                        .setRecordVideoSize(BrowserVideoManager.CANONICAL_WIDTH, BrowserVideoManager.CANONICAL_HEIGHT);
            }
            browserContext = browser.newContext(contextOptions);
            browserContext.setDefaultTimeout(timeoutMs);

            String traceMode = pkg.getExecutionConfiguration().getTraceMode();
            if (properties.getArtifacts().isTraceEnabled() && !"OFF".equalsIgnoreCase(traceMode)) {
                try {
                    browserContext.tracing().start(new com.microsoft.playwright.Tracing.StartOptions()
                            .setScreenshots(true)
                            .setSnapshots(true)
                            .setSources(true));
                    tracingActive = true;
                } catch (Exception te) {
                    log.warn("Failed to start Playwright tracing for assignment [{}]: {}", assignmentId,
                            te.getMessage());
                }
            }

            page = browserContext.newPage();
            if (consoleLogs != null) {
                page.onConsoleMessage(msg -> {
                    if (consoleLogs.size() < 1000) {
                        consoleLogs.add("[" + msg.type() + "] " + ConsoleLogSanitizer.sanitize(msg.text()));
                    }
                });
            }

            final Page activePage = page;
            final Thread execThread = Thread.currentThread();
            cancelHook = () -> {
                try {
                    log.info("Interrupting in-flight browser execution for cancelled assignment [{}]", assignmentId);
                    BrowserSessionContext sc = activeSessionContextRef.get();
                    if (sc != null) {
                        sc.setCancelled(true);
                    }
                    // Thread-safe interrupt: unblock execution thread without touching Playwright objects from foreign thread
                    execThread.interrupt();
                } catch (Exception ignored) {
                }
            };
            context.addCancellationListener(cancelHook);

            // 5a. Correlated Execution-Start Handshake Protocol (§4.2, §4.3)
            // Playwright Browser & BrowserContext are initialized, but ZERO external
            // browser actions have been performed.
            String startCorrelationId = "corr-start-" + UUID.randomUUID();
            boolean startConfirmed = false;
            int maxAttempts = Math.max(1, startMaxAttempts);
            long startConfirmationDeadline = clock.millis() + startOverallTimeoutMs;

            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                if (context.isCancellationRequested() || context.isFenced()) {
                    log.info("Assignment [{}] cancelled or fenced before start confirmation. Halting.", assignmentId);
                    break;
                }

                // Enforce exact overall start confirmation deadline (§4.3)
                long remainingMs = startConfirmationDeadline - clock.millis();
                if (remainingMs <= 0) {
                    log.warn("Overall start confirmation deadline ({}ms) reached before attempt {} for assignment [{}]",
                            startOverallTimeoutMs, attempt, assignmentId);
                    break;
                }

                Duration requestTimeout = Duration.ofMillis(remainingMs);

                try {
                    com.openautomate.worker.net.dto.AssignmentStartRequest startReq = new com.openautomate.worker.net.dto.AssignmentStartRequest(
                            startCorrelationId,
                            executionId,
                            incarnationId,
                            claimGeneration);

                    // Execute request asynchronously with hard remaining-deadline timeout and
                    // active cancellation
                    CompletableFuture<com.openautomate.worker.net.dto.AssignmentStartResponse> reqFuture = CompletableFuture
                            .supplyAsync(() -> {
                                com.openautomate.worker.net.dto.AssignmentStartResponse r = client
                                        .confirmStart(assignmentId, startReq, requestTimeout);
                                if (r == null) {
                                    r = client.confirmStart(assignmentId, startReq);
                                }
                                return r;
                            });

                    com.openautomate.worker.net.dto.AssignmentStartResponse startResp = null;
                    try {
                        startResp = reqFuture.get(remainingMs, TimeUnit.MILLISECONDS);
                    } catch (TimeoutException te) {
                        reqFuture.cancel(true);
                        log.warn(
                                "Start confirmation request remained pending beyond remaining deadline ({}ms) for assignment [{}]; request cancelled",
                                remainingMs, assignmentId);
                        break;
                    } catch (Exception ex) {
                        reqFuture.cancel(true);
                        log.warn("Execution start confirmation attempt {} failed for assignment [{}]: {}",
                                attempt, assignmentId, ex.getMessage());
                    }

                    // Exact boundary deadline check (>= deadline): reject if response arrived at or
                    // after deadline
                    if (clock.millis() >= startConfirmationDeadline) {
                        log.warn(
                                "Start confirmation received at or after overall deadline ({}ms >= {}ms) for assignment [{}]; rejecting late confirmation",
                                clock.millis(), startConfirmationDeadline, assignmentId);
                        startConfirmed = false;
                        break;
                    }

                    if (startResp != null && startResp.isConfirmed()) {
                        startConfirmed = true;
                        log.info("Execution start confirmed by Control Plane for assignment [{}] on attempt {}",
                                assignmentId, attempt);
                        break;
                    } else {
                        log.warn("Execution start confirmation rejected on attempt {} for assignment [{}]", attempt,
                                assignmentId);
                    }
                } catch (Exception ex) {
                    log.warn("Execution start confirmation attempt {} failed for assignment [{}]: {}", attempt,
                            assignmentId, ex.getMessage());
                }

                if (attempt < maxAttempts && startBackoffMs > 0) {
                    long remainingBeforeSleep = startConfirmationDeadline - clock.millis();
                    if (remainingBeforeSleep <= 0) {
                        log.warn("Start confirmation deadline reached during backoff window for assignment [{}]",
                                assignmentId);
                        break;
                    }
                    long sleepMs = Math.min(startBackoffMs, remainingBeforeSleep);
                    try {
                        Thread.sleep(sleepMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            if (!startConfirmed) {
                if (context.isCancellationRequested()) {
                    log.info("Assignment [{}] cancelled before start confirmation completed. Marking as CANCELLED.",
                            assignmentId);
                    hadFailure = true;
                    errorMessage = "Execution cancelled by user";
                } else {
                    log.error(
                            "Execution start confirmation was unresolved or rejected after {} attempts for assignment [{}]. Entering Defensive Abort.",
                            maxAttempts, assignmentId);
                    if (page != null && !page.isClosed()) {
                        try {
                            page.close();
                        } catch (Exception ignored) {
                        }
                    }
                    if (browserContext != null) {
                        try {
                            browserContext.close();
                        } catch (Exception ignored) {
                        }
                    }
                    if (browser != null) {
                        try {
                            browser.close();
                        } catch (Exception ignored) {
                        }
                    }
                    if (playwright != null) {
                        try {
                            playwright.close();
                        } catch (Exception ignored) {
                        }
                    }
                    client.rejectAssignment(assignmentId, new com.openautomate.worker.net.dto.AssignmentRejectRequest(
                            properties.getWorkerId(),
                            incarnationId,
                            assignmentId,
                            executionId,
                            claimGeneration,
                            "START_CONFIRMATION_TIMEOUT",
                            true));
                    return;
                }
            }

            Map<String, String> rowVariables = pkg.getIterationVariables();
            Path assignmentDownloadsDir = stagingManager.resolveAssignmentStagingDir(assignmentId).resolve("downloads");
            try {
                Files.createDirectories(assignmentDownloadsDir);
            } catch (Exception ex) {
                log.warn("Could not create downloads directory for assignment [{}]: {}", assignmentId, ex.getMessage());
            }

            try (BrowserSessionContext sessionContext = new BrowserSessionContext(browserContext, page,
                    assignmentDownloadsDir, executionId, recordVideo)) {
                activeSessionContextRef.set(sessionContext);
                long overallTestCaseTimeoutMs = com.openautomate.service.execution.flow.ExecutionTimeoutCalculator
                        .computeOverallTestCaseTimeoutMs(
                                pkg.getExecutionConfiguration() != null
                                        ? pkg.getExecutionConfiguration().getExecutionTimeoutMs()
                                        : null,
                                timeoutMs,
                                flowNodes);
                long testCaseDeadlineNano = System.nanoTime() + (overallTestCaseTimeoutMs * 1_000_000L);
                sessionContext.setTestCaseDeadlineNano(testCaseDeadlineNano);
                sessionContext.setPauseCheckpointHandler((stepIndex, instruction, outputVariable, pauseTimeoutSecs) -> {
                    com.openautomate.worker.net.dto.AssignmentHeartbeatResponse pauseResp =
                            client.pauseAssignment(assignmentId, executionId, incarnationId, claimGeneration,
                                    stepIndex, instruction, outputVariable, pauseTimeoutSecs);
                    if (pauseResp == null) {
                        return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                .failed("Failed to notify Control Plane of PAUSE_FOR_USER checkpoint.");
                    }
                    if (pauseResp.isFenced() || pauseResp.isCancelled() || context.isCancellationRequested() || context.isFenced()) {
                        return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                .cancelledResult("Execution cancelled or fenced while entering PAUSE_FOR_USER.");
                    }

                    java.time.Instant pauseDeadline = java.time.Instant.now().plusSeconds(pauseTimeoutSecs);
                    while (true) {
                        if (context.isCancellationRequested() || context.isFenced()) {
                            return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                    .cancelledResult("Execution cancelled or fenced while paused.");
                        }
                        if (java.time.Instant.now().isAfter(pauseDeadline)) {
                            return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                    .failed("Timed out waiting for user to resume execution.");
                        }
                        try {
                            Thread.sleep(2000L);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                    .cancelledResult("Worker interrupted while paused.");
                        }

                        com.openautomate.worker.net.dto.AssignmentHeartbeatRequest hbReq =
                                new com.openautomate.worker.net.dto.AssignmentHeartbeatRequest(
                                        properties.getWorkerId(),
                                        incarnationId,
                                        assignmentId,
                                        executionId,
                                        claimGeneration);
                        com.openautomate.worker.net.dto.AssignmentHeartbeatResponse hbResp =
                                client.sendAssignmentHeartbeat(assignmentId, hbReq);
                        if (hbResp == null) {
                            continue;
                        }
                        if (hbResp.isFenced()) {
                            context.markFenced();
                            return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                    .cancelledResult("Assignment fenced while waiting for user.");
                        }
                        if (hbResp.isCancelled()) {
                            if ("TIMED_OUT_WAITING_FOR_USER".equals(hbResp.getMessage())) {
                                return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                        .failed("Timed out waiting for user to resume execution.");
                            }
                            context.requestCancellation();
                            return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                    .cancelledResult("Execution cancelled by user while paused.");
                        }
                        if (hbResp.isResumed()) {
                            sessionContext.setTestCaseDeadlineNano(System.nanoTime() + (overallTestCaseTimeoutMs * 1_000_000L));
                            if (hbResp.getResumeArtifactId() != null && !hbResp.getResumeArtifactId().isBlank()) {
                                String rawName = hbResp.getResumeFileName() != null && !hbResp.getResumeFileName().isBlank()
                                        ? hbResp.getResumeFileName()
                                        : "resumed-file";
                                String safeName = rawName.replaceAll("[^a-zA-Z0-9._-]", "_");
                                Path resumedDir = assignmentResourcesDir.resolve("_resumed");
                                Path destFile = resumedDir.resolve(safeName).normalize();
                                boolean ok = client.downloadResumeFile(assignmentId, destFile);
                                if (!ok) {
                                    return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                            .failed("Failed to download user-uploaded resume file from Control Plane.");
                                }
                                return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                        .resumedWithFile("_resumed/" + safeName);
                            }
                            return com.openautomate.service.execution.PauseCheckpointHandler.PauseResumeResult
                                    .resumedWithFile(null);
                        }
                    }
                });

                int iterationIndex = pkg.getDataIterationIndex() > 0 ? pkg.getDataIterationIndex() : 1;
                ExecutionVariableStack variableStack = new ExecutionVariableStack(rowVariables);

                ExecutionGuard guard = new ExecutionGuard() {
                    @Override
                    public boolean isCancelled() {
                        if (context.isCancellationRequested()) {
                            sessionContext.setCancelled(true);
                            return true;
                        }
                        return false;
                    }

                    @Override
                    public boolean isFenced() {
                        return context.isFenced();
                    }
                };

                ActionStepPreparer preparer = (step, nodeCtx) -> {
                    if ((step.getAction() == ActionType.UPLOAD_FILE
                            || step.getAction() == ActionType.SELECT_FILE_CHOOSER)
                            && step.getParameters() != null) {
                        boolean isClear = Boolean.TRUE.equals(step.getParameters().get("clear"))
                                || "true".equalsIgnoreCase(String.valueOf(step.getParameters().get("clear")));
                        if (!isClear) {
                            Object fp = step.getParameters().get("filePath");
                            Object fps = step.getParameters().get("filePaths");
                            List<String> pathsToStage = new ArrayList<>();

                            if (fp != null && !String.valueOf(fp).isBlank()) {
                                pathsToStage.add(String.valueOf(fp).trim());
                            } else if (fps instanceof List<?> list) {
                                for (Object item : list) {
                                    if (item != null && !String.valueOf(item).isBlank()) {
                                        pathsToStage.add(String.valueOf(item).trim());
                                    }
                                }
                            }

                            boolean stagingFailed = false;
                            String stagingErrorCategory = null;
                            String stagingErrorMessage = null;

                            Set<String> uniquePaths = new HashSet<>();
                            for (String p : pathsToStage) {
                                if (!uniquePaths.add(p)) {
                                    stagingFailed = true;
                                    stagingErrorCategory = "INVALID_ARGUMENT";
                                    stagingErrorMessage = "Duplicate file path specified in upload: " + p;
                                    break;
                                }
                            }

                            if (!stagingFailed) {
                                for (String candidatePath : pathsToStage) {
                                    String validatedRelPath;
                                    try {
                                        validatedRelPath = pathValidator.validateRelativeReference(candidatePath);
                                    } catch (ResourceSecurityException rse) {
                                        stagingFailed = true;
                                        String reason = rse.getSecurityReason();
                                        stagingErrorCategory = ("UNRESOLVED_VARIABLE".equals(reason) || "BLANK_PATH".equals(reason))
                                                ? "INVALID_ARGUMENT"
                                                : "SECURITY_VIOLATION";
                                        stagingErrorMessage = rse.getMessage();
                                        break;
                                    }

                                    Path targetFile = assignmentResourcesDir.resolve(validatedRelPath).normalize();
                                    if (!Files.exists(targetFile)) {
                                        try {
                                            boolean ok = client.downloadAssignmentResource(assignmentId, validatedRelPath, targetFile);
                                            if (!ok) {
                                                stagingFailed = true;
                                                stagingErrorCategory = "RESOURCE_NOT_FOUND";
                                                stagingErrorMessage = "Project resource does not exist on Control Plane: " + validatedRelPath;
                                                break;
                                            }
                                        } catch (Exception ex) {
                                            stagingFailed = true;
                                            stagingErrorCategory = "RESOURCE_UNAVAILABLE";
                                            stagingErrorMessage = "Failed to download resource from Control Plane: " + ex.getMessage();
                                            break;
                                        }
                                    }
                                }
                            }

                            if (stagingFailed) {
                                StepExecutionResult failedResult = new StepExecutionResult(
                                        step.getId(), nodeCtx.getExecutionSeq(), step.getName(), step.getAction());
                                failedResult.setStatus("INVALID_ARGUMENT".equals(stagingErrorCategory)
                                        ? StepExecutionStatus.ERROR
                                        : StepExecutionStatus.FAILED);
                                failedResult.setDurationMs(0);
                                failedResult.setClaimGeneration(claimGeneration);
                                failedResult.setDataIterationIndex(iterationIndex);
                                failedResult.setErrorMessage(stagingErrorMessage);
                                failedResult.setDiagnostic(stagingErrorMessage);

                                StepFailureDetails failure = new StepFailureDetails();
                                failure.setErrorCategory(stagingErrorCategory);
                                failure.setMessage(stagingErrorMessage);
                                failedResult.setFailureDetails(failure);
                                return failedResult;
                            }
                        }
                    }
                    if (properties.getArtifacts().isScreenshotsEnabled()
                            && pkg.getExecutionConfiguration().isScreenshotBeforeStep()
                            && !context.isFenced()
                            && pkg.getArtifactUploadToken() != null
                            && !pkg.getArtifactUploadToken().isBlank()) {
                        captureAndUploadStepScreenshot(
                                sessionContext,
                                assignmentId,
                                pkg.getArtifactUploadToken(),
                                "STEP_BEFORE",
                                "BEFORE",
                                nodeCtx.getExecutionSeq(),
                                iterationIndex,
                                nodeCtx.getInvocationId(),
                                pkg.getExecutionConfiguration().isFullPageScreenshot(),
                                context);
                    }
                    return null;
                };

                ActionStepPostProcessor postProcessor = (step, stepResult, nodeCtx) -> {
                    int stepIndex = nodeCtx.getExecutionSeq();
                    if (properties.getArtifacts().isScreenshotsEnabled()
                            && pkg.getExecutionConfiguration().isScreenshotAfterStep()
                            && !context.isFenced()
                            && pkg.getArtifactUploadToken() != null
                            && !pkg.getArtifactUploadToken().isBlank()) {
                        captureAndUploadStepScreenshot(
                                sessionContext,
                                assignmentId,
                                pkg.getArtifactUploadToken(),
                                "STEP_AFTER",
                                "AFTER",
                                stepIndex,
                                iterationIndex,
                                nodeCtx.getInvocationId(),
                                pkg.getExecutionConfiguration().isFullPageScreenshot(),
                                context);
                    }
                    if (stepResult.getStatus() == StepExecutionStatus.PASSED && stepResult.getDownloadArtifact() != null) {
                        DownloadArtifact dl = stepResult.getDownloadArtifact();
                        dl.setInvocationId(nodeCtx.getInvocationId());
                        dl.setExecutionSeq(stepIndex);
                        Path downloadedFilePath = assignmentDownloadsDir.resolve(dl.getStorageKey()).normalize();
                        if (!Files.isRegularFile(downloadedFilePath)) {
                            downloadedFilePath = sessionContext.getArtifactBaseDir().resolve(dl.getStorageKey()).normalize();
                        }

                        String dlUploadToken = pkg.getArtifactUploadToken();
                        boolean uploadSuccess = false;
                        String uploadErr = null;
                        try {
                            com.openautomate.dto.grid.ArtifactUploadResponseDto uploadResp = client.uploadArtifact(
                                    assignmentId,
                                    dlUploadToken,
                                    "DOWNLOAD",
                                    null,
                                    dl.getSanitizedFilename(),
                                    dl.getContentType(),
                                    downloadedFilePath,
                                    dl.getSha256Hash(),
                                    stepIndex,
                                    iterationIndex,
                                    null);

                            if (uploadResp != null && !"FAILED".equalsIgnoreCase(uploadResp.getUploadStatus())
                                    && uploadResp.getArtifactId() != null && !uploadResp.getArtifactId().isBlank()) {
                                uploadSuccess = true;
                            } else {
                                uploadErr = (uploadResp != null && uploadResp.getMessage() != null)
                                        ? uploadResp.getMessage()
                                        : "Control Plane rejected download artifact upload or returned incomplete metadata";
                            }
                        } catch (Exception ex) {
                            uploadErr = "Upload request failed with exception: " + ex.getMessage();
                        }

                        if (!uploadSuccess) {
                            log.error("Failed uploading download artifact for step {} in assignment [{}]: {}",
                                    stepIndex, assignmentId, uploadErr);
                            stepResult.setStatus(StepExecutionStatus.FAILED);
                            String errMsg = "DOWNLOAD_UPLOAD_FAILED: "
                                    + (uploadErr != null ? uploadErr : "Download artifact upload failed");
                            stepResult.setErrorMessage(errMsg);
                            stepResult.setDiagnostic(errMsg);

                            StepFailureDetails failure = new StepFailureDetails();
                            failure.setErrorCategory("DOWNLOAD_UPLOAD_FAILED");
                            failure.setMessage(errMsg);
                            failure.setTechnicalDetails(uploadErr);
                            stepResult.setFailureDetails(failure);
                        }
                    }

                    if (stepResult.getStatus() == StepExecutionStatus.FAILED
                            || stepResult.getStatus() == StepExecutionStatus.ERROR) {
                        Page currentActivePage = null;
                        try {
                            currentActivePage = sessionContext.getActivePage();
                        } catch (Exception ignored) {
                        }
                        if (failureScreenshotPathRef[0] == null && properties.getArtifacts().isScreenshotsEnabled()
                                && pkg.getExecutionConfiguration().isScreenshotOnFailure()
                                && currentActivePage != null && !currentActivePage.isClosed()) {
                            try {
                                failureScreenshotPathRef[0] = Files.createTempFile(
                                        "screenshot-failure-step-" + stepIndex + "-", ".png");
                                currentActivePage.screenshot(new Page.ScreenshotOptions()
                                        .setPath(failureScreenshotPathRef[0])
                                        .setFullPage(pkg.getExecutionConfiguration().isFullPageScreenshot()));
                            } catch (Exception se) {
                                log.warn("Failed to capture failure screenshot for step {} in assignment [{}]: {}",
                                        stepIndex, assignmentId, se.getMessage());
                                if (failureScreenshotPathRef[0] != null) {
                                    try { Files.deleteIfExists(failureScreenshotPathRef[0]); } catch (Exception ignored) {}
                                    failureScreenshotPathRef[0] = null;
                                }
                            }
                        }
                    }
                };

                FlowTelemetrySink telemetrySink = new FlowTelemetrySink() {
                    @Override
                    public void onInvocationStarted(StepExecutionResult startedEvent) {
                        streamInvocationProgress(assignmentId, executionId, incarnationId, claimGeneration,
                                iterationIndex, startedEvent, context);
                    }

                    @Override
                    public void onInvocationCompleted(StepExecutionResult terminalEvent) {
                        streamInvocationProgress(assignmentId, executionId, incarnationId, claimGeneration,
                                iterationIndex, terminalEvent, context);
                    }
                };

                sessionContext.setExecutionTarget("DISTRIBUTED_GRID");
                sessionContext.setWorkerId(properties.getWorkerId());
                sessionContext.setTestCaseId(pkg.getTestCase() != null ? pkg.getTestCase().getId() : null);
                sessionContext.setObjectRevision(pkg.getObjectRevision());
                sessionContext.setSelfHealingEngine(new com.openautomate.service.execution.healing.SelfHealingEngine(
                        record -> {
                            var resp = client.publishHealingProposal(
                                    assignmentId,
                                    com.openautomate.dto.grid.RemoteHealingProposalRequestDto.fromRecord(
                                            record, "DISTRIBUTED_GRID", properties.getWorkerId()));
                            return new com.openautomate.service.execution.healing.HealingProposalPublisher.PublishResult(
                                    resp != null && resp.isPublished(),
                                    resp != null ? resp.getProposalId() : null,
                                    resp != null ? resp.getStatus() : "NULL_RESPONSE",
                                    resp != null ? resp.getErrorMessage() : null);
                        }));
                if (pkg.getReferenceFingerprints() != null) {
                    sessionContext.setReferenceFingerprintLookup(objId -> pkg.getReferenceFingerprints().get(objId));
                }
                if (pkg.getReferenceFingerprintIds() != null) {
                    sessionContext.setReferenceFingerprintIdLookup(objId -> pkg.getReferenceFingerprintIds().get(objId));
                }

                FlowExecutionContext flowContext = new FlowExecutionContext(
                        executionId,
                        pkg.getProjectId(),
                        iterationIndex,
                        claimGeneration,
                        sessionContext,
                        objectResolver,
                        assignmentResourcesDir,
                        timeoutMs,
                        variableStack,
                        null,
                        guard,
                        telemetrySink,
                        preparer,
                        postProcessor,
                        Collections.emptyMap()
                );
                if (pkg.getComponents() != null && !pkg.getComponents().isEmpty()) {
                    Map<String, com.openautomate.model.flow.FlowComponent> bundledComps = new java.util.HashMap<>();
                    for (Map.Entry<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.FlowComponentPayloadDto> e : pkg.getComponents().entrySet()) {
                        var dto = e.getValue();
                        com.openautomate.model.flow.FlowComponent fc = new com.openautomate.model.flow.FlowComponent();
                        fc.setId(dto.getId());
                        fc.setProjectId(pkg.getProjectId());
                        fc.setName(dto.getName());
                        fc.setDescription(dto.getDescription());
                        fc.setSchemaVersion(dto.getSchemaVersion());
                        fc.setInputParameters(dto.getInputParameters());
                        fc.setOutputParameters(dto.getOutputParameters());
                        fc.setNodes(dto.getNodes());
                        bundledComps.put(e.getKey(), fc);
                    }
                    flowContext.setComponentResolver(new com.openautomate.service.execution.flow.ComponentResolver() {
                        @Override
                        public java.util.Optional<List<com.openautomate.model.flow.TestNode>> resolveComponentNodes(String pId, String cId) {
                            return java.util.Optional.ofNullable(bundledComps.get(cId))
                                    .map(com.openautomate.model.flow.FlowComponent::getNodes);
                        }

                        @Override
                        public java.util.Optional<com.openautomate.model.flow.FlowComponent> resolveComponent(String pId, String cId) {
                            return java.util.Optional.ofNullable(bundledComps.get(cId));
                        }
                    });
                }

                FlowExecutionEngine flowEngine = new FlowExecutionEngine(stepExecutor, variableInterpolator);
                FlowExecutionResult flowResult = flowEngine.execute(flowNodes, flowContext);
                stepResults.addAll(flowResult.getInvocationResults());

                if (flowResult.getStatus() == FlowExecutionStatus.FAILED) {
                    hadFailure = true;
                    failedStepIndex = flowResult.getFailedExecutionSeq();
                    failedInvocationId = flowResult.getFailedInvocationId();
                    errorMessage = flowResult.getErrorMessage();
                } else if (flowResult.getStatus() == FlowExecutionStatus.ERROR) {
                    hadFailure = true;
                    hadError = true;
                    failedStepIndex = flowResult.getFailedExecutionSeq();
                    failedInvocationId = flowResult.getFailedInvocationId();
                    errorMessage = flowResult.getErrorMessage();
                }
            }

        } catch (PlaywrightException pe) {
            if (context.isCancellationRequested()) {
                log.info("Playwright operation aborted due to active cancellation for assignment [{}]: {}",
                        assignmentId, pe.getMessage());
            } else {
                log.error("Playwright browser error on worker during assignment [{}]: {}", assignmentId,
                        pe.getMessage(), pe);
                hadFailure = true;
                errorMessage = "Playwright Browser Error: " + pe.getMessage();
                if (failureScreenshotPathRef[0] == null && properties.getArtifacts().isScreenshotsEnabled() && page != null
                        && !page.isClosed()) {
                    try {
                        failureScreenshotPathRef[0] = Files.createTempFile("screenshot-error-", ".png");
                        page.screenshot(new Page.ScreenshotOptions().setPath(failureScreenshotPathRef[0]));
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ex) {
            if (context.isCancellationRequested()) {
                log.info("Execution aborted due to active cancellation for assignment [{}]: {}", assignmentId,
                        ex.getMessage());
            } else {
                log.error("Execution error on worker during assignment [{}]: {}", assignmentId, ex.getMessage(), ex);
                hadFailure = true;
                errorMessage = "Execution Error: " + ex.getMessage();
                if (failureScreenshotPathRef[0] == null && properties.getArtifacts().isScreenshotsEnabled() && page != null
                        && !page.isClosed()) {
                    try {
                        failureScreenshotPathRef[0] = Files.createTempFile("screenshot-error-", ".png");
                        page.screenshot(new Page.ScreenshotOptions().setPath(failureScreenshotPathRef[0]));
                    } catch (Exception ignored) {
                    }
                }
            }
        } finally {
            if (Thread.interrupted()) {
                log.debug("Cleared interrupted status for worker execution thread on assignment [{}]", assignmentId);
            }
            if (cancelHook != null) {
                context.removeCancellationListener(cancelHook);
            }
            if (consoleLogs != null && !consoleLogs.isEmpty()) {
                try {
                    consoleLogPath = Files.createTempFile("console-" + executionId + "-", ".log");
                    Files.write(consoleLogPath, consoleLogs, StandardCharsets.UTF_8);
                } catch (Exception le) {
                    log.warn("Failed to write console logs for assignment [{}]: {}", assignmentId, le.getMessage());
                }
            }
            if (browserContext != null && tracingActive) {
                String traceMode = pkg.getExecutionConfiguration().getTraceMode();
                boolean shouldSaveTrace = "ALL".equalsIgnoreCase(traceMode)
                        || "ON".equalsIgnoreCase(traceMode)
                        || (hadFailure && !"OFF".equalsIgnoreCase(traceMode));
                if (shouldSaveTrace) {
                    try {
                        tracePath = Files.createTempFile("trace-" + executionId + "-", ".zip");
                        browserContext.tracing()
                                .stop(new com.microsoft.playwright.Tracing.StopOptions().setPath(tracePath));
                    } catch (Exception te) {
                        log.warn("Failed to save Playwright trace for assignment [{}]: {}", assignmentId,
                                te.getMessage());
                        if (tracePath != null) {
                            try {
                                Files.deleteIfExists(tracePath);
                            } catch (Exception ignored) {
                            }
                            tracePath = null;
                        }
                    }
                } else {
                    try {
                        browserContext.tracing().stop();
                    } catch (Exception ignored) {
                    }
                    if (tracePath != null) {
                        try {
                            Files.deleteIfExists(tracePath);
                        } catch (Exception ignored) {
                        }
                        tracePath = null;
                    }
                }
            }
            // Guaranteed cleanup of Playwright resources and video/console telemetry finalization
            if (page != null) {
                try {
                    page.close();
                } catch (Exception ignored) {
                }
            }
            Exception contextCloseEx = null;
            if (browserContext != null) {
                try {
                    browserContext.close();
                } catch (Exception ex) {
                    log.warn("Error closing browserContext for assignment [{}]: {}", assignmentId, ex.getMessage());
                    contextCloseEx = ex;
                }
            }

            BrowserSessionContext sessionContext = activeSessionContextRef.get();
            if (recordVideo && sessionContext != null) {
                try {
                    finalizedVideos = sessionContext.finalizeVideos(videoDestDir);
                    boolean hasPrimaryVideo = finalizedVideos.stream()
                            .anyMatch(a -> BrowserVideoManager.PRIMARY_VIDEO_FILENAME.equals(a.getFilename()) && a.getFileSizeBytes() > 0);
                    if (!hasPrimaryVideo) {
                        throw new IOException("Primary video artifact '" + BrowserVideoManager.PRIMARY_VIDEO_FILENAME + "' was not produced or is empty");
                    }
                } catch (Exception ex) {
                    log.error("Video finalization failed for assignment [{}]: {}", assignmentId, ex.getMessage(), ex);
                    videoFinalizationEx = ex;
                    if (contextCloseEx != null && ex != contextCloseEx) {
                        ex.addSuppressed(contextCloseEx);
                    }
                }
            }

            boolean captureConsoleLogs = (pkg.getExecutionConfiguration() != null && pkg.getExecutionConfiguration().isCaptureConsoleLogs())
                    || properties.getArtifacts().isConsoleLogsEnabled();
            if (captureConsoleLogs && sessionContext != null) {
                try {
                    Path logsDir = stagingManager.resolveAssignmentStagingDir(assignmentId).resolve("logs");
                    consoleLogsJsonPath = sessionContext.saveConsoleLogArtifact(logsDir);
                } catch (Exception ex) {
                    log.warn("Failed to export console-logs.json for assignment [{}]: {}", assignmentId, ex.getMessage());
                }
            }

            if (browser != null) {
                try {
                    browser.close();
                } catch (Exception ignored) {
                }
            }
            if (playwright != null) {
                try {
                    playwright.close();
                } catch (Exception ignored) {
                }
            }
        }

        // Fill in remaining steps as SKIPPED if cancelled abruptly before FlowExecutionEngine emitted tail
        if (context.isCancellationRequested() && stepResults.size() < flowNodes.size()) {
            int executedCount = stepResults.size();
            for (int j = executedCount; j < flowNodes.size(); j++) {
                TestNode rem = flowNodes.get(j);
                if (rem == null) continue;
                ActionType remAction = rem instanceof ActionNode an ? an.getAction() : null;
                int seq = j + 1;
                StepExecutionResult skipped = new StepExecutionResult(rem.getId(), seq, rem.getName(), remAction);
                skipped.setInvocationId(UUID.randomUUID().toString());
                skipped.setInvocationRevision(1L);
                skipped.setEventId(UUID.randomUUID().toString());
                skipped.setAuthoredNodeId(rem.getId());
                skipped.setNodeType(rem.getNodeType());
                skipped.setExecutionPath("nodes[" + j + "]");
                skipped.setExecutionSeq(seq);
                skipped.setSkipReason("EXECUTION_CANCELLED");
                skipped.setStatus(StepExecutionStatus.SKIPPED);
                skipped.setDurationMs(0);
                skipped.setClaimGeneration(claimGeneration);
                skipped.setDataIterationIndex(pkg.getDataIterationIndex() > 0 ? pkg.getDataIterationIndex() : 1);
                stepResults.add(skipped);
            }
        }

        boolean videoUploadFailed = false;
        String videoUploadError = null;

        // Stream diagnostic execution artifacts to Control Plane
        try {
            if (!context.isFenced() && pkg.getArtifactUploadToken() != null
                    && !pkg.getArtifactUploadToken().isBlank()) {
                int iteration = pkg.getDataIterationIndex() > 0 ? pkg.getDataIterationIndex() : 1;
                String uploadToken = pkg.getArtifactUploadToken();

                Path failureScreenshotPath = failureScreenshotPathRef[0];
                if (failureScreenshotPath != null && Files.exists(failureScreenshotPath)) {
                    int scIndex = failedStepIndex != null ? failedStepIndex : 1;
                    uploadArtifactSafe(assignmentId, uploadToken, "STEP_FAILURE",
                            "screenshot-step-" + scIndex + "-" + iteration,
                            "step-" + scIndex + "-failure.png", "image/png",
                            failureScreenshotPath, null, scIndex, iteration, "FAILURE",
                            failedInvocationId, context);
                }
                if (tracePath != null && Files.exists(tracePath)) {
                    uploadArtifactSafe(assignmentId, uploadToken, "TRACE",
                            "trace-" + executionId + "-" + iteration,
                            "trace.zip", "application/zip",
                            tracePath, null, null, iteration, null, context);
                }
                if (consoleLogsJsonPath != null && Files.exists(consoleLogsJsonPath)) {
                    uploadArtifactSafe(assignmentId, uploadToken, "CONSOLE_LOG",
                            "console-logs-" + executionId + "-" + iteration,
                            "console-logs.json", "application/json",
                            consoleLogsJsonPath, computeSha256(consoleLogsJsonPath), null, iteration, null, context);
                } else if (consoleLogPath != null && Files.exists(consoleLogPath)) {
                    uploadArtifactSafe(assignmentId, uploadToken, "CONSOLE_LOG",
                            "console-" + executionId + "-" + iteration,
                            "console.log", "text/plain",
                            consoleLogPath, null, null, iteration, null, context);
                }

                if (recordVideo && !finalizedVideos.isEmpty() && videoDestDir != null) {
                    for (VideoArtifact video : finalizedVideos) {
                        if (context.isFenced()) {
                            break;
                        }
                        Path videoFile = videoDestDir.resolve(video.getFilename());
                        if (Files.exists(videoFile)) {
                            com.openautomate.dto.grid.ArtifactUploadResponseDto uploadResp = client.uploadArtifact(
                                    assignmentId,
                                    uploadToken,
                                    "VIDEO",
                                    "video-" + executionId + "-" + video.getFilename(),
                                    video.getFilename(),
                                    video.getContentType(),
                                    videoFile,
                                    video.getSha256Hash(),
                                    null,
                                    iteration,
                                    null
                            );
                            if (uploadResp != null) {
                                if ("FAILED".equalsIgnoreCase(uploadResp.getUploadStatus())
                                        && uploadResp.getMessage() != null
                                        && (uploadResp.getMessage().contains("fenced") || uploadResp.getMessage().contains("409"))) {
                                    log.warn("Assignment [{}] was fenced during video upload. Halting.", assignmentId);
                                    context.markFenced();
                                    break;
                                }
                            }
                            if (BrowserVideoManager.PRIMARY_VIDEO_FILENAME.equals(video.getFilename())) {
                                if (uploadResp == null || "FAILED".equalsIgnoreCase(uploadResp.getUploadStatus())) {
                                    videoUploadFailed = true;
                                    videoUploadError = uploadResp != null ? uploadResp.getMessage() : "Video upload failed";
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            if (failureScreenshotPathRef[0] != null) {
                try {
                    Files.deleteIfExists(failureScreenshotPathRef[0]);
                } catch (Exception ignored) {
                }
            }
            if (tracePath != null) {
                try {
                    Files.deleteIfExists(tracePath);
                } catch (Exception ignored) {
                }
            }
            if (consoleLogPath != null) {
                try {
                    Files.deleteIfExists(consoleLogPath);
                } catch (Exception ignored) {
                }
            }
            if (assignmentId != null) {
                try {
                    stagingManager.cleanAssignmentStaging(assignmentId);
                } catch (Exception ignored) {
                }
            }
        }

        // Apply failure precedence for video recording if mandatory
        if (recordVideo) {
            if (videoFinalizationEx != null || videoUploadFailed) {
                if (hadFailure) {
                    // Rule 1: Step failure takes precedence; original failure preserved
                    log.warn("Step failure takes precedence over video failure for assignment [{}]: finalizationEx={}, uploadFailed={}",
                            assignmentId, videoFinalizationEx != null ? videoFinalizationEx.getMessage() : "none", videoUploadFailed);
                } else {
                    // Rule 2: Passing steps transition to FAILED with ARTIFACT_FINALIZATION_FAILURE
                    hadFailure = true;
                    String videoError = videoFinalizationEx != null
                            ? "Video recording finalization failed: " + videoFinalizationEx.getMessage()
                            : "Video artifact upload failed: " + (videoUploadError != null ? videoUploadError : "Unknown error");
                    errorMessage = videoError;
                    failedStepIndex = !flowNodes.isEmpty() ? flowNodes.size() : 1;

                    StepFailureDetails failureDetails = new StepFailureDetails();
                    failureDetails.setErrorCategory("ARTIFACT_FINALIZATION_FAILURE");
                    failureDetails.setMessage(videoError);

                    if (!stepResults.isEmpty()) {
                        StepExecutionResult lastStep = stepResults.get(stepResults.size() - 1);
                        lastStep.setStatus(StepExecutionStatus.FAILED);
                        lastStep.setErrorMessage(videoError);
                        lastStep.setFailureDetails(failureDetails);
                    } else {
                        StepExecutionResult finalizationFailureResult = new StepExecutionResult(
                                UUID.randomUUID().toString(),
                                1,
                                "Video Finalization",
                                ActionType.CLICK
                        );
                        finalizationFailureResult.setStatus(StepExecutionStatus.FAILED);
                        finalizationFailureResult.setErrorMessage(videoError);
                        finalizationFailureResult.setFailureDetails(failureDetails);
                        stepResults.add(finalizationFailureResult);
                    }
                }
            }
        }

        // 6. Submit Final Execution Result
        if (!context.isFenced()) {
            Instant endInstant = Instant.now();
            long duration = Math.max(0, System.currentTimeMillis() - startTime);

            String finalStatus;
            if (context.isCancellationRequested()) {
                finalStatus = "CANCELLED";
            } else if (hadError || (errorMessage != null && errorMessage.startsWith("Playwright Browser Error"))) {
                finalStatus = "ERROR";
            } else if (hadFailure) {
                finalStatus = "FAILED";
            } else {
                finalStatus = "PASSED";
            }

            submitCompletion(assignmentId, executionId, incarnationId, claimGeneration,
                    finalStatus, startInstant, endInstant, duration, failedStepIndex, failedInvocationId,
                    errorMessage, "CLEAN_EXIT", stepResults);

            if (telemetryExportService != null) {
                telemetryExportService.exportExecutionTraceAsync(
                        executionId, assignmentId, properties.getWorkerId(),
                        finalStatus, startInstant, endInstant, duration, stepResults, pkg.getTraceparent());
            }
        } else {
            log.warn("Skipping completion submission for assignment [{}] because worker was fenced.", assignmentId);
        }
    }

    private void streamInvocationProgress(String assignmentId, String executionId, String incarnationId,
            long claimGeneration, int dataIterationIndex,
            StepExecutionResult stepResult, ActiveAssignmentContext context) {
        int stepIndex = stepResult.getExecutionSeq() > 0 ? stepResult.getExecutionSeq() : stepResult.getStepIndex();
        AssignmentProgressRequestDto progReq = new AssignmentProgressRequestDto();
        progReq.setExecutionId(executionId);
        progReq.setWorkerIncarnationId(incarnationId);
        progReq.setClaimGeneration(claimGeneration);
        progReq.setStepIndex(stepIndex);
        progReq.setExecutionSeq(stepIndex);
        progReq.setDataIterationIndex(dataIterationIndex > 0 ? dataIterationIndex : 1);
        progReq.setInvocationId(stepResult.getInvocationId());
        progReq.setInvocationRevision(Math.max(1L, stepResult.getInvocationRevision()));
        progReq.setEventId(stepResult.getEventId() != null
                ? stepResult.getEventId()
                : UUID.randomUUID().toString());
        progReq.setAuthoredNodeId(stepResult.getAuthoredNodeId() != null
                ? stepResult.getAuthoredNodeId()
                : stepResult.getStepId());
        progReq.setParentInvocationId(stepResult.getParentInvocationId());
        progReq.setComponentId(stepResult.getComponentId());
        progReq.setExecutionPath(stepResult.getExecutionPath());
        progReq.setDepth(stepResult.getDepth());
        progReq.setNodeType(stepResult.getNodeType() != null ? stepResult.getNodeType().name() : "ACTION");
        progReq.setBranchKey(stepResult.getBranchKey());
        progReq.setLoopIteration(stepResult.getLoopIteration());
        progReq.setAttemptNumber(stepResult.getAttemptNumber());
        progReq.setSkipReason(stepResult.getSkipReason());
        progReq.setConditionOutcome(stepResult.getConditionOutcome());
        progReq.setConditionSummary(stepResult.getConditionSummary());
        progReq.setErrorCode(stepResult.getErrorCode());
        progReq.setStepId(stepResult.getStepId());
        progReq.setStepName(stepResult.getStepName());
        progReq.setAction(stepResult.getAction() != null ? stepResult.getAction().name() : null);
        progReq.setStatus(stepResult.getStatus() != null ? stepResult.getStatus().name() : "PASSED");
        progReq.setDurationMs(stepResult.getDurationMs());
        progReq.setResolvedObjectId(stepResult.getResolvedObjectId());
        progReq.setResolvedObjectName(stepResult.getResolvedObjectName());
        if (stepResult.getMatchedLocatorStrategy() != null) {
            progReq.setMatchedLocatorStrategy(stepResult.getMatchedLocatorStrategy().name());
        }
        progReq.setMatchedLocatorValue(stepResult.getMatchedLocatorValue());
        progReq.setErrorMessage(stepResult.getErrorMessage());
        progReq.setDiagnostic(stepResult.getDiagnostic());

        AssignmentProgressResponseDto progResp = client.reportAssignmentProgress(assignmentId, progReq);
        if (progResp != null) {
            if ("FENCED".equals(progResp.getMessage())) {
                log.warn("Assignment [{}] became fenced during progress telemetry for invocation {} (seq {}). Halting.",
                        assignmentId, stepResult.getInvocationId(), stepIndex);
                context.markFenced();
            }
            if (progResp.isCancellationRequested()) {
                log.info("Control Plane signalled cancellation for assignment [{}] at invocation {} (seq {}).",
                        assignmentId, stepResult.getInvocationId(), stepIndex);
                context.requestCancellation();
            }
        }
    }

    private void captureAndUploadStepScreenshot(
            BrowserSessionContext sessionContext,
            String assignmentId,
            String uploadToken,
            String artifactType,
            String phase,
            int stepIndex,
            int iterationIndex,
            String invocationId,
            boolean fullPage,
            ActiveAssignmentContext context) {
        if (sessionContext == null) {
            return;
        }
        Page currentActivePage = null;
        try {
            currentActivePage = sessionContext.getActivePage();
        } catch (Exception ignored) {
        }
        if (currentActivePage == null || currentActivePage.isClosed()) {
            return;
        }
        Path tempShot = null;
        try {
            String phaseLower = phase.toLowerCase();
            tempShot = Files.createTempFile("screenshot-" + phaseLower + "-step-" + stepIndex + "-", ".png");
            currentActivePage.screenshot(new Page.ScreenshotOptions()
                    .setPath(tempShot)
                    .setFullPage(fullPage));
            uploadArtifactSafe(
                    assignmentId,
                    uploadToken,
                    artifactType,
                    "screenshot-" + phaseLower + "-step-" + stepIndex + "-" + iterationIndex,
                    "step-" + stepIndex + "-" + phaseLower + ".png",
                    "image/png",
                    tempShot,
                    null,
                    stepIndex,
                    iterationIndex,
                    phase,
                    invocationId,
                    context);
        } catch (Exception ex) {
            log.warn("Failed to capture/upload {} screenshot for step {} in assignment [{}]: {}",
                    phase, stepIndex, assignmentId, ex.getMessage());
        } finally {
            if (tempShot != null) {
                try {
                    Files.deleteIfExists(tempShot);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void uploadArtifactSafe(String assignmentId, String uploadToken, String type,
            String idempotencyKey, String filename, String contentType,
            Path file, String sha256, Integer stepIndex,
            int iterationIndex, String phase, ActiveAssignmentContext context) {
        uploadArtifactSafe(assignmentId, uploadToken, type, idempotencyKey, filename, contentType,
                file, sha256, stepIndex, iterationIndex, phase, null, context);
    }

    private void uploadArtifactSafe(String assignmentId, String uploadToken, String type,
            String idempotencyKey, String filename, String contentType,
            Path file, String sha256, Integer stepIndex,
            int iterationIndex, String phase, String invocationId, ActiveAssignmentContext context) {
        if (uploadToken == null || uploadToken.isBlank() || file == null || !Files.exists(file)) {
            return;
        }
        try {
            com.openautomate.dto.grid.ArtifactUploadResponseDto resp = (invocationId != null && !invocationId.isBlank())
                    ? client.uploadArtifact(assignmentId, uploadToken, type, idempotencyKey,
                            filename, contentType, file, sha256, stepIndex, iterationIndex, phase, invocationId)
                    : client.uploadArtifact(assignmentId, uploadToken, type, idempotencyKey,
                            filename, contentType, file, sha256, stepIndex, iterationIndex, phase);
            if (resp != null && "FAILED".equalsIgnoreCase(resp.getUploadStatus())
                    && resp.getMessage() != null
                    && (resp.getMessage().contains("fenced") || resp.getMessage().contains("409"))) {
                log.warn("Assignment [{}] was fenced during upload of [{}]. Halting.", assignmentId, filename);
                if (context != null) {
                    context.markFenced();
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to upload artifact [{}] for assignment [{}]: {}", filename, assignmentId, ex.getMessage());
        }
    }

    private String computeSha256(Path file) {
        if (file == null || !Files.exists(file)) return null;
        try (InputStream is = Files.newInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int r;
            while ((r = is.read(buf)) != -1) {
                digest.update(buf, 0, r);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : digest.digest()) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            log.warn("Failed to compute SHA-256 for {}: {}", file, ex.getMessage());
            return null;
        }
    }

    private void submitCompletion(String assignmentId, String executionId, String incarnationId,
            long claimGeneration, String status, Instant startTime, Instant endTime,
            long durationMs, Integer failedStepIndex, String errorMessage,
            String cleanupStatus, List<StepExecutionResult> stepResults) {
        submitCompletion(assignmentId, executionId, incarnationId, claimGeneration, status,
                startTime, endTime, durationMs, failedStepIndex, null, errorMessage,
                cleanupStatus, stepResults);
    }

    private void submitCompletion(String assignmentId, String executionId, String incarnationId,
            long claimGeneration, String status, Instant startTime, Instant endTime,
            long durationMs, Integer failedStepIndex, String failedInvocationId, String errorMessage,
            String cleanupStatus, List<StepExecutionResult> stepResults) {
        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setExecutionId(executionId);
        compReq.setWorkerIncarnationId(incarnationId);
        compReq.setClaimGeneration(claimGeneration);
        compReq.setStatus(status);
        compReq.setStartTime(startTime);
        compReq.setEndTime(endTime);
        compReq.setDurationMs(durationMs);
        compReq.setFailedStepIndex(failedStepIndex);
        compReq.setFailedInvocationId(failedInvocationId);
        compReq.setErrorMessage(errorMessage);
        compReq.setCleanupStatus(cleanupStatus);
        compReq.setStepResults(stepResults);

        client.completeAssignment(assignmentId, compReq);
    }

    @PreDestroy
    public void shutdown() {
        executionThreadPool.shutdown();
        try {
            if (!executionThreadPool.awaitTermination(5, TimeUnit.SECONDS)) {
                executionThreadPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            executionThreadPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private boolean isSensitiveIteration(ExecutionAssignmentPackage pkg) {
        if (pkg == null)
            return false;
        if (pkg.getIterationVariables() != null) {
            for (String key : pkg.getIterationVariables().keySet()) {
                if (com.openautomate.service.data.VariableInterpolator.isSensitiveKey(key)) {
                    return true;
                }
            }
        }
        if (pkg.getTestCase() != null && pkg.getTestCase().getNodes() != null) {
            for (ActionNode step : TestNodeTreeWalker.collectActionNodes(pkg.getTestCase().getNodes())) {
                if (step.getSensitiveParameterKeys() != null && !step.getSensitiveParameterKeys().isEmpty()) {
                    return true;
                }
                if (step.getName() != null
                        && com.openautomate.service.data.VariableInterpolator.isSensitiveKey(step.getName())) {
                    return true;
                }
                if (step.getParameters() != null) {
                    for (Map.Entry<String, Object> param : step.getParameters().entrySet()) {
                        if (com.openautomate.service.data.VariableInterpolator.isSensitiveKey(param.getKey())) {
                            return true;
                        }
                        if (param.getValue() instanceof String valStr) {
                            if (valStr.toLowerCase().contains("password") || valStr.toLowerCase().contains("secret") || valStr.toLowerCase().contains("token")) {
                                return true;
                            }
                        }
                    }
                }
                if (step.getObjectId() != null && pkg.getTestObjects() != null) {
                    ExecutionAssignmentPackage.TestObjectPayloadDto objDto = pkg.getTestObjects().get(step.getObjectId());
                    if (objDto != null) {
                        if (objDto.getName() != null && objDto.getName().toLowerCase().contains("password")) {
                            return true;
                        }
                        if (objDto.getLocators() != null) {
                            for (ExecutionAssignmentPackage.LocatorPayloadDto loc : objDto.getLocators()) {
                                if (loc.getValue() != null && loc.getValue().toLowerCase().contains("password")) {
                                    return true;
                                }
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private void deleteDirectoryRecursively(Path path) {
        if (path == null || !Files.exists(path))
            return;
        try (var stream = Files.walk(path)) {
            stream.sorted(Comparator.reverseOrder())
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (Exception ignored) {
                        }
                    });
        } catch (Exception ignored) {
        }
    }
}
