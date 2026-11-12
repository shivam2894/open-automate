package com.openautomate.worker.execution;

import com.microsoft.playwright.*;
import com.openautomate.dto.grid.AssignmentCompleteRequestDto;
import com.openautomate.dto.grid.AssignmentProgressRequestDto;
import com.openautomate.dto.grid.AssignmentProgressResponseDto;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.model.*;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.worker.WorkerLifecycleManager.ActiveAssignmentContext;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.openautomate.worker.telemetry.WorkerTelemetryExportService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Autonomous Playwright test runner executing assigned test cases on the remote worker host.
 * Uses shared execution-core StepExecutor, enforces generation fencing on progress telemetry,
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

    public RemoteExecutionRunner(WorkerControlPlaneClient client,
                                 WorkerProperties properties,
                                 StepExecutor stepExecutor,
                                 VariableInterpolator variableInterpolator) {
        this(client, properties, stepExecutor, variableInterpolator, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public RemoteExecutionRunner(WorkerControlPlaneClient client,
                                 WorkerProperties properties,
                                 StepExecutor stepExecutor,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) VariableInterpolator variableInterpolator,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) WorkerTelemetryExportService telemetryExportService) {
        this.client = client;
        this.properties = properties;
        this.stepExecutor = stepExecutor;
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new VariableInterpolator();
        this.telemetryExportService = telemetryExportService;
        int maxConcurrency = Math.max(1, properties.getMaxConcurrency());
        this.executionThreadPool = Executors.newFixedThreadPool(maxConcurrency, r -> {
            Thread t = new Thread(r, "worker-exec-thread");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Executes an acknowledged assignment asynchronously on the worker execution thread pool.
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
                        log.warn("Error running onFinished callback for assignment [{}]: {}", pkg.getAssignmentId(), e.getMessage());
                    }
                }
            }
        }, executionThreadPool);
    }

    private void executeAssignment(ExecutionAssignmentPackage pkg, ActiveAssignmentContext context) {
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
                    "ERROR", startInstant, Instant.now(), 0, null, "Invalid assignment payload: missing testCase or configuration",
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
            if (objectId == null || objectMap == null) return null;
            ExecutionAssignmentPackage.TestObjectPayloadDto dto = objectMap.get(objectId);
            if (dto == null) return null;
            TestObject obj = new TestObject();
            obj.setId(dto.getId());
            obj.setName(dto.getName());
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
                                locDto.getExact()
                        ));
                    } catch (Exception ignored) {}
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
        List<ExecutionAssignmentPackage.TestStepPayloadDto> stepDtos = (pkg.getTestCase() != null && pkg.getTestCase().getSteps() != null)
                ? pkg.getTestCase().getSteps() : Collections.emptyList();
        boolean hadFailure = false;
        Integer failedStepIndex = null;
        String errorMessage = null;
        int timeoutMs = pkg.getExecutionConfiguration().getTimeoutMs() > 0 ? pkg.getExecutionConfiguration().getTimeoutMs() : 30000;

        Path failureScreenshotPath = null;
        Path tracePath = null;
        Path consoleLogPath = null;
        boolean tracingActive = false;
        List<String> consoleLogs = properties.getArtifacts().isConsoleLogsEnabled()
                ? Collections.synchronizedList(new ArrayList<>())
                : null;

        try {
            playwright = Playwright.create();
            BrowserType browserType = engine.resolveBrowserType(playwright);
            BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                    .setHeadless(pkg.getExecutionConfiguration().isHeadless())
                    .setSlowMo(pkg.getExecutionConfiguration().getSlowMoMs());
            browser = browserType.launch(launchOptions);
            browserContext = browser.newContext();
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
                    log.warn("Failed to start Playwright tracing for assignment [{}]: {}", assignmentId, te.getMessage());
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
            cancelHook = () -> {
                try {
                    log.info("Interrupting in-flight browser execution for cancelled assignment [{}]", assignmentId);
                    if (activePage != null) {
                        activePage.close();
                    }
                } catch (Exception ignored) {}
            };
            context.addCancellationListener(cancelHook);

            // 5a. Correlated Execution-Start Handshake Protocol (§4.2, §4.3)
            // Playwright Browser & BrowserContext are initialized, but ZERO external browser actions have been performed.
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
                    com.openautomate.worker.net.dto.AssignmentStartRequest startReq =
                            new com.openautomate.worker.net.dto.AssignmentStartRequest(
                                    startCorrelationId,
                                    executionId,
                                    incarnationId,
                                    claimGeneration
                            );

                    // Execute request asynchronously with hard remaining-deadline timeout and active cancellation
                    CompletableFuture<com.openautomate.worker.net.dto.AssignmentStartResponse> reqFuture =
                            CompletableFuture.supplyAsync(() -> {
                                com.openautomate.worker.net.dto.AssignmentStartResponse r =
                                        client.confirmStart(assignmentId, startReq, requestTimeout);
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
                        log.warn("Start confirmation request remained pending beyond remaining deadline ({}ms) for assignment [{}]; request cancelled",
                                remainingMs, assignmentId);
                        break;
                    } catch (Exception ex) {
                        reqFuture.cancel(true);
                        log.warn("Execution start confirmation attempt {} failed for assignment [{}]: {}",
                                attempt, assignmentId, ex.getMessage());
                    }

                    // Exact boundary deadline check (>= deadline): reject if response arrived at or after deadline
                    if (clock.millis() >= startConfirmationDeadline) {
                        log.warn("Start confirmation received at or after overall deadline ({}ms >= {}ms) for assignment [{}]; rejecting late confirmation",
                                clock.millis(), startConfirmationDeadline, assignmentId);
                        startConfirmed = false;
                        break;
                    }

                    if (startResp != null && startResp.isConfirmed()) {
                        startConfirmed = true;
                        log.info("Execution start confirmed by Control Plane for assignment [{}] on attempt {}", assignmentId, attempt);
                        break;
                    } else {
                        log.warn("Execution start confirmation rejected on attempt {} for assignment [{}]", attempt, assignmentId);
                    }
                } catch (Exception ex) {
                    log.warn("Execution start confirmation attempt {} failed for assignment [{}]: {}", attempt, assignmentId, ex.getMessage());
                }

                if (attempt < maxAttempts && startBackoffMs > 0) {
                    long remainingBeforeSleep = startConfirmationDeadline - clock.millis();
                    if (remainingBeforeSleep <= 0) {
                        log.warn("Start confirmation deadline reached during backoff window for assignment [{}]", assignmentId);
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
                    log.info("Assignment [{}] cancelled before start confirmation completed. Marking as CANCELLED.", assignmentId);
                    hadFailure = true;
                    errorMessage = "Execution cancelled by user";
                } else {
                    log.error("Execution start confirmation was unresolved or rejected after {} attempts for assignment [{}]. Entering Defensive Abort.",
                            maxAttempts, assignmentId);
                    if (page != null && !page.isClosed()) {
                        try { page.close(); } catch (Exception ignored) {}
                    }
                    if (browserContext != null) {
                        try { browserContext.close(); } catch (Exception ignored) {}
                    }
                    if (browser != null) {
                        try { browser.close(); } catch (Exception ignored) {}
                    }
                    if (playwright != null) {
                        try { playwright.close(); } catch (Exception ignored) {}
                    }
                    client.rejectAssignment(assignmentId, new com.openautomate.worker.net.dto.AssignmentRejectRequest(
                            properties.getWorkerId(),
                            incarnationId,
                            assignmentId,
                            executionId,
                            claimGeneration,
                            "START_CONFIRMATION_TIMEOUT",
                            true
                    ));
                    return;
                }
            }

            Map<String, String> rowVariables = pkg.getIterationVariables();

            for (int i = 0; i < stepDtos.size(); i++) {
                ExecutionAssignmentPackage.TestStepPayloadDto stepDto = stepDtos.get(i);
                int stepIndex = i + 1;

                // Fencing & Cancellation checks before step
                if (context.isFenced()) {
                    log.warn("Assignment [{}] execution fenced out before step {}. Aborting.", assignmentId, stepIndex);
                    break;
                }

                if (context.isCancellationRequested()) {
                    log.info("Assignment [{}] execution cancelled before step {}. Marking remaining skipped.", assignmentId, stepIndex);
                    for (int j = i; j < stepDtos.size(); j++) {
                        ExecutionAssignmentPackage.TestStepPayloadDto rem = stepDtos.get(j);
                        ActionType remAction = rem.getAction() != null ? ActionType.valueOf(rem.getAction()) : ActionType.CLICK;
                        StepExecutionResult skipped = new StepExecutionResult(rem.getId(), j + 1, rem.getName(), remAction);
                        skipped.setStatus(StepExecutionStatus.SKIPPED);
                        skipped.setDurationMs(0);
                        skipped.setClaimGeneration(claimGeneration);
                        stepResults.add(skipped);
                    }
                    break;
                }

                if (hadFailure) {
                    ActionType stepAction = stepDto.getAction() != null ? ActionType.valueOf(stepDto.getAction()) : ActionType.CLICK;
                    StepExecutionResult skipped = new StepExecutionResult(stepDto.getId(), stepIndex, stepDto.getName(), stepAction);
                    skipped.setStatus(StepExecutionStatus.SKIPPED);
                    skipped.setDurationMs(0);
                    skipped.setClaimGeneration(claimGeneration);
                    stepResults.add(skipped);
                    continue;
                }

                // Build model TestStep
                ActionType action = stepDto.getAction() != null ? ActionType.valueOf(stepDto.getAction()) : ActionType.CLICK;
                Map<String, Object> params = new LinkedHashMap<>();
                if (stepDto.getParameters() != null && !stepDto.getParameters().isEmpty()) {
                    params.putAll(stepDto.getParameters());
                }
                if (stepDto.getTargetUrl() != null && !params.containsKey("url")) {
                    params.put("url", stepDto.getTargetUrl());
                }
                if (stepDto.getInputText() != null && !params.containsKey("text")) {
                    params.put("text", stepDto.getInputText());
                }

                TestStep rawStep = new TestStep(stepDto.getId(), stepDto.getName(), action, stepDto.getTargetObjectId(), params);
                TestStep step = (rowVariables != null && !rowVariables.isEmpty() && variableInterpolator != null)
                        ? variableInterpolator.interpolateStep(rawStep, rowVariables, null)
                        : rawStep;

                // Execute step via shared StepExecutor
                StepExecutionResult stepResult = stepExecutor.executeStep(page, pkg.getProjectId(), step, stepIndex, timeoutMs, objectResolver);
                stepResult.setClaimGeneration(claimGeneration);
                stepResults.add(stepResult);

                // Stream step progress telemetry to Control Plane
                AssignmentProgressRequestDto progReq = new AssignmentProgressRequestDto();
                progReq.setExecutionId(executionId);
                progReq.setWorkerIncarnationId(incarnationId);
                progReq.setClaimGeneration(claimGeneration);
                progReq.setStepIndex(stepIndex);
                progReq.setDataIterationIndex(pkg.getDataIterationIndex() > 0 ? pkg.getDataIterationIndex() : 1);
                progReq.setEventId(executionId + "-" + claimGeneration + "-" + progReq.getDataIterationIndex() + "-" + stepIndex);
                progReq.setStepId(step.getId());
                progReq.setStepName(step.getName());
                progReq.setAction(step.getAction() != null ? step.getAction().name() : null);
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
                        log.warn("Assignment [{}] became fenced during progress telemetry for step {}. Halting.", assignmentId, stepIndex);
                        context.markFenced();
                        break;
                    }
                    if (progResp.isCancellationRequested()) {
                        log.info("Control Plane signalled cancellation for assignment [{}] at step {}.", assignmentId, stepIndex);
                        context.requestCancellation();
                    }
                }

                if (stepResult.getStatus() == StepExecutionStatus.FAILED || stepResult.getStatus() == StepExecutionStatus.ERROR) {
                    hadFailure = true;
                    failedStepIndex = stepIndex;
                    errorMessage = stepResult.getErrorMessage();

                    if (failureScreenshotPath == null && properties.getArtifacts().isScreenshotsEnabled()
                            && pkg.getExecutionConfiguration().isScreenshotOnFailure() && page != null && !page.isClosed()) {
                        try {
                            failureScreenshotPath = Files.createTempFile("screenshot-failure-step-" + stepIndex + "-", ".png");
                            page.screenshot(new Page.ScreenshotOptions()
                                    .setPath(failureScreenshotPath)
                                    .setFullPage(pkg.getExecutionConfiguration().isFullPageScreenshot()));
                        } catch (Exception se) {
                            log.warn("Failed to capture failure screenshot for step {} in assignment [{}]: {}", stepIndex, assignmentId, se.getMessage());
                            if (failureScreenshotPath != null) {
                                try { Files.deleteIfExists(failureScreenshotPath); } catch (Exception ignored) {}
                                failureScreenshotPath = null;
                            }
                        }
                    }
                }
            }

        } catch (PlaywrightException pe) {
            if (context.isCancellationRequested()) {
                log.info("Playwright operation aborted due to active cancellation for assignment [{}]: {}", assignmentId, pe.getMessage());
            } else {
                log.error("Playwright browser error on worker during assignment [{}]: {}", assignmentId, pe.getMessage(), pe);
                hadFailure = true;
                errorMessage = "Playwright Browser Error: " + pe.getMessage();
                if (failureScreenshotPath == null && properties.getArtifacts().isScreenshotsEnabled() && page != null && !page.isClosed()) {
                    try {
                        failureScreenshotPath = Files.createTempFile("screenshot-error-", ".png");
                        page.screenshot(new Page.ScreenshotOptions().setPath(failureScreenshotPath));
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception ex) {
            if (context.isCancellationRequested()) {
                log.info("Execution aborted due to active cancellation for assignment [{}]: {}", assignmentId, ex.getMessage());
            } else {
                log.error("Execution error on worker during assignment [{}]: {}", assignmentId, ex.getMessage(), ex);
                hadFailure = true;
                errorMessage = "Execution Error: " + ex.getMessage();
                if (failureScreenshotPath == null && properties.getArtifacts().isScreenshotsEnabled() && page != null && !page.isClosed()) {
                    try {
                        failureScreenshotPath = Files.createTempFile("screenshot-error-", ".png");
                        page.screenshot(new Page.ScreenshotOptions().setPath(failureScreenshotPath));
                    } catch (Exception ignored) {}
                }
            }
        } finally {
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
                boolean shouldSaveTrace = "ON".equalsIgnoreCase(traceMode) || (hadFailure && !"OFF".equalsIgnoreCase(traceMode));
                if (shouldSaveTrace) {
                    try {
                        tracePath = Files.createTempFile("trace-" + executionId + "-", ".zip");
                        browserContext.tracing().stop(new com.microsoft.playwright.Tracing.StopOptions().setPath(tracePath));
                    } catch (Exception te) {
                        log.warn("Failed to save Playwright trace for assignment [{}]: {}", assignmentId, te.getMessage());
                        if (tracePath != null) {
                            try { Files.deleteIfExists(tracePath); } catch (Exception ignored) {}
                            tracePath = null;
                        }
                    }
                } else {
                    try {
                        browserContext.tracing().stop();
                    } catch (Exception ignored) {}
                }
            }
            // Guaranteed cleanup of Playwright resources
            if (page != null) {
                try { page.close(); } catch (Exception ignored) {}
            }
            if (browserContext != null) {
                try { browserContext.close(); } catch (Exception ignored) {}
            }
            if (browser != null) {
                try { browser.close(); } catch (Exception ignored) {}
            }
            if (playwright != null) {
                try { playwright.close(); } catch (Exception ignored) {}
            }
        }

        // Fill in remaining steps as SKIPPED if cancelled during execution
        if (context.isCancellationRequested()) {
            int executedCount = stepResults.size();
            for (int j = executedCount; j < stepDtos.size(); j++) {
                ExecutionAssignmentPackage.TestStepPayloadDto rem = stepDtos.get(j);
                ActionType remAction = rem.getAction() != null ? ActionType.valueOf(rem.getAction()) : ActionType.CLICK;
                StepExecutionResult skipped = new StepExecutionResult(rem.getId(), j + 1, rem.getName(), remAction);
                skipped.setStatus(StepExecutionStatus.SKIPPED);
                skipped.setDurationMs(0);
                skipped.setClaimGeneration(claimGeneration);
                skipped.setDataIterationIndex(pkg.getDataIterationIndex() > 0 ? pkg.getDataIterationIndex() : 1);
                stepResults.add(skipped);
            }
        }

        // Stream diagnostic execution artifacts to Control Plane
        try {
            if (!context.isFenced() && pkg.getArtifactUploadToken() != null && !pkg.getArtifactUploadToken().isBlank()) {
                int iteration = pkg.getDataIterationIndex() > 0 ? pkg.getDataIterationIndex() : 1;
                String uploadToken = pkg.getArtifactUploadToken();

                if (failureScreenshotPath != null && Files.exists(failureScreenshotPath)) {
                    int scIndex = failedStepIndex != null ? failedStepIndex : 1;
                    uploadArtifactSafe(assignmentId, uploadToken, "STEP_FAILURE",
                            "screenshot-step-" + scIndex + "-" + iteration,
                            "step-" + scIndex + "-failure.png", "image/png",
                            failureScreenshotPath, null, scIndex, iteration, "FAILURE");
                }
                if (tracePath != null && Files.exists(tracePath)) {
                    uploadArtifactSafe(assignmentId, uploadToken, "TRACE",
                            "trace-" + executionId + "-" + iteration,
                            "trace.zip", "application/zip",
                            tracePath, null, null, iteration, null);
                }
                if (consoleLogPath != null && Files.exists(consoleLogPath)) {
                    uploadArtifactSafe(assignmentId, uploadToken, "CONSOLE_LOG",
                            "console-" + executionId + "-" + iteration,
                            "console.log", "text/plain",
                            consoleLogPath, null, null, iteration, null);
                }
            }
        } finally {
            if (failureScreenshotPath != null) {
                try { Files.deleteIfExists(failureScreenshotPath); } catch (Exception ignored) {}
            }
            if (tracePath != null) {
                try { Files.deleteIfExists(tracePath); } catch (Exception ignored) {}
            }
            if (consoleLogPath != null) {
                try { Files.deleteIfExists(consoleLogPath); } catch (Exception ignored) {}
            }
        }

        // 6. Submit Final Execution Result
        if (!context.isFenced()) {
            Instant endInstant = Instant.now();
            long duration = Math.max(0, System.currentTimeMillis() - startTime);

            String finalStatus;
            if (context.isCancellationRequested()) {
                finalStatus = "CANCELLED";
            } else if (hadFailure) {
                finalStatus = (errorMessage != null && errorMessage.startsWith("Playwright Browser Error")) ? "ERROR" : "FAILED";
            } else {
                finalStatus = "PASSED";
            }

            submitCompletion(assignmentId, executionId, incarnationId, claimGeneration,
                    finalStatus, startInstant, endInstant, duration, failedStepIndex, errorMessage,
                    "CLEAN_EXIT", stepResults);

            if (telemetryExportService != null) {
                telemetryExportService.exportExecutionTraceAsync(
                        executionId, assignmentId, properties.getWorkerId(),
                        finalStatus, startInstant, endInstant, duration, stepResults
                );
            }
        } else {
            log.warn("Skipping completion submission for assignment [{}] because worker was fenced.", assignmentId);
        }
    }

    private void uploadArtifactSafe(String assignmentId, String uploadToken, String type,
                                    String idempotencyKey, String filename, String contentType,
                                    Path file, String sha256, Integer stepIndex,
                                    int iterationIndex, String phase) {
        if (uploadToken == null || uploadToken.isBlank() || file == null || !Files.exists(file)) {
            return;
        }
        try {
            client.uploadArtifact(assignmentId, uploadToken, type, idempotencyKey,
                    filename, contentType, file, sha256, stepIndex, iterationIndex, phase);
        } catch (Exception ex) {
            log.warn("Failed to upload artifact [{}] for assignment [{}]: {}", filename, assignmentId, ex.getMessage());
        }
    }

    private void submitCompletion(String assignmentId, String executionId, String incarnationId,
                                  long claimGeneration, String status, Instant startTime, Instant endTime,
                                  long durationMs, Integer failedStepIndex, String errorMessage,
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
}

