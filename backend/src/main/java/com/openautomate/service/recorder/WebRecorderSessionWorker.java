package com.openautomate.service.recorder;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.microsoft.playwright.*;
import com.microsoft.playwright.options.WaitUntilState;
import com.openautomate.exception.WebRecorderException;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.recorder.RecordedStep;
import com.openautomate.model.recorder.WebRecorderSession;
import com.openautomate.model.recorder.WebRecorderSessionStatus;
import com.openautomate.model.spy.InspectedElementMetadata;
import com.openautomate.model.spy.LocatorCandidate;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.spy.LocatorCandidateGenerator;
import com.openautomate.logging.LoggingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Authoritative, single-threaded worker owning all Playwright operations,
 * browser lifecycle, and event dispatching for an individual Web Recorder session.
 *
 * All Playwright calls for this session are strictly confined to this worker thread,
 * ensuring complete isolation from Tomcat HTTP request threads and eliminating concurrency hazards.
 */
public class WebRecorderSessionWorker {

    private static final Logger log = LoggerFactory.getLogger(WebRecorderSessionWorker.class);

    private static final long INTERACTION_NAVIGATION_WINDOW_MS = 10_000L;
    private static final long REDIRECT_CHAIN_WINDOW_MS = 1_000L;
    private static final long HEARTBEAT_INTERVAL_MS = 250L;

    private final WebRecorderSession session;
    private final WebRecorderSessionService sessionService;
    private final LocatorCandidateGenerator candidateGenerator;
    private final NetworkSafetyValidator networkSafetyValidator;
    private final ObjectMapper objectMapper;
    private final String recorderAgentScript;

    private final ScheduledExecutorService workerExecutor;
    private ScheduledFuture<?> heartbeatFuture;

    private Playwright playwright;
    private Browser browser;
    private BrowserContext context;
    private Page page;

    private final AtomicBoolean isTerminated = new AtomicBoolean(false);

