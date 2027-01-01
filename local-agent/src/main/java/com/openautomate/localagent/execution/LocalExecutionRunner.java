package com.openautomate.localagent.execution;

import com.microsoft.playwright.*;
import com.openautomate.dto.grid.AssignmentCompleteRequestDto;
import com.openautomate.dto.grid.AssignmentProgressRequestDto;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.net.ControlPlaneException;
import com.openautomate.localagent.net.LocalAgentControlPlaneClient;
import com.openautomate.localagent.security.LocalAgentAuthSessionManager;
import com.openautomate.localagent.security.SecretMasker;
import com.openautomate.model.FrameAncestryEntry;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TargetScope;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.VideoArtifact;
import com.openautomate.model.flow.TestNode;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.BrowserVideoManager;
import com.openautomate.service.execution.ConsoleLogMasker;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.service.execution.flow.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Standalone Local Agent Playwright execution runner reusing execution-core's
 * StepExecutor and FlowExecutionEngine.
 */
@Component
public class LocalExecutionRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalExecutionRunner.class);

    private final LocalAgentProperties properties;
    private final LocalAgentControlPlaneClient client;
    private final LocalAgentAuthSessionManager authManager;
    private final ProcessTreeManager processTreeManager;
    private final StepExecutor stepExecutor;
    private final VariableInterpolator variableInterpolator;
    private final BrowserProvisioningService browserProvisioningService;

    public LocalExecutionRunner(
            LocalAgentProperties properties,
            LocalAgentControlPlaneClient client,
            LocalAgentAuthSessionManager authManager,
            ProcessTreeManager processTreeManager,
            StepExecutor stepExecutor,
            VariableInterpolator variableInterpolator) {
        this(properties, client, authManager, processTreeManager, stepExecutor, variableInterpolator,
                new BrowserProvisioningService(properties));
    }

    @Autowired
    public LocalExecutionRunner(
            LocalAgentProperties properties,
            LocalAgentControlPlaneClient client,
            LocalAgentAuthSessionManager authManager,
            ProcessTreeManager processTreeManager,
            StepExecutor stepExecutor,
            @Autowired(required = false) VariableInterpolator variableInterpolator,
            @Autowired(required = false) BrowserProvisioningService browserProvisioningService) {
        this.properties = properties;
        this.client = client;
        this.authManager = authManager;
        this.processTreeManager = processTreeManager;
        this.stepExecutor = stepExecutor;
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new VariableInterpolator();
        this.browserProvisioningService = browserProvisioningService != null
                ? browserProvisioningService
                : new BrowserProvisioningService(properties);
    }

    public void executeAssignment(ExecutionAssignmentPackage pkg, ActiveAssignmentContext context) {
        String workerId = authManager.getWorkerId();
        String incarnationId = authManager.getIncarnationId();
        String assignmentId = pkg.getAssignmentId();
        String executionId = pkg.getExecutionId();
        long claimGen = pkg.getClaimGeneration();
        context.setExecutionThread(Thread.currentThread());

        Path stagingDir = properties.resolveStagingDirectory().resolve(assignmentId);
        Path resourcesDir = stagingDir.resolve("resources");
        Playwright playwright = null;
        Browser browser = null;
        BrowserContext browserContext = null;
        AtomicReference<BrowserSessionContext> sessionCtxRef = new AtomicReference<>();

        try {
            Files.createDirectories(resourcesDir);

            // 1. Acknowledge receipt (/ack)
            String sessionToken = authManager.ensureAuthenticatedSession();
            client.acknowledgeAssignment(workerId, incarnationId, sessionToken, assignmentId, executionId, claimGen);

            if (context.isCancellationRequested()) {
                sendCancelAckSafely(workerId, incarnationId, context, "PRE_START_CANCELLED", "CANCELLED");
                return;
            }

            // 2. Confirm start handshake (/start) BEFORE launching local Playwright
            LocalAgentControlPlaneClient.StartResponse startResp = client.startAssignment(
                    workerId, incarnationId, sessionToken, assignmentId, executionId,
                    claimGen, UUID.randomUUID().toString());
            if (startResp == null || !startResp.isConfirmed()) {
                log.warn("Control Plane rejected /start for assignment={} execution={}; aborting without local execution.",
                        assignmentId, executionId);
                return;
            }
            context.markStarted();

            // 3. Resolve TestObjectResolver from assignment bundle
            TestObjectResolver objectResolver = buildObjectResolver(pkg);
            List<TestNode> flowNodes = (pkg.getTestCase() != null && pkg.getTestCase().getNodes() != null)
                    ? pkg.getTestCase().getNodes()
                    : Collections.emptyList();

            ExecutionAssignmentPackage.ExecutionConfigurationDto cfg = pkg.getExecutionConfiguration();
            BrowserEngine engine = resolveBrowserEngine(cfg);
            boolean headless = cfg != null ? cfg.isHeadless() : properties.isHeadless();
            int slowMoMs = cfg != null ? Math.max(0, cfg.getSlowMoMs()) : 0;
            int timeoutMs = (cfg != null && cfg.getTimeoutMs() > 0) ? cfg.getTimeoutMs() : 30000;
            boolean recordVideo = cfg != null && cfg.isRecordVideo();
            boolean captureConsole = cfg != null && cfg.isCaptureConsoleLogs();
            String traceMode = cfg != null && cfg.getTraceMode() != null ? cfg.getTraceMode() : "ON_FAILURE";

            // 4. Launch local Playwright browser and track child PIDs
            if ((properties.getBrowserExecutablePath() == null || properties.getBrowserExecutablePath().isBlank())
                    && (properties.getBrowserChannel() == null || properties.getBrowserChannel().isBlank())) {
                browserProvisioningService.ensureEngineReadyForExecution(engine);
            }
            Set<Long> baselinePids = processTreeManager.snapshotCurrentChildPids();
            playwright = Playwright.create();
            BrowserType browserType = engine.resolveBrowserType(playwright);
            BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                    .setHeadless(headless)
                    .setSlowMo(slowMoMs);
            if (properties.getBrowserChannel() != null && !properties.getBrowserChannel().isBlank()) {
                launchOptions.setChannel(properties.getBrowserChannel().trim());
            }
            if (properties.getBrowserExecutablePath() != null && !properties.getBrowserExecutablePath().isBlank()) {
                launchOptions.setExecutablePath(Paths.get(properties.getBrowserExecutablePath().trim()));
            }
            browser = browserType.launch(launchOptions);
            processTreeManager.registerNewChildren(assignmentId, baselinePids);

            Browser.NewContextOptions contextOptions = new Browser.NewContextOptions().setIgnoreHTTPSErrors(true);
            Path videoStagingDir = stagingDir.resolve("videos");
            if (recordVideo) {
                Files.createDirectories(videoStagingDir);
                contextOptions.setRecordVideoDir(videoStagingDir)
                        .setRecordVideoSize(BrowserVideoManager.CANONICAL_WIDTH, BrowserVideoManager.CANONICAL_HEIGHT);
            }
            browserContext = browser.newContext(contextOptions);
            browserContext.setDefaultTimeout(timeoutMs);

            boolean tracingActive = false;
            if (!"OFF".equalsIgnoreCase(traceMode)) {
                try {
                    browserContext.tracing().start(new Tracing.StartOptions()
                            .setScreenshots(true)
                            .setSnapshots(true)
                            .setSources(true));
                    tracingActive = true;
                } catch (Exception te) {
                    log.warn("Failed to start Playwright tracing for assignment={}: {}", assignmentId, te.getMessage());
                }
            }

            Page page = browserContext.newPage();
            List<String> consoleLogs = captureConsole ? Collections.synchronizedList(new ArrayList<>()) : null;
            if (consoleLogs != null) {
                page.onConsoleMessage(msg -> {
                    if (consoleLogs.size() < 1000) {
                        consoleLogs.add("[" + msg.type() + "] " + ConsoleLogMasker.mask(msg.text()));
                    }
                });
            }

            BrowserSessionContext sessionContext = new BrowserSessionContext(browserContext, page);
            long overallTestCaseTimeoutMs = com.openautomate.service.execution.flow.ExecutionTimeoutCalculator
                    .computeOverallTestCaseTimeoutMs(
                            cfg != null ? cfg.getExecutionTimeoutMs() : null,
                            timeoutMs,
                            flowNodes);
            sessionContext.setTestCaseDeadlineNano(System.nanoTime() + (overallTestCaseTimeoutMs * 1_000_000L));
            sessionCtxRef.set(sessionContext);
            final BrowserContext activeCtx = browserContext;
            context.setCancelHook(() -> {
                try {
                    activeCtx.close();
                } catch (Exception ignored) {
                }
                processTreeManager.terminateAssignmentProcessTree(assignmentId);
            });

            // 5. Execute flow nodes using execution-core FlowExecutionEngine
            ExecutionVariableStack varStack = new ExecutionVariableStack(pkg.getIterationVariables());
            ExecutionGuard guard = () -> context.isCancellationRequested() || Thread.currentThread().isInterrupted();
            FlowTelemetrySink sink = new FlowTelemetrySink() {
                @Override
                public void onInvocationStarted(StepExecutionResult startedEvent) {
                    emitStepEvent(startedEvent, 1L);
                }

                @Override
                public void onInvocationCompleted(StepExecutionResult terminalEvent) {
                    emitStepEvent(terminalEvent, 2L);
                }

                private void emitStepEvent(StepExecutionResult event, long revision) {
                    if (event == null) {
                        return;
                    }
                    try {
                        String tok = authManager.getSessionTokenOrNull();
                        if (tok == null) {
                            return;
                        }
                        int stepSeq = event.getExecutionSeq() > 0 ? event.getExecutionSeq() : event.getStepIndex();
                        int iterIdx = pkg.getDataIterationIndex() > 0 ? pkg.getDataIterationIndex() : 1;
                        AssignmentProgressRequestDto progressReq = new AssignmentProgressRequestDto();
                        progressReq.setExecutionId(executionId);
                        progressReq.setWorkerIncarnationId(incarnationId);
                        progressReq.setClaimGeneration(claimGen);
                        progressReq.setEventId(event.getEventId() != null ? event.getEventId() : UUID.randomUUID().toString());
                        progressReq.setInvocationRevision(Math.max(revision, event.getInvocationRevision()));
                        progressReq.setStepIndex(stepSeq);
                        progressReq.setExecutionSeq(stepSeq);
                        progressReq.setDataIterationIndex(iterIdx);
                        progressReq.setInvocationId(event.getInvocationId());
                        progressReq.setAuthoredNodeId(event.getAuthoredNodeId() != null ? event.getAuthoredNodeId() : event.getStepId());
                        progressReq.setParentInvocationId(event.getParentInvocationId());
                        progressReq.setComponentId(event.getComponentId());
                        progressReq.setExecutionPath(event.getExecutionPath());
                        progressReq.setDepth(event.getDepth());
                        progressReq.setNodeType(event.getNodeType() != null ? event.getNodeType().name() : "ACTION");
                        progressReq.setBranchKey(event.getBranchKey());
                        progressReq.setLoopIteration(event.getLoopIteration());
                        progressReq.setAttemptNumber(event.getAttemptNumber());
                        progressReq.setSkipReason(event.getSkipReason());
                        progressReq.setConditionOutcome(event.getConditionOutcome());
                        progressReq.setConditionSummary(event.getConditionSummary());
                        progressReq.setErrorCode(event.getErrorCode());
                        progressReq.setStepId(event.getStepId());
                        progressReq.setStepName(event.getStepName());
                        progressReq.setAction(event.getAction() != null ? event.getAction().name() : null);
                        progressReq.setStatus(event.getStatus() != null ? event.getStatus().name() : "RUNNING");
                        progressReq.setDurationMs(event.getDurationMs());
                        progressReq.setErrorMessage(SecretMasker.mask(event.getErrorMessage()));
                        progressReq.setResolvedObjectId(event.getResolvedObjectId());
                        progressReq.setResolvedObjectName(event.getResolvedObjectName());
                        if (event.getMatchedLocatorStrategy() != null) {
                            progressReq.setMatchedLocatorStrategy(event.getMatchedLocatorStrategy().name());
                        }
                        client.reportProgress(workerId, incarnationId, tok, assignmentId, progressReq);
                    } catch (Exception ex) {
                        log.debug("Progress telemetry failed for assignment={}: {}", assignmentId, ex.getMessage());
                    }
                }
            };

            final boolean fullPageShot = cfg != null && cfg.isFullPageScreenshot();
            final boolean shotBeforeStep = cfg != null && cfg.isScreenshotBeforeStep();
            final boolean shotAfterStep = cfg != null && cfg.isScreenshotAfterStep();
            final boolean shotOnFailure = cfg == null || cfg.isScreenshotOnFailure();
            final int iterationIdx = pkg.getDataIterationIndex() > 0 ? pkg.getDataIterationIndex() : 1;
            final boolean[] stepFailureShotCaptured = new boolean[]{false};

            ActionStepPreparer preparer = (interpolatedStep, nodeCtx) -> {
                if (guard.isFenced() || context.isCancellationRequested()) {
                    return null;
                }
                if (shotBeforeStep) {
                    captureAndUploadStepScreenshot(
                            sessionContext.getActivePage(),
                            stagingDir,
                            workerId,
                            incarnationId,
                            context,
                            "STEP_BEFORE",
                            "BEFORE",
                            nodeCtx.getExecutionSeq(),
                            iterationIdx,
                            nodeCtx.getInvocationId(),
                            fullPageShot);
                }
                return null;
            };

            ActionStepPostProcessor postProcessor = (interpolatedStep, stepResult, nodeCtx) -> {
                if (context.isCancellationRequested() || guard.isFenced()) {
                    return;
                }
                int stepSeq = nodeCtx.getExecutionSeq();
                boolean stepFailed = stepResult.getStatus() == StepExecutionStatus.FAILED
                        || stepResult.getStatus() == StepExecutionStatus.ERROR;
                if (stepFailed && shotOnFailure) {
                    if (captureAndUploadStepScreenshot(
                            sessionContext.getActivePage(),
                            stagingDir,
                            workerId,
                            incarnationId,
                            context,
                            "STEP_FAILURE",
                            "FAILURE",
                            stepSeq,
                            iterationIdx,
                            nodeCtx.getInvocationId(),
                            fullPageShot)) {
                        stepFailureShotCaptured[0] = true;
                    }
                } else if (!stepFailed && shotAfterStep) {
                    captureAndUploadStepScreenshot(
                            sessionContext.getActivePage(),
                            stagingDir,
                            workerId,
                            incarnationId,
                            context,
                            "STEP_AFTER",
                            "AFTER",
                            stepSeq,
                            iterationIdx,
                            nodeCtx.getInvocationId(),
                            fullPageShot);
                }
                if (stepResult.getDownloadArtifact() != null && stepResult.getStatus() == StepExecutionStatus.PASSED) {
                    try {
                        Path dlPath = sessionContext.getArtifactBaseDir()
                                .resolve(stepResult.getDownloadArtifact().getStorageKey()).normalize();
                        if (Files.isRegularFile(dlPath)) {
                            uploadArtifactIfPresent(workerId, incarnationId, context, "DOWNLOAD",
                                    dlPath, stepSeq, iterationIdx, null, nodeCtx.getInvocationId());
                        }
                    } catch (Exception de) {
                        log.debug("Download artifact upload failed for step {}: {}", stepSeq, de.getMessage());
                    }
                }
            };

            sessionContext.setExecutionTarget("PERSONAL_AGENT");
            sessionContext.setWorkerId(workerId);
            sessionContext.setTestCaseId(pkg.getTestCase() != null ? pkg.getTestCase().getId() : null);
            sessionContext.setObjectRevision(pkg.getObjectRevision());
            sessionContext.setSelfHealingEngine(new com.openautomate.service.execution.healing.SelfHealingEngine(
                    record -> {
                        var resp = client.publishHealingProposal(
                                workerId,
                                incarnationId,
                                authManager.ensureAuthenticatedSession(),
                                assignmentId,
                                com.openautomate.dto.grid.RemoteHealingProposalRequestDto.fromRecord(
                                        record, "PERSONAL_AGENT", workerId));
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
                    pkg.getDataIterationIndex(),
                    claimGen,
                    sessionContext,
                    objectResolver,
                    resourcesDir,
                    timeoutMs,
                    varStack,
                    Collections.emptyMap(),
                    guard,
                    sink,
                    preparer,
                    postProcessor,
                    Collections.emptyMap()
            );

            FlowExecutionEngine flowEngine = new FlowExecutionEngine(stepExecutor, variableInterpolator);
            long execStartMs = System.currentTimeMillis();
            FlowExecutionResult flowResult = flowEngine.execute(flowNodes, flowContext);
            long durationMs = Math.max(0L, System.currentTimeMillis() - execStartMs);

            // 6. Capture failure screenshot / trace / console log & upload artifacts
            boolean failedOrError = flowResult.getStatus() == FlowExecutionStatus.FAILED
                    || flowResult.getStatus() == FlowExecutionStatus.ERROR;
            if (failedOrError && shotOnFailure && !stepFailureShotCaptured[0] && !context.isCancellationRequested()) {
                try {
                    Path shot = stagingDir.resolve("failure-" + assignmentId + ".png");
                    Page active = sessionContext.getActivePage();
                    if (active != null && !active.isClosed()) {
                        active.screenshot(new Page.ScreenshotOptions().setPath(shot).setFullPage(fullPageShot));
                        uploadArtifactIfPresent(workerId, incarnationId, context, "SCREENSHOT", shot, null, iterationIdx);
                    }
                } catch (Exception se) {
                    log.debug("Failure screenshot capture failed: {}", se.getMessage());
                }
            }
            if (tracingActive) {
                boolean saveTrace = "ALL".equalsIgnoreCase(traceMode)
                        || "ON".equalsIgnoreCase(traceMode)
                        || "ALWAYS".equalsIgnoreCase(traceMode)
                        || ("ON_FAILURE".equalsIgnoreCase(traceMode) && failedOrError);
                try {
                    if (saveTrace && !context.isCancellationRequested()) {
                        Path tracePath = stagingDir.resolve("trace.zip");
                        browserContext.tracing().stop(new Tracing.StopOptions().setPath(tracePath));
                        uploadArtifactIfPresent(workerId, incarnationId, context, "TRACE", tracePath, null, pkg.getDataIterationIndex());
                    } else {
                        browserContext.tracing().stop();
                    }
                } catch (Exception te) {
                    log.warn("Trace finalization failed: {}", te.getMessage());
                }
            }

            // Close browser cleanly BEFORE finalizing videos/console logs or reporting completion
            closeBrowserQuietly(browserContext, browser, playwright);
            browserContext = null;
            browser = null;
            playwright = null;
            processTreeManager.terminateAssignmentProcessTree(assignmentId);

            if (recordVideo && !context.isCancellationRequested()) {
                try {
                    Path videoDestDir = stagingDir.resolve("final-videos");
                    List<VideoArtifact> finalizedVideos = sessionContext.finalizeVideos(videoDestDir);
                    for (VideoArtifact video : finalizedVideos) {
                        Path videoFile = videoDestDir.resolve(video.getFilename());
                        uploadArtifactIfPresent(workerId, incarnationId, context, "VIDEO", videoFile, null, pkg.getDataIterationIndex());
                    }
                } catch (Exception ve) {
                    log.warn("Video finalization/upload failed for assignment={}: {}", assignmentId, ve.getMessage());
                }
            }

            if (captureConsole && !context.isCancellationRequested()) {
                try {
                    Path logsDir = stagingDir.resolve("logs");
                    Path consoleJsonPath = sessionContext.saveConsoleLogArtifact(logsDir);
                    if (consoleJsonPath != null && Files.exists(consoleJsonPath)) {
                        uploadArtifactIfPresent(workerId, incarnationId, context, "CONSOLE_LOG", consoleJsonPath, null, pkg.getDataIterationIndex());
                    } else if (consoleLogs != null && !consoleLogs.isEmpty()) {
                        Path logFile = stagingDir.resolve("console-" + assignmentId + ".log");
                        Files.writeString(logFile, String.join("\n", consoleLogs), StandardCharsets.UTF_8);
                        uploadArtifactIfPresent(workerId, incarnationId, context, "CONSOLE_LOG", logFile, null, pkg.getDataIterationIndex());
                    }
                } catch (Exception ce) {
                    log.debug("Console log upload failed: {}", ce.getMessage());
                }
            }

            if (context.isCancellationRequested()) {
                sendCancelAckSafely(workerId, incarnationId, context, "CLEANED", "CANCELLED");
                return;
            }

            // 7. Report final execution completion (/complete)
            AssignmentCompleteRequestDto completeReq = new AssignmentCompleteRequestDto();
            completeReq.setExecutionId(executionId);
            completeReq.setWorkerIncarnationId(incarnationId);
            completeReq.setClaimGeneration(claimGen);
            completeReq.setStartTime(Instant.ofEpochMilli(execStartMs));
            completeReq.setEndTime(Instant.now());
            completeReq.setDurationMs(durationMs);
            completeReq.setCleanupStatus("CLEAN_EXIT");
            completeReq.setStatus(mapFinalStatus(flowResult.getStatus()));
            completeReq.setErrorMessage(SecretMasker.mask(flowResult.getErrorMessage()));
            if (flowResult.getInvocationResults() != null) {
                completeReq.setStepResults(flowResult.getInvocationResults());
            }

            String tok = authManager.ensureAuthenticatedSession();
            client.completeAssignment(workerId, incarnationId, tok, assignmentId, completeReq);
            log.info("Completed assignment={} execution={} status={} durationMs={}",
                    assignmentId, executionId, completeReq.getStatus(), durationMs);

        } catch (ControlPlaneException cpe) {
            if (cpe.isAuthInvalid()) {
                authManager.markAuthInvalidated();
            }
            log.error("Control Plane error for assignment={}: {}", assignmentId, cpe.getMessage());
        } catch (Throwable t) {
            log.error("Execution error for assignment={}: {}", assignmentId, SecretMasker.mask(t.getMessage()), t);
            closeBrowserQuietly(browserContext, browser, playwright);
            processTreeManager.terminateAssignmentProcessTree(assignmentId);
            if (context.isCancellationRequested()) {
                sendCancelAckSafely(workerId, incarnationId, context, "CLEANED", "CANCELLED");
            } else if (context.isStarted()) {
                try {
                    String tok = authManager.getSessionTokenOrNull();
                    if (tok != null) {
                        AssignmentCompleteRequestDto errReq = new AssignmentCompleteRequestDto();
                        errReq.setExecutionId(executionId);
                        errReq.setWorkerIncarnationId(incarnationId);
                        errReq.setClaimGeneration(claimGen);
                        errReq.setStatus("ERROR");
                        errReq.setCleanupStatus("CLEAN_EXIT");
                        errReq.setErrorMessage(SecretMasker.mask(t.getMessage()));
                        client.completeAssignment(workerId, incarnationId, tok, assignmentId, errReq);
                    }
                } catch (Exception ignored) {
                }
            }
        } finally {
            closeBrowserQuietly(browserContext, browser, playwright);
            processTreeManager.terminateAssignmentProcessTree(assignmentId);
            context.setExecutionThread(null);
            deleteDirectoryQuietly(stagingDir);
        }
    }

    private void sendCancelAckSafely(
            String workerId,
            String incarnationId,
            ActiveAssignmentContext context,
            String cleanupStatus,
            String outcome) {
        if (!context.markCancelAckSent()) {
            return;
        }
        try {
            client.cancelAck(
                    workerId,
                    incarnationId,
                    authManager.getSessionTokenOrNull(),
                    context.getCancelAckToken(),
                    context.getAssignmentId(),
                    context.getExecutionId(),
                    context.getClaimGeneration(),
                    cleanupStatus,
                    outcome);
        } catch (Exception e) {
            log.warn("Failed to send /cancel-ack for assignment={}: {}", context.getAssignmentId(), e.getMessage());
        }
    }

    private boolean captureAndUploadStepScreenshot(
            Page activePage,
            Path stagingDir,
            String workerId,
            String incarnationId,
            ActiveAssignmentContext context,
            String artifactType,
            String phase,
            int stepIndex,
            int iterationIndex,
            String invocationId,
            boolean fullPage) {
        if (activePage == null || activePage.isClosed() || context.getUploadToken() == null) {
            return false;
        }
        try {
            Path shotsDir = stagingDir.resolve("screenshots");
            Files.createDirectories(shotsDir);
            Path shotFile = shotsDir.resolve("step-" + stepIndex + "-" + phase.toLowerCase(Locale.ROOT) + ".png");
            activePage.screenshot(new Page.ScreenshotOptions().setPath(shotFile).setFullPage(fullPage));
            uploadArtifactIfPresent(workerId, incarnationId, context, artifactType, shotFile,
                    stepIndex, iterationIndex, phase, invocationId);
            return true;
        } catch (Exception e) {
            log.debug("Step screenshot capture failed (type={}, step={}): {}", artifactType, stepIndex, e.getMessage());
            return false;
        }
    }

    private void uploadArtifactIfPresent(
            String workerId,
            String incarnationId,
            ActiveAssignmentContext context,
            String type,
            Path file,
            Integer stepIndex,
            Integer iterationIndex) {
        uploadArtifactIfPresent(workerId, incarnationId, context, type, file, stepIndex, iterationIndex, "EXECUTION", null);
    }

    private void uploadArtifactIfPresent(
            String workerId,
            String incarnationId,
            ActiveAssignmentContext context,
            String type,
            Path file,
            Integer stepIndex,
            Integer iterationIndex,
            String phase,
            String invocationId) {
        if (file == null || !Files.exists(file) || context.getUploadToken() == null) {
            return;
        }
        try {
            String tok = authManager.getSessionTokenOrNull();
            if (tok == null) {
                return;
            }
            String idemp = context.getAssignmentId() + "-" + type
                    + (stepIndex != null ? "-s" + stepIndex : "")
                    + (phase != null ? "-" + phase : "");
            client.uploadArtifact(workerId, incarnationId, tok, context.getAssignmentId(),
                    context.getUploadToken(), type, idemp,
                    file, stepIndex, iterationIndex, phase, invocationId);
        } catch (Exception e) {
            log.warn("Artifact upload failed (type={}, assignment={}): {}", type, context.getAssignmentId(), e.getMessage());
        }
    }

    public TestObjectResolver buildObjectResolver(ExecutionAssignmentPackage pkg) {
        Map<String, ExecutionAssignmentPackage.TestObjectPayloadDto> raw = pkg.getTestObjects();
        return objectId -> {
            if (raw == null) {
                return null;
            }
            ExecutionAssignmentPackage.TestObjectPayloadDto dto = raw.get(objectId);
            if (dto == null) {
                return null;
            }
            TestObject obj = new TestObject(dto.getId(), dto.getName(), Collections.emptyList());
            obj.setSchemaVersion(dto.getSchemaVersion() != null ? dto.getSchemaVersion() : TestObject.SCHEMA_VERSION_2_0);
            try {
                obj.setTargetScope(dto.getTargetScope() != null
                        ? TargetScope.valueOf(dto.getTargetScope())
                        : TargetScope.ROOT_DOCUMENT);
            } catch (Exception e) {
                obj.setTargetScope(TargetScope.ROOT_DOCUMENT);
            }
            obj.setIframeContainer(dto.isIframeContainer());
            if (dto.getFrameAncestry() != null && !dto.getFrameAncestry().isEmpty()) {
                List<FrameAncestryEntry> ancestryList = new ArrayList<>();
                for (ExecutionAssignmentPackage.FrameAncestryPayloadDto ancDto : dto.getFrameAncestry()) {
                    List<TestObjectLocator> ancLocators = new ArrayList<>();
                    if (ancDto.getLocators() != null) {
                        for (ExecutionAssignmentPackage.LocatorPayloadDto locDto : ancDto.getLocators()) {
                            try {
                                ancLocators.add(new TestObjectLocator(
                                        null,
                                        LocatorStrategy.valueOf(locDto.getStrategy()),
                                        locDto.getValue(),
                                        locDto.getPriority(),
                                        locDto.isEnabled(),
                                        locDto.getExact()));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                    ancestryList.add(new FrameAncestryEntry(
                            ancDto.getLevel(), ancDto.getFrameName(), ancDto.getExpectedUrlPattern(), ancLocators));
                }
                obj.setFrameAncestry(ancestryList);
            }
            List<TestObjectLocator> locators = new ArrayList<>();
            if (dto.getLocators() != null) {
                for (ExecutionAssignmentPackage.LocatorPayloadDto l : dto.getLocators()) {
                    try {
                        locators.add(new TestObjectLocator(
                                null,
                                LocatorStrategy.valueOf(l.getStrategy()),
                                l.getValue(),
                                l.getPriority(),
                                l.isEnabled(),
                                l.getExact()));
                    } catch (Exception ignored) {
                    }
                }
            }
            obj.setLocators(locators);
            return obj;
        };
    }

    private BrowserEngine resolveBrowserEngine(ExecutionAssignmentPackage.ExecutionConfigurationDto cfg) {
        if (cfg == null || cfg.getBrowserEngine() == null || cfg.getBrowserEngine().isBlank()) {
            return BrowserEngine.CHROMIUM;
        }
        try {
            return BrowserEngine.valueOf(cfg.getBrowserEngine().trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return BrowserEngine.CHROMIUM;
        }
    }

    private String mapFinalStatus(FlowExecutionStatus status) {
        if (status == null) {
            return "ERROR";
        }
        return switch (status) {
            case PASSED -> "PASSED";
            case FAILED -> "FAILED";
            case CANCELLED -> "CANCELLED";
            case ERROR -> "ERROR";
        };
    }

    private void closeBrowserQuietly(BrowserContext ctx, Browser browser, Playwright playwright) {
        if (ctx != null) {
            try { ctx.close(); } catch (Exception ignored) {}
        }
        if (browser != null) {
            try { browser.close(); } catch (Exception ignored) {}
        }
        if (playwright != null) {
            try { playwright.close(); } catch (Exception ignored) {}
        }
    }

    private void deleteDirectoryQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) {}
            });
        } catch (IOException ignored) {
        }
    }
}
