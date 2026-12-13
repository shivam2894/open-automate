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
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.BrowserEngine;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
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
                        AssignmentProgressRequestDto progressReq = new AssignmentProgressRequestDto();
                        progressReq.setExecutionId(executionId);
                        progressReq.setWorkerIncarnationId(incarnationId);
                        progressReq.setClaimGeneration(claimGen);
                        progressReq.setEventId(UUID.randomUUID().toString());
                        progressReq.setInvocationRevision(revision);
                        progressReq.setStepIndex(event.getStepIndex());
                        progressReq.setExecutionSeq(context.nextProgressSequence());
                        progressReq.setInvocationId(event.getInvocationId());
                        progressReq.setStepName(event.getStepName());
                        progressReq.setStatus(event.getStatus() != null ? event.getStatus().name() : "RUNNING");
                        progressReq.setDurationMs(event.getDurationMs());
                        progressReq.setErrorMessage(SecretMasker.mask(event.getErrorMessage()));
                        client.reportProgress(workerId, incarnationId, tok, assignmentId, progressReq);
                    } catch (Exception ex) {
                        log.debug("Progress telemetry failed for assignment={}: {}", assignmentId, ex.getMessage());
                    }
                }
            };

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
                    null,
                    null,
                    Collections.emptyMap()
            );

            FlowExecutionEngine flowEngine = new FlowExecutionEngine(stepExecutor, variableInterpolator);
            long execStartMs = System.currentTimeMillis();
            FlowExecutionResult flowResult = flowEngine.execute(flowNodes, flowContext);
            long durationMs = Math.max(0L, System.currentTimeMillis() - execStartMs);

            // 6. Capture failure screenshot / trace / console log & upload artifacts
            boolean failedOrError = flowResult.getStatus() == FlowExecutionStatus.FAILED
                    || flowResult.getStatus() == FlowExecutionStatus.ERROR;
            if (failedOrError && cfg != null && cfg.isScreenshotOnFailure() && !context.isCancellationRequested()) {
                try {
                    Path shot = stagingDir.resolve("failure-" + assignmentId + ".png");
                    page.screenshot(new Page.ScreenshotOptions().setPath(shot).setFullPage(cfg.isFullPageScreenshot()));
                    uploadArtifactIfPresent(workerId, incarnationId, context, "SCREENSHOT", shot, null, pkg.getDataIterationIndex());
                } catch (Exception se) {
                    log.debug("Failure screenshot capture failed: {}", se.getMessage());
                }
            }
            if (tracingActive) {
                boolean saveTrace = "ON".equalsIgnoreCase(traceMode) || ("ON_FAILURE".equalsIgnoreCase(traceMode) && failedOrError);
                try {
                    if (saveTrace && !context.isCancellationRequested()) {
                        Path tracePath = stagingDir.resolve("trace-" + assignmentId + ".zip");
                        browserContext.tracing().stop(new Tracing.StopOptions().setPath(tracePath));
                        uploadArtifactIfPresent(workerId, incarnationId, context, "TRACE", tracePath, null, pkg.getDataIterationIndex());
                    } else {
                        browserContext.tracing().stop();
                    }
                } catch (Exception te) {
                    log.debug("Trace finalization failed: {}", te.getMessage());
                }
            }
            if (consoleLogs != null && !consoleLogs.isEmpty() && !context.isCancellationRequested()) {
                try {
                    Path logFile = stagingDir.resolve("console-" + assignmentId + ".log");
                    Files.writeString(logFile, String.join("\n", consoleLogs), StandardCharsets.UTF_8);
                    uploadArtifactIfPresent(workerId, incarnationId, context, "CONSOLE_LOG", logFile, null, pkg.getDataIterationIndex());
                } catch (Exception ce) {
                    log.debug("Console log upload failed: {}", ce.getMessage());
                }
            }

            // Close browser cleanly BEFORE reporting completion or cancel-ack
            closeBrowserQuietly(browserContext, browser, playwright);
            browserContext = null;
            browser = null;
            playwright = null;
            processTreeManager.terminateAssignmentProcessTree(assignmentId);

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

    private void uploadArtifactIfPresent(
            String workerId,
            String incarnationId,
            ActiveAssignmentContext context,
            String type,
            Path file,
            Integer stepIndex,
            Integer iterationIndex) {
        if (file == null || !Files.exists(file) || context.getUploadToken() == null) {
            return;
        }
        try {
            String tok = authManager.getSessionTokenOrNull();
            if (tok == null) {
                return;
            }
            client.uploadArtifact(workerId, incarnationId, tok, context.getAssignmentId(),
                    context.getUploadToken(), type, context.getAssignmentId() + "-" + type,
                    file, stepIndex, iterationIndex, "EXECUTION", null);
        } catch (Exception e) {
            log.warn("Artifact upload failed (type={}, assignment={}): {}", type, context.getAssignmentId(), e.getMessage());
        }
    }

    private TestObjectResolver buildObjectResolver(ExecutionAssignmentPackage pkg) {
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