    public WebRecorderSessionWorker(WebRecorderSession session,
                                    WebRecorderSessionService sessionService,
                                    LocatorCandidateGenerator candidateGenerator,
                                    NetworkSafetyValidator networkSafetyValidator,
                                    ObjectMapper objectMapper,
                                    String recorderAgentScript) {
        this.session = session;
        this.sessionService = sessionService;
        this.candidateGenerator = candidateGenerator;
        this.networkSafetyValidator = networkSafetyValidator;
        this.objectMapper = objectMapper;
        this.recorderAgentScript = recorderAgentScript;

        String threadPrefix = "recorder-worker-" + session.getSessionId().substring(0, Math.min(8, session.getSessionId().length()));
        this.workerExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, threadPrefix);
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Starts Chromium, navigates to the initial target URL, initializes the in-browser
     * agent, sets up binding callbacks, and begins the background heartbeat pump.
     */
    public void start(String rawUrl, boolean headless) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        workerExecutor.submit(() -> {
            try {
                LoggingContext.setProjectId(session.getProjectId());
                LoggingContext.setCorrelationId("rec-" + session.getSessionId().substring(0, Math.min(8, session.getSessionId().length())));
                log.info("Starting Chromium session {} on worker thread {}", session.getSessionId(), Thread.currentThread().getName());
                this.playwright = Playwright.create();
                session.setPlaywright(this.playwright);

                this.browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
                        .setHeadless(headless)
                        .setArgs(List.of(
                                "--no-sandbox",
                                "--disable-gpu",
                                "--disable-dev-shm-usage",
                                "--disable-web-security",
                                "--allow-running-insecure-content",
                                "--window-size=1280,850"
                        ))
                );
                session.setBrowser(this.browser);

                this.context = browser.newContext(new Browser.NewContextOptions()
                        .setIgnoreHTTPSErrors(true)
                        .setViewportSize(1280, 800)
                );
                session.setContext(this.context);

                this.page = context.newPage();
                session.setPage(this.page);

                // Bind browser recording event channel (invoked on worker thread by Playwright driver)
                page.exposeFunction("__openautomate_recorder_event", (Object... args) -> {
                    if (args != null && args.length > 0 && args[0] != null) {
                        handleBrowserEvent(args[0].toString());
                    }
                    return null;
                });

                // Register configuration and recorder script on init for subsequent pages/frames
                String configScript = String.format(
                        "window.__OPENAUTOMATE_CONFIG__ = {" +
                        "  projectId: '%s'," +
                        "  sessionId: '%s'," +
                        "  eventsUrl: 'http://localhost:8080/api/v1/projects/%s/recorder/sessions/%s/events'" +
                        "};",
                        session.getProjectId(), session.getSessionId(), session.getProjectId(), session.getSessionId()
                );
                page.addInitScript(configScript);
                page.addInitScript(recorderAgentScript);

                // Listen to browser close
                page.onClose(p -> {
                    log.info("Recorder browser page closed for session {}", session.getSessionId());
                    handlePageClosed();
                });

                // Listen to main-frame navigations
                page.onFrameNavigated(frame -> {
                    if (frame == page.mainFrame()) {
                        String navUrl = frame.url();
                        if (navUrl != null && !navUrl.startsWith("about:") && !navUrl.equals(session.getCurrentUrl())) {
                            handleNavigationEvent(navUrl);
                        }
                    }
                });

                // Initial navigation
                page.navigate(rawUrl, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
                synchronized (session.getStateLock()) {
                    session.setCurrentUrl(page.url());
                    session.setPageTitle(page.title());

                    if (session.getSteps().isEmpty()) {
                        RecordedStep openStep = new RecordedStep(
                                1,
                                ActionType.OPEN_URL,
                                "Open URL: " + rawUrl,
                                null,
                                null,
                                Map.of("url", rawUrl)
                        );
                        openStep.setClientTimestamp(System.currentTimeMillis());
                        session.getSteps().add(openStep);
                    }
                    session.setStatus(WebRecorderSessionStatus.RECORDING);
                }

                // Inject agent script directly
                page.evaluate(recorderAgentScript);
                updateAgentStepCount();

                // Schedule recurring heartbeat pump with fixed delay (no overlapping tasks)
                this.heartbeatFuture = workerExecutor.scheduleWithFixedDelay(
                        this::heartbeatPump,
                        HEARTBEAT_INTERVAL_MS,
                        HEARTBEAT_INTERVAL_MS,
                        TimeUnit.MILLISECONDS
                );

                future.complete(null);
            } catch (Exception e) {
                log.error("Failed to start recorder session on worker: {}", e.getMessage(), e);
                closeInternalResources();
                future.completeExceptionally(e);
            }
        });

        try {
            future.get(35, TimeUnit.SECONDS);
        } catch (ExecutionException ee) {
            throw new WebRecorderException("Failed to start Web Recorder browser session: " + ee.getCause().getMessage(), ee.getCause());
        } catch (TimeoutException te) {
            future.cancel(true);
            throw new WebRecorderException("Timed out starting Web Recorder browser session: " + te.getMessage(), te);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new WebRecorderException("Interrupted while starting Web Recorder session", ie);
        }
    }

    /**
     * Bounded periodic heartbeat running on the worker thread.
     * Evaluates flushInput(false) non-destructively to commit debounced/completed text
     * and forces Playwright's driver to dispatch queued browser callbacks without resetting the active field.
     */
    private void heartbeatPump() {
        if (isTerminated.get() || session.getStatus() != WebRecorderSessionStatus.RECORDING) {
            return;
        }
        if (page == null || page.isClosed()) {
            handlePageClosed();
            return;
        }

        try {
            page.evaluate("() => { if (window.__OPENAUTOMATE_RECORDER__) { window.__OPENAUTOMATE_RECORDER__.flushInput(false); } }");
        } catch (Exception e) {
            log.debug("Heartbeat evaluate ignored during page transition for session {}: {}", session.getSessionId(), e.getMessage());
        }
    }

    /**
     * Flushes pending inputs, marks session as paused, and informs the in-browser agent.
     */
    public void pause() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        workerExecutor.submit(() -> {
            try {
                if (page != null && !page.isClosed()) {
                    try {
                        page.evaluate("() => { if (window.__OPENAUTOMATE_RECORDER__) { window.__OPENAUTOMATE_RECORDER__.flushInput(true); } }");
                    } catch (Exception ignored) {}
                }

                synchronized (session.getStateLock()) {
                    finalizePendingTextInput();
                    session.setStatus(WebRecorderSessionStatus.PAUSED);
                }

                if (page != null && !page.isClosed()) {
                    try {
                        page.evaluate("() => { if (window.__OPENAUTOMATE_RECORDER__) { window.__OPENAUTOMATE_RECORDER__.setRecordingState(false); } }");
                    } catch (Exception ignored) {}
                }
                future.complete(null);
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });

        try {
            future.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException ee) {
            throw new WebRecorderException("Failed to pause recorder session: " + ee.getCause().getMessage(), ee.getCause());
        } catch (TimeoutException te) {
            throw new WebRecorderException("Timed out pausing recorder session", te);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new WebRecorderException("Interrupted while pausing recorder session", ie);
        }
    }

    /**
     * Resumes recording on the session and informs the in-browser agent.
     */
    public void resume() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        workerExecutor.submit(() -> {
            try {
                synchronized (session.getStateLock()) {
                    finalizePendingTextInput();
                    session.setLastInteractionStep(null);
                    session.setLastRedirectTimestamp(0);
                    session.setStatus(WebRecorderSessionStatus.RECORDING);
                }

                if (page != null && !page.isClosed()) {
                    try {
                        page.evaluate("() => { if (window.__OPENAUTOMATE_RECORDER__) { window.__OPENAUTOMATE_RECORDER__.setRecordingState(true); } }");
                    } catch (Exception ignored) {}
                }
                future.complete(null);
            } catch (Exception e) {
                future.completeExceptionally(e);
            }
        });

        try {
            future.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException ee) {
            throw new WebRecorderException("Failed to resume recorder session: " + ee.getCause().getMessage(), ee.getCause());
        } catch (TimeoutException te) {
            throw new WebRecorderException("Timed out resuming recorder session", te);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new WebRecorderException("Interrupted while resuming recorder session", ie);
        }
    }

    /**
     * Explicitly navigates the browser to the requested URL.
     */
    public void navigate(String normalizedUrl) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        workerExecutor.submit(() -> {
            try {
                synchronized (session.getStateLock()) {
                    finalizePendingTextInput();
                    session.setExplicitNavigationInProgress(true);
                    session.setLastInteractionStep(null);
                    session.setLastRedirectTimestamp(0);
                }

                if (page != null && !page.isClosed()) {
                    page.navigate(normalizedUrl, new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
                    synchronized (session.getStateLock()) {
                        session.setCurrentUrl(page.url());
                        session.setPageTitle(page.title());
                    }
                }

                synchronized (session.getStateLock()) {
                    List<RecordedStep> steps = session.getSteps();
                    boolean alreadyAdded = false;
                    if (!steps.isEmpty()) {
                        RecordedStep last = steps.get(steps.size() - 1);
                        if (last.getActionType() == ActionType.OPEN_URL && normalizedUrl.equals(last.getParameters().get("url"))) {
                            alreadyAdded = true;
                        }
                    }
                    if (!alreadyAdded) {
                        RecordedStep navStep = new RecordedStep(
                                steps.size() + 1,
                                ActionType.OPEN_URL,
                                "Navigate to: " + normalizedUrl,
                                null,
                                null,
                                new HashMap<>(Map.of("url", normalizedUrl))
                        );
                        navStep.setClientTimestamp(System.currentTimeMillis());
                        insertAndReindexStep(navStep);
                    }
                    session.setExplicitNavigationInProgress(false);
                }

                updateAgentStepCount();
                future.complete(null);
            } catch (Exception e) {
                synchronized (session.getStateLock()) {
                    session.setExplicitNavigationInProgress(false);
                }
                future.completeExceptionally(e);
            }
        });

        try {
            future.get(20, TimeUnit.SECONDS);
        } catch (ExecutionException ee) {
            throw new WebRecorderException("Navigation failed: " + ee.getCause().getMessage(), ee.getCause());
        } catch (TimeoutException te) {
            throw new WebRecorderException("Timed out navigating recorder session", te);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new WebRecorderException("Interrupted while navigating recorder session", ie);
        }
    }

    /**
     * Stops the session, flushes remaining input, closes Playwright browser resources,
     * and cleanly shuts down the worker executor.
     */
    public void stop() {
        if (isTerminated.compareAndSet(false, true)) {
            CompletableFuture<Void> future = new CompletableFuture<>();
            workerExecutor.submit(() -> {
                try {
                    if (heartbeatFuture != null) {
                        heartbeatFuture.cancel(false);
                    }

                    if (page != null && !page.isClosed()) {
                        try {
                            page.evaluate("() => { if (window.__OPENAUTOMATE_RECORDER__) { window.__OPENAUTOMATE_RECORDER__.flushInput(true); } }");
                        } catch (Exception ignored) {}
                    }

                    synchronized (session.getStateLock()) {
                        finalizePendingTextInput();
                        session.setStatus(WebRecorderSessionStatus.STOPPED);
                    }

                    closeInternalResources();
                    future.complete(null);
                } catch (Exception e) {
                    future.completeExceptionally(e);
                } finally {
                    LoggingContext.clear();
                    workerExecutor.shutdown();
                }
            });

            try {
                future.get(10, TimeUnit.SECONDS);
            } catch (Exception ignored) {}
        }
    }

    /**
     * Immediately closes browser resources, cancels the heartbeat, and terminates the worker.
     */
    public void discard() {
        if (isTerminated.compareAndSet(false, true)) {
            try {
                if (heartbeatFuture != null) {
                    heartbeatFuture.cancel(false);
                }
                workerExecutor.submit(() -> {
                    try {
                        synchronized (session.getStateLock()) {
                            session.setStatus(WebRecorderSessionStatus.CLOSED);
                        }
                        closeInternalResources();
                    } finally {
                        LoggingContext.clear();
                        workerExecutor.shutdown();
                    }
                });
            } catch (Exception ignored) {
                workerExecutor.shutdownNow();
            }
        }
    }

    /**
     * Submits an in-browser event payload (e.g. from the direct REST endpoint)
     * to be processed strictly on the worker thread.
     */
    public void submitBrowserEvent(String payloadJson) {
        if (!isTerminated.get() && !workerExecutor.isShutdown()) {
            workerExecutor.submit(() -> handleBrowserEvent(payloadJson));
        }
    }

    /**
     * Asynchronously updates the recorder overlay pill step count on the browser page.
     */
    public void notifyStepCountChanged() {
        if (!isTerminated.get() && !workerExecutor.isShutdown()) {
            workerExecutor.submit(this::updateAgentStepCount);
        }
    }

    private void updateAgentStepCount() {
        if (page != null && !page.isClosed()) {
            try {
                int count;
                synchronized (session.getStateLock()) {
                    count = session.getSteps().size();
                }
                page.evaluate("() => { if (window.__OPENAUTOMATE_RECORDER__) { window.__OPENAUTOMATE_RECORDER__.setStepCount(" + count + "); } }");
            } catch (Exception ignored) {}
        }
    }

    private void handlePageClosed() {
        synchronized (session.getStateLock()) {
            if (session.getStatus() == WebRecorderSessionStatus.RECORDING ||
                    session.getStatus() == WebRecorderSessionStatus.PAUSED) {
                session.setStatus(WebRecorderSessionStatus.STOPPED);
            }
        }
    }

    private void closeInternalResources() {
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
        session.closeResources();
    }

    /**
     * Processes browser event payloads (from exposed binding or REST) on the worker thread.
     */
    void handleBrowserEvent(String payloadJson) {
        if (session.getStatus() != WebRecorderSessionStatus.RECORDING) {
            return;
        }

        try {
            JsonNode root = objectMapper.readTree(payloadJson);
            String eventId = root.has("eventId") ? root.get("eventId").asText() : null;
            long clientSeq = root.has("sequence") ? root.get("sequence").asLong() : 0L;
            if (eventId != null && !eventId.isBlank()) {
                if (!session.getProcessedEventIds().add(eventId)) {
                    // Duplicate event already processed via alternate channel
                    return;
                }
            } else if (clientSeq > 0 && !session.getProcessedClientSequences().add(clientSeq)) {
                // Duplicate event already processed via alternate channel
                return;
            }
            String type = root.has("type") ? root.get("type").asText() : "";
            JsonNode metaNode = root.get("metadata");
            InspectedElementMetadata metadata = metaNode != null
                    ? objectMapper.treeToValue(metaNode, InspectedElementMetadata.class)
                    : null;
            long clientTs = root.has("timestamp") ? root.get("timestamp").asLong() : System.currentTimeMillis();

            if ("CLICK".equals(type) && metadata != null) {
                handleClickEvent(metadata, clientSeq, clientTs);
            } else if ("TEXT_INPUT".equals(type) && metadata != null) {
                boolean isSensitive = root.has("isSensitive") && root.get("isSensitive").asBoolean();
                String text = isSensitive ? "" : (root.has("text") ? root.get("text").asText() : "");
                handleTextInputEvent(metadata, text, isSensitive, clientSeq, clientTs);
            }
        } catch (Exception e) {
            log.warn("Error processing browser recorder event: {}", e.getMessage());
        }
    }

    private void finalizePendingTextInput() {
        session.setPendingTextStep(null);
        session.setPendingTextFieldSignature(null);
    }

    void handleNavigationEvent(String newUrl) {
        if (session.getStatus() != WebRecorderSessionStatus.RECORDING) return;
        if (newUrl == null || newUrl.isBlank() || newUrl.equals(session.getCurrentUrl())) return;

        synchronized (session.getStateLock()) {
            finalizePendingTextInput();

            long now = System.currentTimeMillis();
            RecordedStep lastInteraction = session.getLastInteractionStep();
            long lastInteractionTime = session.getLastInteractionTimestamp();
            long lastRedirectTime = session.getLastRedirectTimestamp();

            boolean isExplicit = session.isExplicitNavigationInProgress() || session.getSteps().isEmpty();
            boolean lastInteractionAlreadyNavigated = lastInteraction != null && lastInteraction.getParameters().get("navigatedTo") != null;
            boolean isRedirectChain = !isExplicit && lastInteraction != null && lastRedirectTime > 0 && (now - lastRedirectTime) < REDIRECT_CHAIN_WINDOW_MS;
            boolean isCausedByInteraction = !isExplicit && lastInteraction != null && !lastInteractionAlreadyNavigated && (now - lastInteractionTime) < INTERACTION_NAVIGATION_WINDOW_MS;

            session.setCurrentUrl(newUrl);
            try {
                if (page != null && !page.isClosed()) {
                    session.setPageTitle(page.title());
                }
            } catch (Exception ignored) {}

            if (isCausedByInteraction || isRedirectChain) {
                if (lastInteraction != null) {
                    lastInteraction.getParameters().put("navigatedTo", newUrl);
                }
                session.setLastRedirectTimestamp(now);
                session.touch();
                log.info("Correlated navigation to {} with originating action step {}", newUrl,
                        lastInteraction != null ? lastInteraction.getName() : "previous redirect");
                return;
            }

            if (!isExplicit) {
                session.setPendingNavigationUrl(newUrl);
                session.setPendingNavigationTimestamp(now);
                session.touch();
                log.info("Buffered pending navigation to {} awaiting in-flight interaction event", newUrl);
                return;
            }

            session.setExplicitNavigationInProgress(false);
            session.setLastInteractionStep(null);
            session.setLastRedirectTimestamp(now);
            session.setPendingNavigationUrl(null);

            List<RecordedStep> steps = session.getSteps();
            if (!steps.isEmpty()) {
                RecordedStep last = steps.get(steps.size() - 1);
                if (last.getActionType() == ActionType.OPEN_URL) {
                    Object lastUrl = last.getParameters().get("url");
                    if (newUrl.equals(lastUrl)) {
                        return;
                    }
                }
            }

            RecordedStep navStep = new RecordedStep(
                    steps.size() + 1,
                    ActionType.OPEN_URL,
                    "Navigate to: " + newUrl,
                    null,
                    null,
                    new HashMap<>(Map.of("url", newUrl))
            );
            navStep.setClientTimestamp(now);
            insertAndReindexStep(navStep);
        }
        updateAgentStepCount();
    }

    private void handleClickEvent(InspectedElementMetadata metadata, long clientSeq, long clientTs) {
        synchronized (session.getStateLock()) {
            finalizePendingTextInput();
            TestObject targetObject = resolveOrCreateTestObject(metadata);

            RecordedStep step = new RecordedStep(
                    session.getSteps().size() + 1,
                    ActionType.CLICK,
                    "Click " + targetObject.getName(),
                    targetObject.getId(),
                    targetObject.getName(),
                    new HashMap<>()
            );
            step.setClientSequence(clientSeq);
            step.setClientTimestamp(clientTs > 0 ? clientTs : System.currentTimeMillis());
            step.setElementMetadata(metadata);

            long now = System.currentTimeMillis();
            String pendingNavUrl = session.getPendingNavigationUrl();
            long pendingNavTime = session.getPendingNavigationTimestamp();
            if (pendingNavUrl != null && (now - pendingNavTime) < 10_000L) {
                step.getParameters().put("navigatedTo", pendingNavUrl);
                session.setPendingNavigationUrl(null);
                session.setLastRedirectTimestamp(now);
                log.info("Correlated pre-racing navigation to {} with newly arrived click step {}", pendingNavUrl, step.getName());
            }

            insertAndReindexStep(step);
            log.debug("Recorded CLICK step '{}' (target={}, sequence={})", step.getName(), targetObject.getName(), clientSeq);

            if (session.getLastInteractionStep() == null || step.getClientSequence() >= session.getLastInteractionStep().getClientSequence()) {
                session.setLastInteractionStep(step);
                session.setLastInteractionTimestamp(now);
            }
            session.touch();
        }
        updateAgentStepCount();
    }

    private void handleTextInputEvent(InspectedElementMetadata metadata, String text, boolean isSensitive, long clientSeq, long clientTs) {
        synchronized (session.getStateLock()) {
            session.setLastInteractionStep(null);
            session.setLastRedirectTimestamp(0);
            String signature = sessionService.computeElementSignature(metadata);
            String recordedText = isSensitive ? "" : (text != null ? text : "");

            RecordedStep pendingStep = session.getPendingTextStep();
            String pendingSig = session.getPendingTextFieldSignature();

            if (pendingStep != null && Objects.equals(pendingSig, signature)) {
                pendingStep.getParameters().put("text", recordedText);
                String targetName = pendingStep.getTargetObjectName() != null ? pendingStep.getTargetObjectName() : "field";
                pendingStep.setName(isSensitive
                        ? "Set password in " + targetName
                        : "Set text in " + targetName + " to '" + recordedText + "'");
                if (clientSeq > 0) pendingStep.setClientSequence(clientSeq);
                if (clientTs > 0) pendingStep.setClientTimestamp(clientTs);
                session.touch();
                log.debug("Updated pending SET_TEXT step on '{}' (sensitive={}, sequence={})", targetName, isSensitive, clientSeq);
                return;
            }

            finalizePendingTextInput();

            TestObject targetObject = resolveOrCreateTestObject(metadata);
            String stepName = isSensitive
                    ? "Set password in " + targetObject.getName()
                    : "Set text in " + targetObject.getName() + " to '" + recordedText + "'";

            RecordedStep step = new RecordedStep(
                    session.getSteps().size() + 1,
                    ActionType.SET_TEXT,
                    stepName,
                    targetObject.getId(),
                    targetObject.getName(),
                    new HashMap<>(Map.of("text", recordedText))
            );
            step.setClientSequence(clientSeq);
            step.setClientTimestamp(clientTs > 0 ? clientTs : System.currentTimeMillis());
            step.setElementMetadata(metadata);

            insertAndReindexStep(step);
            session.setPendingTextStep(step);
            session.setPendingTextFieldSignature(signature);

            session.touch();
            log.debug("Recorded SET_TEXT step on '{}' (sensitive={}, sequence={})", targetObject.getName(), isSensitive, clientSeq);
        }
        updateAgentStepCount();
    }

    private void insertAndReindexStep(RecordedStep step) {
        List<RecordedStep> steps = session.getSteps();
        if (steps.isEmpty()) {
            step.setSequence(1);
            steps.add(step);
            return;
        }

        long clientSeq = step.getClientSequence();
        long clientTs = step.getClientTimestamp();

        int insertIndex = steps.size();

        if (clientSeq > 0) {
            int startIdx = (steps.get(0).getActionType() == ActionType.OPEN_URL && steps.get(0).getClientSequence() <= 0) ? 1 : 0;
            insertIndex = steps.size();
            for (int i = startIdx; i < steps.size(); i++) {
                RecordedStep existing = steps.get(i);
                long existingSeq = existing.getClientSequence();
                long existingTs = existing.getClientTimestamp();

                if (existingSeq > 0) {
                    if (existingSeq > clientSeq) {
                        // Guard against sequence resets across documents inserting events into the past
                        if (existingTs <= 0 || clientTs <= 0 || (clientTs - existingTs) < 3_000L) {
                            insertIndex = i;
                            break;
                        }
                    }
                } else if (existingTs > 0 && clientTs > 0) {
                    if (existingTs > clientTs) {
                        insertIndex = i;
                        break;
                    }
                }
            }
        }

        steps.add(insertIndex, step);

        for (int i = 0; i < steps.size(); i++) {
            steps.get(i).setSequence(i + 1);
        }
    }

    TestObject resolveOrCreateTestObject(InspectedElementMetadata metadata) {
        String signature = sessionService.computeElementSignature(metadata);

        String existingSessionId = session.getElementSignatureToObjectId().get(signature);
        if (existingSessionId != null && session.getCapturedObjects().containsKey(existingSessionId)) {
            return session.getCapturedObjects().get(existingSessionId);
        }

        TestObject matchedRepoObj = sessionService.findMatchingProjectObject(session.getProjectId(), metadata);
        if (matchedRepoObj != null) {
            session.getCapturedObjects().put(matchedRepoObj.getId(), matchedRepoObj);
            session.getElementSignatureToObjectId().put(signature, matchedRepoObj.getId());
            return matchedRepoObj;
        }

        // Generate candidates from captured metadata without blocking event processing or racing navigation
        List<LocatorCandidate> candidates = candidateGenerator.generateCandidatesFromMetadata(metadata);

        List<TestObjectLocator> locators = new ArrayList<>();
        int prio = 1;
        for (LocatorCandidate c : candidates) {
            if (c.isValid()) {
                locators.add(new TestObjectLocator(
                        "loc-" + prio,
                        c.getStrategy(),
                        c.getValue(),
                        prio++,
                        c.isEnabled(),
                        c.getExact()
                ));
            }
        }

        if (locators.isEmpty()) {
            if (metadata.getCssSelector() != null && !metadata.getCssSelector().isBlank()) {
                locators.add(new TestObjectLocator("loc-1", LocatorStrategy.CSS, metadata.getCssSelector(), 1, true, false));
            } else if (metadata.getXpath() != null && !metadata.getXpath().isBlank()) {
                locators.add(new TestObjectLocator("loc-1", LocatorStrategy.XPATH, metadata.getXpath(), 1, true, false));
            }
        }

        String objectId = UUID.randomUUID().toString();
        String objectName = sessionService.generateObjectName(metadata, session.getCapturedObjects().size() + 1);

        TestObject testObject = new TestObject(
                "2.0",
                objectId,
                objectName,
                "Captured by Web Recorder: <" + metadata.getTagName() + ">",
                "Recorded",
                com.openautomate.model.TargetScope.ROOT_DOCUMENT,
                false,
                java.util.Collections.emptyList(),
                locators,
                Instant.now().toString(),
                Instant.now().toString()
        );

        session.getCapturedObjects().put(objectId, testObject);
        session.getElementSignatureToObjectId().put(signature, objectId);
        return testObject;
    }

    public Page getPage() {
        return page;
    }

    public Browser getBrowser() {
        return browser;
    }

    public BrowserContext getContext() {
        return context;
    }

    public Playwright getPlaywright() {
        return playwright;
    }
}
