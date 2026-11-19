package com.openautomate.service.execution;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Tracing;
import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.execution.ExecutionSummaryResponse;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.exception.TestCaseValidationException;
import com.openautomate.model.ActionType;
import com.openautomate.model.Project;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.*;
import com.openautomate.logging.LoggingContext;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.TestCaseValidationService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.GitRevisionDefinitionResolver;
import com.openautomate.model.storage.StoredArtifactMetadata;
import com.openautomate.service.storage.ArtifactStorageService;
import com.openautomate.service.storage.LocalFilesystemArtifactStorageService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Central orchestrator for Playwright-based test case execution.
 * Manages execution lifecycle, browser lifecycle, step sequencing, screenshot capture,
 * Playwright tracing, and persistent report storage surviving backend restarts.
 */
@Service
public class ExecutionService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionService.class);
    private static final int MAX_HISTORY_PER_PROJECT = 50;

    private final ProjectRegistryService projectRegistryService;
    private final TestCaseService testCaseService;
    private final TestCaseValidationService validationService;
    private final ObjectRepositoryFilesystemService objectFilesystemService;
    private final StepExecutor stepExecutor;
    private final ArtifactStorageService storageService;
    private final ExecutionReportFilesystemService reportFilesystemService;
    private final GitRepositoryService gitRepositoryService;
    private final GitRevisionDefinitionResolver gitRevisionDefinitionResolver;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private final com.openautomate.repository.ExecutionJpaRepository executionJpaRepository;
    private final com.openautomate.repository.StepExecutionResultJpaRepository stepExecutionResultJpaRepository;
    private final com.openautomate.service.auth.SecurityAuditService securityAuditService;
    private final ExecutionHeartbeatService heartbeatService;
    private final com.openautomate.service.data.VariableInterpolator variableInterpolator;
    private final com.openautomate.service.data.ProjectDataFileReader dataFileReader;
    private final com.openautomate.service.grid.ExecutionDispatchService dispatchService;

    private final ExecutorService executorService = Executors.newCachedThreadPool();
    private final ScheduledExecutorService cleanupWatchdogExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "execution-cleanup-watchdog");
        t.setDaemon(true);
        return t;
    });

    private volatile long cleanupTimeoutMs = 10000; // 10s default

    // In-memory execution history: executionId -> ExecutionResult
    private final ConcurrentHashMap<String, ExecutionResult> executionsById = new ConcurrentHashMap<>();
    // In-memory project execution deque: projectId -> Deque of ExecutionResults (newest first)
    private final ConcurrentHashMap<String, Deque<ExecutionResult>> projectExecutions = new ConcurrentHashMap<>();
    // Active in-flight execution contexts: executionId -> ActiveExecutionContext
    private final ConcurrentHashMap<String, ActiveExecutionContext> activeExecutionContexts = new ConcurrentHashMap<>();

    public ConcurrentHashMap<String, ExecutionResult> getExecutionsById() {
        return executionsById;
    }

    public void setCleanupTimeoutMs(long cleanupTimeoutMs) {
        this.cleanupTimeoutMs = cleanupTimeoutMs;
    }

    public long getCleanupTimeoutMs() {
        return cleanupTimeoutMs;
    }

    public static class ActiveExecutionContext {
        private final String executionId;
        private final String projectId;
        private volatile Thread workerThread;
        private final java.util.concurrent.atomic.AtomicBoolean cancellationRequested = new java.util.concurrent.atomic.AtomicBoolean(false);
        private volatile String cancellationReason;
        private volatile Instant cancellationRequestedAt;
        private volatile UUID cancelledByUserId;
        private final java.util.concurrent.CountDownLatch completionLatch = new java.util.concurrent.CountDownLatch(1);
        private volatile long claimGeneration = 1L;
        private volatile String workerId;
        private final java.util.concurrent.atomic.AtomicBoolean fenced = new java.util.concurrent.atomic.AtomicBoolean(false);

        public ActiveExecutionContext(String executionId, String projectId, Thread workerThread) {
            this.executionId = executionId;
            this.projectId = projectId;
            this.workerThread = workerThread;
        }

        public String getExecutionId() {
            return executionId;
        }

        public String getProjectId() {
            return projectId;
        }

        public void setWorkerThread(Thread workerThread) {
            this.workerThread = workerThread;
        }

        public Thread getWorkerThread() {
            return workerThread;
        }

        public boolean isCancellationRequested() {
            return cancellationRequested.get();
        }

        public boolean requestCancellation(String reason, UUID userId) {
            if (cancellationRequested.compareAndSet(false, true)) {
                this.cancellationReason = reason;
                this.cancellationRequestedAt = Instant.now();
                this.cancelledByUserId = userId;
                return true;
            }
            return false;
        }

        public String getCancellationReason() {
            return cancellationReason;
        }

        public Instant getCancellationRequestedAt() {
            return cancellationRequestedAt;
        }

        public UUID getCancelledByUserId() {
            return cancelledByUserId;
        }

        public void markCompleted() {
            completionLatch.countDown();
        }

        public boolean isCompleted() {
            return completionLatch.getCount() == 0;
        }

        public boolean awaitCompletion(long timeout, java.util.concurrent.TimeUnit unit) throws InterruptedException {
            return completionLatch.await(timeout, unit);
        }

        public long getClaimGeneration() {
            return claimGeneration;
        }

        public void setClaimGeneration(long claimGeneration) {
            this.claimGeneration = claimGeneration;
        }

        public String getWorkerId() {
            return workerId;
        }

        public void setWorkerId(String workerId) {
            this.workerId = workerId;
        }

        public boolean isFenced() {
            return fenced.get();
        }

        public void setFenced(boolean isFenced) {
            fenced.set(isFenced);
        }
    }

    @Autowired
    public ExecutionService(ProjectRegistryService projectRegistryService,
                            TestCaseService testCaseService,
                            TestCaseValidationService validationService,
                            ObjectRepositoryFilesystemService objectFilesystemService,
                            StepExecutor stepExecutor,
                            ArtifactStorageService storageService,
                            ExecutionReportFilesystemService reportFilesystemService,
                            @Autowired(required = false) GitRepositoryService gitRepositoryService,
                            @Autowired(required = false) GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                            com.openautomate.service.auth.ProjectSecurityService securityService,
                            @Autowired(required = false) com.openautomate.repository.ExecutionJpaRepository executionJpaRepository,
                            @Autowired(required = false) com.openautomate.repository.StepExecutionResultJpaRepository stepExecutionResultJpaRepository,
                            @Autowired(required = false) com.openautomate.service.auth.SecurityAuditService securityAuditService,
                            @Autowired(required = false) ExecutionHeartbeatService heartbeatService,
                            @Autowired(required = false) com.openautomate.service.data.VariableInterpolator variableInterpolator,
                            @Autowired(required = false) com.openautomate.service.data.ProjectDataFileReader dataFileReader,
                            @Autowired(required = false) com.openautomate.service.grid.ExecutionDispatchService dispatchService) {
        this.projectRegistryService = java.util.Objects.requireNonNull(projectRegistryService, "ProjectRegistryService must not be null");
        this.testCaseService = java.util.Objects.requireNonNull(testCaseService, "TestCaseService must not be null");
        this.validationService = java.util.Objects.requireNonNull(validationService, "TestCaseValidationService must not be null");
        this.objectFilesystemService = java.util.Objects.requireNonNull(objectFilesystemService, "ObjectRepositoryFilesystemService must not be null");
        this.stepExecutor = java.util.Objects.requireNonNull(stepExecutor, "StepExecutor must not be null");
        this.storageService = java.util.Objects.requireNonNull(storageService, "ArtifactStorageService must not be null");
        this.reportFilesystemService = java.util.Objects.requireNonNull(reportFilesystemService, "ExecutionReportFilesystemService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.gitRevisionDefinitionResolver = gitRevisionDefinitionResolver;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
        this.executionJpaRepository = executionJpaRepository;
        this.stepExecutionResultJpaRepository = stepExecutionResultJpaRepository;
        this.securityAuditService = securityAuditService;
        this.heartbeatService = heartbeatService;
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new com.openautomate.service.data.VariableInterpolator();
        this.dataFileReader = dataFileReader;
        this.dispatchService = dispatchService;
    }

    public ExecutionService(ProjectRegistryService projectRegistryService,
                            TestCaseService testCaseService,
                            TestCaseValidationService validationService,
                            ObjectRepositoryFilesystemService objectFilesystemService,
                            StepExecutor stepExecutor,
                            ArtifactStorageService storageService,
                            ExecutionReportFilesystemService reportFilesystemService,
                            GitRepositoryService gitRepositoryService,
                            GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                            com.openautomate.service.auth.ProjectSecurityService securityService,
                            com.openautomate.repository.ExecutionJpaRepository executionJpaRepository,
                            com.openautomate.service.auth.SecurityAuditService securityAuditService) {
        this(projectRegistryService,
             testCaseService,
             validationService,
             objectFilesystemService,
             stepExecutor,
             storageService,
             reportFilesystemService,
             gitRepositoryService,
             gitRevisionDefinitionResolver,
             securityService,
             executionJpaRepository,
             null,
             securityAuditService,
             null,
             null,
             null,
             null);
    }

    public ExecutionService(ProjectRegistryService projectRegistryService,
                            TestCaseService testCaseService,
                            TestCaseValidationService validationService,
                            ObjectRepositoryFilesystemService objectFilesystemService,
                            StepExecutor stepExecutor,
                            ArtifactStorageService storageService,
                            ExecutionReportFilesystemService reportFilesystemService,
                            GitRepositoryService gitRepositoryService,
                            GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                            com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(projectRegistryService,
             testCaseService,
             validationService,
             objectFilesystemService,
             stepExecutor,
             storageService,
             reportFilesystemService,
             gitRepositoryService,
             gitRevisionDefinitionResolver,
             securityService,
             null,
             null);
    }

    public ExecutionService(ProjectRegistryService projectRegistryService,
                            TestCaseService testCaseService,
                            TestCaseValidationService validationService,
                            ObjectRepositoryFilesystemService objectFilesystemService,
                            StepExecutor stepExecutor,
                            com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(projectRegistryService,
             testCaseService,
             validationService,
             objectFilesystemService,
             stepExecutor,
             securityService,
             null);
    }

    public ExecutionService(ProjectRegistryService projectRegistryService,
                            TestCaseService testCaseService,
                            TestCaseValidationService validationService,
                            ObjectRepositoryFilesystemService objectFilesystemService,
                            StepExecutor stepExecutor,
                            com.openautomate.service.auth.ProjectSecurityService securityService,
                            com.openautomate.service.auth.SecurityAuditService securityAuditService) {
        this(projectRegistryService,
             testCaseService,
             validationService,
             objectFilesystemService,
             stepExecutor,
             new com.openautomate.service.storage.LocalFilesystemArtifactStorageService((com.openautomate.config.OpenAutomateProperties) null, projectRegistryService),
             new ExecutionReportFilesystemService(new com.openautomate.service.storage.LocalFilesystemArtifactStorageService((com.openautomate.config.OpenAutomateProperties) null, projectRegistryService), new ExecutionReportExporter()),
             null,
             null,
             securityService,
             null,
             securityAuditService);
    }

    /**
     * Initiates execution of a saved test case.
     *
     * @param projectId  the project ID
     * @param testCaseId the test case ID
     * @param request    optional execution configuration (headless, timeout, screenshot, trace)
     * @param sync       if true, blocks until execution completes; if false, runs asynchronously
     * @return ExecutionResponse representing current status
     */
    public ExecutionResponse startExecution(String projectId, String testCaseId, ExecutionRequest request, boolean sync) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        ExecutionRequest execRequest = request != null ? request : new ExecutionRequest();
        ResolvedExecutionTarget target = resolveExecutionTarget(projectPath, project, testCaseId, execRequest);
        TestCase testCase = target.testCase;
        TestObjectResolver objectResolver = target.objectResolver;

        String executionId = (execRequest.getExecutionId() != null && !execRequest.getExecutionId().isBlank())
                ? execRequest.getExecutionId().trim()
                : UUID.randomUUID().toString();
        ExecutionResult result = new ExecutionResult(executionId, projectId, testCaseId, testCase.getName());
        result.setGitCommitSha(target.commitSha);
        result.setClaimGeneration(1L);
        result.setClaimedByWorker(Thread.currentThread().getName());
        result.setClaimExpiresAt(Instant.now().plusSeconds(300));
        result.setLastHeartbeatAt(Instant.now());
        int totalSteps = testCase.getSteps() != null ? testCase.getSteps().size() : 0;
        result.setTotalSteps(totalSteps);
        result.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
        result.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
        result.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
        result.setFullPageScreenshot(execRequest.getFullPageScreenshot());
        result.setTraceMode(execRequest.getTraceMode());
        result.setSuiteExecutionId(execRequest.getSuiteExecutionId());
        result.setDataIterationIndex(execRequest.getDataIterationIndex());
        result.setTotalIterations(execRequest.getTotalIterations());
        result.setIterationDataSummary(execRequest.getIterationDataSummary());
        result.setDatasetPath(execRequest.getDatasetPath());
        result.setDatasetSha256(execRequest.getDatasetSha256());
        result.setBrowser(execRequest.getBrowser() != null ? execRequest.getBrowser() : com.openautomate.model.execution.BrowserEngine.CHROMIUM);

        recordExecution(result);
        reportFilesystemService.recordExecutionState(result);

        boolean isDistributed = Boolean.TRUE.equals(execRequest.isDistributed())
                || (execRequest.getDistributed() == null && dispatchService != null && dispatchService.hasActiveWorkers());

        if (isDistributed) {
            if (dispatchService == null) {
                throw new IllegalStateException("Distributed execution is requested, but ExecutionDispatchService is not configured");
            }
            result.setStatus(ExecutionStatus.QUEUED);
            result.setDistributed(true);
            result.setClaimedByWorker(null);
            result.setClaimExpiresAt(null);
            recordExecution(result);
            reportFilesystemService.recordExecutionState(result);
            reportFilesystemService.saveExecutionReport(projectPath, result);

            com.openautomate.dto.grid.ExecutionAssignmentPackage pkg = new com.openautomate.dto.grid.ExecutionAssignmentPackage();
            pkg.setExecutionId(executionId);
            pkg.setProjectId(projectId);
            if (execRequest.getSuiteExecutionId() != null) {
                pkg.setSuiteExecutionId(execRequest.getSuiteExecutionId());
            }
            if (execRequest.getDataIterationIndex() != null) {
                pkg.setDataIterationIndex(execRequest.getDataIterationIndex());
            }
            if (execRequest.getIterationVariables() != null) {
                pkg.setIterationVariables(execRequest.getIterationVariables());
            }
            pkg.setTestCase(mapTestCaseToPayload(testCase));
            pkg.setTestObjects(mapObjectsToPayload(testCase, objectResolver));

            com.openautomate.dto.grid.ExecutionAssignmentPackage.ExecutionConfigurationDto configDto =
                    new com.openautomate.dto.grid.ExecutionAssignmentPackage.ExecutionConfigurationDto();
            configDto.setBrowserEngine(result.getBrowser().name());
            configDto.setBrowserChannel(result.getBrowser().name().toLowerCase());
            configDto.setHeadless(execRequest.getHeadless());
            configDto.setTimeoutMs(execRequest.getTimeoutMs());
            configDto.setSlowMoMs(execRequest.getSlowMoMs());
            configDto.setTraceMode(execRequest.getTraceMode() != null ? execRequest.getTraceMode().name() : "OFF");
            configDto.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
            configDto.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
            configDto.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
            configDto.setFullPageScreenshot(execRequest.getFullPageScreenshot());
            pkg.setExecutionConfiguration(configDto);

            com.openautomate.model.grid.BrowserEngine gridBrowserEngine =
                    com.openautomate.model.grid.BrowserEngine.valueOf(result.getBrowser().name());
            dispatchService.enqueueExecution(
                    executionId,
                    projectId,
                    execRequest.getSuiteExecutionId(),
                    100,
                    gridBrowserEngine,
                    result.getBrowser().name().toLowerCase(),
                    pkg
            );
            log.info("Distributed execution {} for test case {} enqueued successfully", executionId, testCaseId);

            if (!sync) {
                return ExecutionResponse.fromDomain(result);
            }

            ActiveExecutionContext activeContext = new ActiveExecutionContext(executionId, projectId, Thread.currentThread());
            activeContext.setClaimGeneration(result.getClaimGeneration());
            activeContext.setWorkerId(Thread.currentThread().getName());
            activeExecutionContexts.put(executionId, activeContext);
            try {
                return waitForDistributedExecutionCompletion(projectPath, projectId, executionId, execRequest.getTimeoutMs(), activeContext);
            } finally {
                activeContext.markCompleted();
                activeExecutionContexts.remove(executionId);
            }
        }

        if (LoggingContext.getCorrelationId() == null) {
            LoggingContext.setCorrelationId("exec-" + UUID.randomUUID().toString().substring(0, 12));
        }
        LoggingContext.setProjectId(projectId);
        LoggingContext.setExecutionId(executionId);
        LoggingContext.setTestCaseId(testCaseId);

        ActiveExecutionContext activeContext = new ActiveExecutionContext(executionId, projectId, null);
        activeContext.setClaimGeneration(result.getClaimGeneration());
        activeContext.setWorkerId(Thread.currentThread().getName());
        activeExecutionContexts.put(executionId, activeContext);

        if (sync) {
            activeContext.setWorkerThread(Thread.currentThread());
            activeContext.setWorkerId(Thread.currentThread().getName());
            try {
                runExecution(projectPath, result, testCase, execRequest, objectResolver, activeContext);
            } finally {
                activeContext.markCompleted();
                activeExecutionContexts.remove(executionId);
            }
            return ExecutionResponse.fromDomain(result);
        } else {
            executorService.submit(LoggingContext.wrap(() -> {
                activeContext.setWorkerThread(Thread.currentThread());
                activeContext.setWorkerId(Thread.currentThread().getName());
                try {
                    LoggingContext.setProjectId(projectId);
                    LoggingContext.setExecutionId(executionId);
                    LoggingContext.setTestCaseId(testCaseId);
                    runExecution(projectPath, result, testCase, execRequest, objectResolver, activeContext);
                } finally {
                    activeContext.markCompleted();
                    activeExecutionContexts.remove(executionId);
                    LoggingContext.clear();
                }
            }));
            return ExecutionResponse.fromDomain(result);
        }
    }

    /**
     * Creates and initializes a shared Playwright browser instance, context, and page
     * for reuse across sequential test cases in a test suite.
     */
    public SharedBrowserSession createSharedBrowserSession(ExecutionRequest request) {
        ExecutionRequest execRequest = request != null ? request : new ExecutionRequest();
        String sessionId = "shared-session-" + UUID.randomUUID().toString().substring(0, 8);
        com.openautomate.model.execution.BrowserEngine engine = execRequest.getBrowser() != null
                ? execRequest.getBrowser()
                : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
        log.info("Creating shared browser session '{}' (engine={}, headless={}, timeoutMs={}, traceMode={})",
                sessionId, engine, execRequest.getHeadless(), execRequest.getTimeoutMs(), execRequest.getTraceMode());

        Playwright playwright = Playwright.create();
        try {
            BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                    .setHeadless(execRequest.getHeadless())
                    .setSlowMo(execRequest.getSlowMoMs());

            BrowserType browserType = engine.resolveBrowserType(playwright);
            Browser browser = browserType.launch(launchOptions);
            BrowserContext context = browser.newContext();
            context.setDefaultTimeout(execRequest.getTimeoutMs());

            if (execRequest.getTraceMode() != TraceRecordingMode.OFF) {
                try {
                    context.tracing().start(new Tracing.StartOptions()
                            .setScreenshots(true)
                            .setSnapshots(true));
                    log.info("Initialized Playwright tracing on shared browser context");
                } catch (Exception ex) {
                    log.warn("Failed to initialize tracing on shared browser context: {}", ex.getMessage());
                }
            }

            Page page = context.newPage();

            return new SharedBrowserSession(sessionId, playwright, browser, context, page);
        } catch (Exception e) {
            try { playwright.close(); } catch (Exception ignored) {}
            throw new RuntimeException("Failed to initialize shared browser session: " + e.getMessage(), e);
        }
    }

    /**
     * Executes a test case synchronously using an existing shared browser session.
     * Preserves browser context, cookies, storage, and current page without closing them in finally.
     */
    public ExecutionResponse executeWithSession(String projectId, String testCaseId, ExecutionRequest request, SharedBrowserSession sharedSession) {
        if (sharedSession == null || sharedSession.isClosed()) {
            return startExecution(projectId, testCaseId, request, true);
        }

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        ExecutionRequest execRequest = request != null ? request : new ExecutionRequest();
        ResolvedExecutionTarget target = resolveExecutionTarget(projectPath, project, testCaseId, execRequest);
        TestCase testCase = target.testCase;
        TestObjectResolver objectResolver = target.objectResolver;

        String executionId = (execRequest.getExecutionId() != null && !execRequest.getExecutionId().isBlank())
                ? execRequest.getExecutionId().trim()
                : UUID.randomUUID().toString();
        ExecutionResult result = new ExecutionResult(executionId, projectId, testCaseId, testCase.getName());
        result.setGitCommitSha(target.commitSha);
        result.setClaimGeneration(1L);
        result.setClaimedByWorker(Thread.currentThread().getName());
        result.setClaimExpiresAt(Instant.now().plusSeconds(300));
        result.setLastHeartbeatAt(Instant.now());
        int totalSteps = testCase.getSteps() != null ? testCase.getSteps().size() : 0;
        result.setTotalSteps(totalSteps);
        result.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
        result.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
        result.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
        result.setFullPageScreenshot(execRequest.getFullPageScreenshot());
        result.setTraceMode(execRequest.getTraceMode());
        result.setDataIterationIndex(execRequest.getDataIterationIndex());
        result.setTotalIterations(execRequest.getTotalIterations());
        result.setIterationDataSummary(execRequest.getIterationDataSummary());
        result.setDatasetPath(execRequest.getDatasetPath());
        result.setDatasetSha256(execRequest.getDatasetSha256());
        result.setBrowser(execRequest.getBrowser() != null ? execRequest.getBrowser() : com.openautomate.model.execution.BrowserEngine.CHROMIUM);

        recordExecution(result);
        reportFilesystemService.recordExecutionState(result);

        ActiveExecutionContext activeContext = new ActiveExecutionContext(executionId, projectId, Thread.currentThread());
        activeContext.setClaimGeneration(result.getClaimGeneration());
        activeContext.setWorkerId(Thread.currentThread().getName());
        activeExecutionContexts.put(executionId, activeContext);

        boolean tracingChunkStarted = false;
        if (execRequest.getTraceMode() != TraceRecordingMode.OFF && sharedSession.getContext() != null) {
            try {
                sharedSession.getContext().tracing().startChunk(new Tracing.StartChunkOptions()
                        .setTitle(testCase.getName()));
                tracingChunkStarted = true;
            } catch (Exception ex) {
                log.warn("Failed to start tracing chunk in shared session for test case '{}': {}", testCase.getName(), ex.getMessage());
            }
        }

        if (heartbeatService != null) {
            heartbeatService.register(result.getExecutionId(), activeContext.getClaimGeneration(), activeContext.getWorkerId());
        }

        try {
            runExecutionOnPage(projectPath, result, testCase, execRequest, sharedSession.getPage(), objectResolver, activeContext);
        } catch (StaleWorkerFencedException swfe) {
            log.warn("Shared execution {} worker was fenced out (generation {}). Halting cleanly.",
                    result.getExecutionId(), activeContext.getClaimGeneration());
        } catch (PlaywrightException pe) {
            log.error("Playwright error during shared execution {} for test case '{}': {}", result.getExecutionId(), testCase.getName(), pe.getMessage(), pe);
            result.setStatus(ExecutionStatus.ERROR);
            result.setErrorMessage("Playwright Browser Error: " + pe.getMessage());
        } catch (Exception ex) {
            log.error("Unexpected error during shared execution {} for test case '{}': {}", result.getExecutionId(), testCase.getName(), ex.getMessage(), ex);
            result.setStatus(ExecutionStatus.ERROR);
            result.setErrorMessage("Execution Error: " + ex.getMessage());
        } finally {
            result.setEndTime(Instant.now());
            if (result.getStartTime() != null && result.getEndTime() != null) {
                result.setDurationMs(Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
            }

            // Finalize Tracing Chunk
            if (tracingChunkStarted && sharedSession.getContext() != null) {
                boolean shouldSaveTrace = execRequest.getTraceMode() == TraceRecordingMode.ALL
                        || (execRequest.getTraceMode() == TraceRecordingMode.ON_FAILURE && (result.getStatus() == ExecutionStatus.FAILED || result.getStatus() == ExecutionStatus.ERROR));

                if (shouldSaveTrace) {
                    try {
                        Path tracePath = storageService.resolveExecutionArtifactPath(projectPath, result.getProjectId(), result.getExecutionId(), "traces/trace.zip");
                        sharedSession.getContext().tracing().stopChunk(new Tracing.StopChunkOptions().setPath(tracePath));
                        long size = Files.exists(tracePath) ? Files.size(tracePath) : 0L;
                        result.setTraceArtifact(new TraceArtifact("trace.zip", "traces/trace.zip", TraceCaptureStatus.RECORDED, Instant.now(), size));
                        log.info("Saved Playwright trace chunk for execution {} at {}", result.getExecutionId(), tracePath);
                    } catch (Exception ex) {
                        log.error("Failed to export trace chunk for execution {}: {}", result.getExecutionId(), ex.getMessage(), ex);
                        result.setTraceArtifact(TraceArtifact.failed("Failed to export trace chunk: " + ex.getMessage()));
                    }
                } else {
                    try {
                        sharedSession.getContext().tracing().stopChunk();
                        result.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISCARDED));
                    } catch (Exception ex) {
                        log.warn("Failed to discard trace chunk: {}", ex.getMessage());
                    }
                }
            } else {
                result.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISABLED));
            }

            // Handle cancellation state and cleanup confirmation in shared session
            if (activeContext.isCancellationRequested()) {
                result.setCancellationReason(activeContext.getCancellationReason());
                result.setCancellationRequestedAt(activeContext.getCancellationRequestedAt());
                result.setCancelledByUserId(activeContext.getCancelledByUserId());
                boolean cleanupSuccess = true;
                try {
                    if (sharedSession.getPage() != null && sharedSession.getPage().isClosed()) {
                        cleanupSuccess = false;
                    }
                } catch (Exception ex) {
                    cleanupSuccess = false;
                }
                if (!cleanupSuccess) {
                    result.setStatus(ExecutionStatus.ERROR);
                    result.setCleanupStatus("UNCONFIRMED_TIMEOUT");
                    result.setErrorMessage("Cancellation cleanup could not be confirmed in shared session");
                } else if (result.getStatus() == ExecutionStatus.ERROR) {
                    result.setCleanupStatus("CLEAN_EXIT");
                } else if (result.getStatus() == ExecutionStatus.FAILED) {
                    result.setCleanupStatus("CLEAN_EXIT");
                } else {
                    result.setStatus(ExecutionStatus.CANCELLED);
                    result.setCleanupStatus("CLEAN_EXIT");
                }
            } else {
                if (result.getCleanupStatus() == null) {
                    result.setCleanupStatus("CLEAN_EXIT");
                }
            }

            // Persist report and export HTML/JSON
            try {
                reportFilesystemService.saveExecutionReport(projectPath, result);
            } catch (Exception ex) {
                log.error("Failed to persist execution report for {}: {}", result.getExecutionId(), ex.getMessage(), ex);
            }

            // Database status finalization for cancellation or completion with claim_generation fencing
            if (executionJpaRepository != null && activeContext != null) {
                try {
                    if (activeContext.isCancellationRequested()) {
                        int updated = executionJpaRepository.finalizeCancellationFenced(
                                result.getExecutionId(),
                                activeContext.getClaimGeneration(),
                                ExecutionStatus.CANCEL_PENDING,
                                result.getStatus(),
                                result.getCleanupStatus(),
                                result.getEndTime(),
                                result.getDurationMs()
                        );
                        if (updated == 0) {
                            log.warn("Database status finalization: zero rows updated in finalizeCancellationFenced for {}", result.getExecutionId());
                        }
                    } else {
                        int updated = executionJpaRepository.finalizeExecutionFenced(
                                result.getExecutionId(),
                                activeContext.getClaimGeneration(),
                                ExecutionStatus.RUNNING,
                                result.getStatus(),
                                result.getCleanupStatus(),
                                result.getEndTime(),
                                result.getDurationMs(),
                                result.getErrorMessage(),
                                result.getFailedStepIndex()
                        );
                        if (updated == 0) {
                            log.warn("Database status finalization: zero rows updated in finalizeExecutionFenced for {}. Worker is fenced.", result.getExecutionId());
                        }
                    }
                } catch (Exception ex) {
                    log.warn("Database status finalization for shared execution {} failed: {}", result.getExecutionId(), ex.getMessage());
                }
            }

            if (heartbeatService != null) {
                heartbeatService.unregister(result.getExecutionId());
            }

            activeContext.markCompleted();
            activeExecutionContexts.remove(executionId);

            log.info("Completed execution {} (shared session '{}') for test case '{}': status={}, duration={}ms",
                    result.getExecutionId(), sharedSession.getSessionId(), testCase.getName(), result.getStatus(), result.getDurationMs());
        }

        return ExecutionResponse.fromDomain(result);
    }

    private ResolvedExecutionTarget resolveExecutionTarget(Path projectPath, Project project, String testCaseId, ExecutionRequest execRequest) {
        ReentrantLock lock = gitRepositoryService != null ? gitRepositoryService.getProjectLock(projectPath) : null;
        if (lock != null) {
            lock.lock();
        }
        try {
            String rawRevision = execRequest.getGitRevision();
            String commitSha;
            if (gitRepositoryService != null) {
                // If no revision explicitly requested, ensure repository has no unresolved merge conflicts
                if (rawRevision == null || rawRevision.isBlank()) {
                    GitStatusResponse status = gitRepositoryService.getRepositoryStatus(projectPath);
                    if (status.getConflictingFiles() != null && !status.getConflictingFiles().isEmpty()) {
                        throw new GitOperationException("Cannot execute test: repository has unresolved merge conflicts in "
                                + status.getConflictingFiles().size() + " file(s). Please resolve conflicts before executing.");
                    }
                }
                commitSha = gitRepositoryService.resolveRevision(projectPath, rawRevision);
            } else {
                commitSha = rawRevision;
            }

            TestCase testCase = null;
            TestObjectResolver objectResolver;
            if (commitSha != null && gitRevisionDefinitionResolver != null) {
                final String targetSha = commitSha;
                testCase = gitRevisionDefinitionResolver.readTestCaseAtRevision(projectPath, targetSha, testCaseId);
                objectResolver = objectId -> gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, targetSha, objectId);
            } else {
                objectResolver = objectId -> {
                    Path objectsDir = objectFilesystemService.getObjectsDirectory(projectPath);
                    return objectFilesystemService.readObject(objectsDir, objectId).orElse(null);
                };
            }

            if (testCase == null) {
                testCase = validateTestCaseExecution(project, testCaseId);
            } else {
                Set<String> objectIds = (commitSha != null && gitRevisionDefinitionResolver != null)
                        ? gitRevisionDefinitionResolver.readAllObjectsAtRevision(projectPath, commitSha).stream().map(TestObject::getId).collect(Collectors.toSet())
                        : Collections.emptySet();
                TestCaseValidationResult valResult = validationService.validate(testCase, objectIds);
                if (!valResult.isValid() && valResult.getErrorCount() > 0) {
                    String issueSummary = valResult.getIssues().stream()
                            .map(i -> i.getMessage())
                            .collect(Collectors.joining("; "));
                    throw new TestCaseValidationException(
                            String.format("Cannot execute test case '%s' at revision %s: contains %d validation error(s). %s",
                                    testCase.getName(), commitSha, valResult.getErrorCount(), issueSummary)
                    );
                }
            }

            return new ResolvedExecutionTarget(commitSha, testCase, objectResolver);
        } finally {
            if (lock != null) {
                lock.unlock();
            }
        }
    }

    private static class ResolvedExecutionTarget {
        final String commitSha;
        final TestCase testCase;
        final TestObjectResolver objectResolver;

        ResolvedExecutionTarget(String commitSha, TestCase testCase, TestObjectResolver objectResolver) {
            this.commitSha = commitSha;
            this.testCase = testCase;
            this.objectResolver = objectResolver;
        }
    }

    private TestCase validateTestCaseExecution(Project project, String testCaseId) {
        TestCase testCase = testCaseService.getTestCaseEntity(project.getId(), testCaseId);

        // Pre-execution validation check
        Path projectPath = Paths.get(project.getPath());
        Path objectsDir = objectFilesystemService.getObjectsDirectory(projectPath);
        Set<String> objectIds = objectFilesystemService.readAllObjects(objectsDir).stream()
                .map(obj -> obj.getId())
                .collect(Collectors.toSet());

        TestCaseValidationResult valResult = validationService.validate(testCase, objectIds);
        if (!valResult.isValid() && valResult.getErrorCount() > 0) {
            String issueSummary = valResult.getIssues().stream()
                    .map(i -> i.getMessage())
                    .collect(Collectors.joining("; "));
            throw new TestCaseValidationException(
                    String.format("Cannot execute test case '%s': contains %d validation error(s). %s",
                            testCase.getName(), valResult.getErrorCount(), issueSummary)
            );
        }
        return testCase;
    }

    /**
     * Retrieves the execution result by ID within a project, reading from memory or disk.
     */
    public ExecutionResponse getExecution(String projectId, String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        ExecutionResult result = reportFilesystemService.getExecution(projectPath, projectId, executionId);
        return ExecutionResponse.fromDomain(result);
    }

    /**
     * Bounded step revalidation and gap reconciliation endpoint (Phase 05 Domain 3 §3).
     * Returns steps after sinceSequence with max page_size of 200.
     */
    public com.openautomate.dto.execution.ExecutionStepSyncResponseDto syncExecutionSteps(
            String projectId, String executionId, long sinceSequence, int pageSize) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        int boundedPageSize = Math.min(Math.max(pageSize, 1), 200);

        List<StepExecutionResult> allSteps = null;
        if (stepExecutionResultJpaRepository != null) {
            List<com.openautomate.repository.entity.StepExecutionResultEntity> entities =
                    stepExecutionResultJpaRepository.findByExecutionIdOrderByStepIndexAsc(executionId);
            if (entities != null && !entities.isEmpty()) {
                Map<String, com.openautomate.repository.entity.StepExecutionResultEntity> latestStepsByKey = new LinkedHashMap<>();
                for (com.openautomate.repository.entity.StepExecutionResultEntity se : entities) {
                    int iter = se.getDataIterationIndex();
                    int stepIdx = se.getStepIndex();
                    String key = iter + ":" + stepIdx;
                    com.openautomate.repository.entity.StepExecutionResultEntity existing = latestStepsByKey.get(key);
                    if (existing == null || se.getClaimGeneration() > existing.getClaimGeneration()) {
                        latestStepsByKey.put(key, se);
                    }
                }
                allSteps = latestStepsByKey.values().stream()
                        .sorted(Comparator.comparingInt(com.openautomate.repository.entity.StepExecutionResultEntity::getStepIndex))
                        .map(com.openautomate.repository.entity.StepExecutionResultEntity::toModel)
                        .toList();
            }
        }
        if (allSteps == null) {
            Project project = projectRegistryService.findById(projectId).orElse(null);
            if (project != null) {
                Path projectPath = Paths.get(project.getPath());
                try {
                    ExecutionResult result = reportFilesystemService.getExecution(projectPath, projectId, executionId);
                    allSteps = result.getStepResults();
                } catch (Exception ex) {
                    allSteps = List.of();
                }
            } else {
                allSteps = List.of();
            }
        }

        long latestCommittedSequence = allSteps.isEmpty() ? 0 : allSteps.size();
        List<StepExecutionResult> filtered = allSteps.stream()
                .filter(s -> s.getStepIndex() > sinceSequence)
                .toList();

        boolean hasMore = filtered.size() > boundedPageSize;
        List<StepExecutionResult> paged = hasMore ? filtered.subList(0, boundedPageSize) : filtered;

        long fromSequence = sinceSequence;
        long toSequence = paged.isEmpty() ? sinceSequence : paged.get(paged.size() - 1).getStepIndex();

        return new com.openautomate.dto.execution.ExecutionStepSyncResponseDto(
                paged, fromSequence, toSequence, hasMore, latestCommittedSequence);
    }

    /**
     * Lists execution history for a project (memory + disk reports), newest first.
     */
    public List<ExecutionSummaryResponse> listExecutions(String projectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        List<ExecutionResult> results = reportFilesystemService.listExecutions(projectPath, projectId);
        return results.stream()
                .map(ExecutionSummaryResponse::fromDomain)
                .collect(Collectors.toList());
    }

    public ActiveExecutionContext getActiveExecutionContext(String executionId) {
        return activeExecutionContexts.get(executionId);
    }

    /**
     * Cancels an in-flight or queued execution, or safely returns terminal status if already completed.
     */
    @org.springframework.transaction.annotation.Transactional
    public ExecutionResponse cancelExecution(String projectId, String executionId, String reason) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        ExecutionResult result = executionsById.get(executionId);
        if (result == null) {
            result = reportFilesystemService.getExecution(projectPath, projectId, executionId);
        }
        if (result == null) {
            throw new ExecutionNotFoundException(projectId, executionId);
        }

        if (!projectId.equals(result.getProjectId())) {
            log.warn("IDOR attempt: execution {} belongs to project {}, not requested project {}",
                    executionId, result.getProjectId(), projectId);
            throw new ExecutionNotFoundException(projectId, executionId);
        }

        // Idempotency: If already in a terminal state (PASSED, FAILED, ERROR, CANCELLED), return existing result (HTTP 200)
        if (result.getStatus().isTerminal()) {
            log.info("Execution {} is already in terminal state {}, cancellation is a no-op",
                    executionId, result.getStatus());
            return ExecutionResponse.fromDomain(result);
        }

        // Idempotency: If already CANCEL_PENDING, return current state (HTTP 202)
        if (result.getStatus() == ExecutionStatus.CANCEL_PENDING) {
            log.info("Execution {} is already in CANCEL_PENDING state", executionId);
            return ExecutionResponse.fromDomain(result);
        }

        com.openautomate.repository.entity.UserEntity currentUser = null;
        try {
            currentUser = securityService.getCurrentUser();
        } catch (Exception ignored) {}

        UUID userId = currentUser != null ? currentUser.getId() : null;
        String email = currentUser != null ? currentUser.getEmail() : null;

        Instant requestedAt = Instant.now();
        String sanitizedReason = (reason != null && !reason.isBlank()) ? reason.trim() : "User cancellation request";
        boolean wasQueued = (result.getStatus() == ExecutionStatus.QUEUED);

        if (wasQueued) {
            result.setStatus(ExecutionStatus.CANCELLED);
            result.setEndTime(requestedAt);
            result.setDurationMs(0);
        } else {
            result.setStatus(ExecutionStatus.CANCEL_PENDING);
        }
        result.setCancellationReason(sanitizedReason);
        result.setCancellationRequestedAt(requestedAt);
        result.setCancelledByUserId(userId);

        if (dispatchService != null) {
            try {
                dispatchService.cancelQueuedExecution(executionId);
            } catch (Exception ex) {
                log.warn("Failed to cancel queued dispatch task for execution {}: {}", executionId, ex.getMessage());
            }
        }

        // Signal active execution context
        ActiveExecutionContext activeContext = activeExecutionContexts.get(executionId);
        if (activeContext != null) {
            activeContext.requestCancellation(sanitizedReason, userId);
            scheduleCancellationTimeoutWatchdog(projectId, executionId, projectPath, activeContext, result);
        }

        // Update database status conditionally
        if (executionJpaRepository != null) {
            try {
                if (wasQueued) {
                    executionJpaRepository.transitionStatusConditionally(
                            executionId,
                            ExecutionStatus.QUEUED,
                            ExecutionStatus.CANCELLED,
                            requestedAt,
                            sanitizedReason
                    );
                } else {
                    executionJpaRepository.transitionStatusConditionally(
                            executionId,
                            ExecutionStatus.RUNNING,
                            ExecutionStatus.CANCEL_PENDING,
                            requestedAt,
                            sanitizedReason
                    );
                }
            } catch (Exception ex) {
                log.warn("Database status transition for execution {} failed: {}", executionId, ex.getMessage());
            }
        }

        // Record security audit event transactionally
        if (securityAuditService != null) {
            securityAuditService.recordProjectAuditEventTransactional(
                    "EXECUTION_CANCEL_REQUESTED",
                    userId,
                    email,
                    projectId,
                    java.util.Map.of(
                            "executionId", executionId,
                            "testCaseId", result.getTestCaseId() != null ? result.getTestCaseId() : "",
                            "reason", sanitizedReason
                    )
            );
        }

        reportFilesystemService.recordExecutionState(result);
        log.info("Execution {} transitioned to CANCEL_PENDING (requested by user {})", executionId, email);

        return ExecutionResponse.fromDomain(result);
    }

    private void scheduleCancellationTimeoutWatchdog(String projectId, String executionId, Path projectPath, ActiveExecutionContext activeContext, ExecutionResult result) {
        cleanupWatchdogExecutor.schedule(LoggingContext.wrap(() -> {
            try {
                LoggingContext.setProjectId(projectId);
                LoggingContext.setExecutionId(executionId);
                if (activeContext != null && !activeContext.isCompleted()) {
                    log.warn("Cancellation cleanup for execution {} exceeded timeout ({}ms). Enforcing UNCONFIRMED_TIMEOUT.",
                            executionId, cleanupTimeoutMs);
                    Thread worker = activeContext.getWorkerThread();
                    if (worker != null) {
                        worker.interrupt();
                    }
                    if (result.getStatus() == ExecutionStatus.CANCEL_PENDING) {
                        result.setStatus(ExecutionStatus.ERROR);
                        result.setCleanupStatus("UNCONFIRMED_TIMEOUT");
                        result.setErrorMessage("Cancellation cleanup timed out: worker failed to complete teardown within timeout threshold");
                        result.setEndTime(Instant.now());
                        if (result.getStartTime() != null) {
                            result.setDurationMs(Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
                        }
                        reportFilesystemService.recordExecutionState(result);
                        try {
                            reportFilesystemService.saveExecutionReport(projectPath, result);
                        } catch (Exception ex) {
                            log.warn("Failed to persist execution report on cleanup timeout: {}", ex.getMessage());
                        }
                        if (executionJpaRepository != null) {
                            try {
                                executionJpaRepository.finalizeCancellation(
                                        executionId,
                                        ExecutionStatus.CANCEL_PENDING,
                                        ExecutionStatus.ERROR,
                                        "UNCONFIRMED_TIMEOUT",
                                        result.getEndTime(),
                                        result.getDurationMs()
                                );
                            } catch (Exception ex) {
                                log.warn("Failed to update database for execution {} timeout: {}", executionId, ex.getMessage());
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                log.error("Error in cancellation cleanup watchdog for execution {}: {}", executionId, t.getMessage(), t);
            } finally {
                LoggingContext.clear();
            }
        }), cleanupTimeoutMs, TimeUnit.MILLISECONDS);
    }

    private void runExecution(Path projectPath, ExecutionResult result, TestCase testCase, ExecutionRequest request, TestObjectResolver objectResolver) {
        runExecution(projectPath, result, testCase, request, objectResolver, activeExecutionContexts.get(result.getExecutionId()));
    }

    private void runExecution(Path projectPath, ExecutionResult result, TestCase testCase, ExecutionRequest request, TestObjectResolver objectResolver, ActiveExecutionContext activeContext) {
        log.info("Starting execution {} for test case '{}' ({}) in project {}",
                result.getExecutionId(), testCase.getName(), testCase.getId(), result.getProjectId());

        // Fast-path: If cancellation was requested before execution actually started
        if (activeContext != null && activeContext.isCancellationRequested()) {
            log.info("Execution {} was cancelled before start. Skipping all steps.", result.getExecutionId());
            List<TestStep> steps = testCase.getSteps() != null ? testCase.getSteps() : List.of();
            for (int i = 0; i < steps.size(); i++) {
                TestStep step = steps.get(i);
                StepExecutionResult skipped = new StepExecutionResult(step.getId(), i + 1, step.getName(), step.getAction());
                skipped.setStatus(StepExecutionStatus.SKIPPED);
                skipped.setDurationMs(0);
                result.getStepResults().add(skipped);
            }
            result.setStatus(ExecutionStatus.CANCELLED);
            result.setCleanupStatus("CLEAN_EXIT");
            result.setCancellationReason(activeContext.getCancellationReason());
            result.setCancellationRequestedAt(activeContext.getCancellationRequestedAt());
            result.setCancelledByUserId(activeContext.getCancelledByUserId());
            result.setEndTime(Instant.now());
            if (result.getStartTime() != null) {
                result.setDurationMs(Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
            }
            reportFilesystemService.saveExecutionReport(projectPath, result);
            return;
        }

        int timeoutMs = request.getTimeoutMs();
        Playwright playwright = null;
        Browser browser = null;
        BrowserContext context = null;
        Page page = null;
        boolean tracingStarted = false;

        if (heartbeatService != null) {
            heartbeatService.register(result.getExecutionId(), activeContext.getClaimGeneration(), activeContext.getWorkerId());
        }

        com.openautomate.model.execution.BrowserEngine engine = request.getBrowser() != null
                ? request.getBrowser()
                : com.openautomate.model.execution.BrowserEngine.CHROMIUM;
        result.setBrowser(engine);

        try {
            playwright = Playwright.create();
            BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                    .setHeadless(request.getHeadless())
                    .setSlowMo(request.getSlowMoMs());

            BrowserType browserType = engine.resolveBrowserType(playwright);
            browser = browserType.launch(launchOptions);
            context = browser.newContext();
            context.setDefaultTimeout(timeoutMs);

            if (request.getTraceMode() != TraceRecordingMode.OFF) {
                try {
                    context.tracing().start(new Tracing.StartOptions()
                            .setScreenshots(true)
                            .setSnapshots(true));
                    tracingStarted = true;
                } catch (Exception ex) {
                    log.warn("Failed to start Playwright tracing: {}", ex.getMessage());
                }
            }

            page = context.newPage();

            runExecutionOnPage(projectPath, result, testCase, request, page, objectResolver, activeContext);

        } catch (StaleWorkerFencedException swfe) {
            log.warn("Execution {} worker was fenced out (generation {}). Halting cleanly.",
                    result.getExecutionId(), activeContext.getClaimGeneration());
        } catch (PlaywrightException pe) {
            log.error("Playwright browser infrastructure error during execution {}: {}", result.getExecutionId(), pe.getMessage(), pe);
            result.setStatus(ExecutionStatus.ERROR);
            result.setErrorMessage("Playwright Browser Error: " + pe.getMessage() +
                    ". Verify Chromium binaries via 'mvn exec:java -e -D exec.mainClass=com.microsoft.playwright.CLI -D exec.args=\"install chromium\"'.");
        } catch (Exception ex) {
            log.error("Unexpected execution error in execution {}: {}", result.getExecutionId(), ex.getMessage(), ex);
            result.setStatus(ExecutionStatus.ERROR);
            result.setErrorMessage("Execution Error: " + ex.getMessage());
        } finally {
            result.setEndTime(Instant.now());
            if (result.getStartTime() != null && result.getEndTime() != null) {
                result.setDurationMs(Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
            }

            // Finalize Tracing
            if (tracingStarted && context != null) {
                boolean shouldSaveTrace = request.getTraceMode() == TraceRecordingMode.ALL
                        || (request.getTraceMode() == TraceRecordingMode.ON_FAILURE && (result.getStatus() == ExecutionStatus.FAILED || result.getStatus() == ExecutionStatus.ERROR));

                if (shouldSaveTrace) {
                    try {
                        Path tracePath = storageService.resolveExecutionArtifactPath(projectPath, result.getProjectId(), result.getExecutionId(), "traces/trace.zip");
                        context.tracing().stop(new Tracing.StopOptions().setPath(tracePath));
                        long size = Files.exists(tracePath) ? Files.size(tracePath) : 0L;
                        String sha256 = Files.exists(tracePath) ? storageService.computeSha256(tracePath) : null;
                        result.setTraceArtifact(new TraceArtifact("trace.zip", "traces/trace.zip", TraceCaptureStatus.RECORDED, Instant.now(), size, sha256, "application/zip"));
                        log.info("Saved Playwright trace for execution {} at {} (size: {} bytes, sha256: {})",
                                result.getExecutionId(), tracePath, size, sha256);
                    } catch (Exception ex) {
                        log.error("Failed to export trace for execution {}: {}", result.getExecutionId(), ex.getMessage(), ex);
                        result.setTraceArtifact(TraceArtifact.failed("Failed to export trace: " + ex.getMessage()));
                    }
                } else {
                    try {
                        context.tracing().stop();
                        result.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISCARDED));
                    } catch (Exception ex) {
                        log.warn("Failed to discard trace: {}", ex.getMessage());
                    }
                }
            } else {
                result.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISABLED));
            }

            // Guaranteed cleanup of Playwright resources on worker thread
            boolean cleanupSuccess = true;
            if (page != null) {
                try { page.close(); } catch (Exception ex) { cleanupSuccess = false; log.warn("Page close failed: {}", ex.getMessage()); }
            }
            if (context != null) {
                try { context.close(); } catch (Exception ex) { cleanupSuccess = false; log.warn("Context close failed: {}", ex.getMessage()); }
            }
            if (browser != null) {
                try { browser.close(); } catch (Exception ex) { cleanupSuccess = false; log.warn("Browser close failed: {}", ex.getMessage()); }
            }
            if (playwright != null) {
                try { playwright.close(); } catch (Exception ex) { cleanupSuccess = false; log.warn("Playwright close failed: {}", ex.getMessage()); }
            }

            // Lifecycle correctness: handle cancellation and cleanup confirmation
            if (activeContext != null && activeContext.isCancellationRequested()) {
                result.setCancellationReason(activeContext.getCancellationReason());
                result.setCancellationRequestedAt(activeContext.getCancellationRequestedAt());
                result.setCancelledByUserId(activeContext.getCancelledByUserId());
                if (!cleanupSuccess) {
                    result.setStatus(ExecutionStatus.ERROR);
                    result.setCleanupStatus("UNCONFIRMED_TIMEOUT");
                    result.setErrorMessage("Cancellation cleanup could not be confirmed: Playwright resource close failed");
                    log.error("Execution {} cancelled but cleanup unconfirmed -> ERROR (UNCONFIRMED_TIMEOUT)", result.getExecutionId());
                } else if (result.getStatus() == ExecutionStatus.ERROR) {
                    // Precedence: ERROR > CANCELLED
                    result.setCleanupStatus("CLEAN_EXIT");
                    log.info("Execution {} encountered ERROR before/during cancellation; preserving ERROR (ERROR > CANCELLED)", result.getExecutionId());
                } else if (result.getStatus() == ExecutionStatus.FAILED) {
                    // Precedence: completed failed test retains FAILED outcome
                    result.setCleanupStatus("CLEAN_EXIT");
                    log.info("Execution {} failed before cancellation took effect; preserving FAILED", result.getExecutionId());
                } else {
                    result.setStatus(ExecutionStatus.CANCELLED);
                    result.setCleanupStatus("CLEAN_EXIT");
                    log.info("Execution {} cancelled cleanly (CLEAN_EXIT)", result.getExecutionId());
                }
            } else {
                if (result.getCleanupStatus() == null) {
                    result.setCleanupStatus(cleanupSuccess ? "CLEAN_EXIT" : "UNCONFIRMED_TIMEOUT");
                }
            }

            // Persist report and export HTML/JSON
            try {
                reportFilesystemService.saveExecutionReport(projectPath, result);
            } catch (Exception ex) {
                log.error("Failed to persist execution report for {}: {}", result.getExecutionId(), ex.getMessage(), ex);
            }

            // Database status finalization with claim_generation fencing
            if (executionJpaRepository != null && activeContext != null) {
                try {
                    if (activeContext.isCancellationRequested()) {
                        int updated = executionJpaRepository.finalizeCancellationFenced(
                                result.getExecutionId(),
                                activeContext.getClaimGeneration(),
                                ExecutionStatus.CANCEL_PENDING,
                                result.getStatus(),
                                result.getCleanupStatus(),
                                result.getEndTime(),
                                result.getDurationMs()
                        );
                        if (updated == 0) {
                            log.warn("Database status finalization: zero rows updated in finalizeCancellationFenced for {}", result.getExecutionId());
                        }
                    } else {
                        int updated = executionJpaRepository.finalizeExecutionFenced(
                                result.getExecutionId(),
                                activeContext.getClaimGeneration(),
                                ExecutionStatus.RUNNING,
                                result.getStatus(),
                                result.getCleanupStatus(),
                                result.getEndTime(),
                                result.getDurationMs(),
                                result.getErrorMessage(),
                                result.getFailedStepIndex()
                        );
                        if (updated == 0) {
                            log.warn("Database status finalization: zero rows updated in finalizeExecutionFenced for {}. Worker is fenced.", result.getExecutionId());
                        }
                    }
                } catch (Exception ex) {
                    log.warn("Database status finalization for execution {} failed: {}", result.getExecutionId(), ex.getMessage());
                }
            }

            if (heartbeatService != null) {
                heartbeatService.unregister(result.getExecutionId());
            }

            log.info("Completed execution {} for test case '{}': status={}, duration={}ms",
                    result.getExecutionId(), testCase.getName(), result.getStatus(), result.getDurationMs());
        }
    }

    private void runExecutionOnPage(Path projectPath, ExecutionResult result, TestCase testCase, ExecutionRequest request, Page page, TestObjectResolver objectResolver, ActiveExecutionContext activeContext) {
        int timeoutMs = request.getTimeoutMs();
        List<TestStep> steps = testCase.getSteps() != null ? testCase.getSteps() : List.of();
        boolean hadFailure = false;

        java.util.Map<String, String> rowVariables = request.getIterationVariables();
        int currentIteration = request.getDataIterationIndex() != null ? request.getDataIterationIndex() : 1;

        Path executionArtifactDir = projectPath.resolve("artifacts").resolve(result.getExecutionId());
        try (BrowserSessionContext sessionContext = new BrowserSessionContext(page.context(), page, executionArtifactDir, result.getExecutionId())) {
            long testCaseDeadlineNano = System.nanoTime() + ((long) timeoutMs * 1_000_000L);
            sessionContext.setTestCaseDeadlineNano(testCaseDeadlineNano);
            for (int i = 0; i < steps.size(); i++) {
                TestStep rawStep = steps.get(i);
                int stepIndex = i + 1;

                TestStep step = (rowVariables != null && !rowVariables.isEmpty() && variableInterpolator != null)
                        ? variableInterpolator.interpolateStep(rawStep, rowVariables, null)
                        : rawStep;

                if (hadFailure) {
                    StepExecutionResult skipped = new StepExecutionResult(step.getId(), stepIndex, step.getName(), step.getAction());
                    skipped.setStatus(StepExecutionStatus.SKIPPED);
                    skipped.setDurationMs(0);
                    skipped.setClaimGeneration(activeContext != null ? activeContext.getClaimGeneration() : 1L);
                    skipped.setDataIterationIndex(currentIteration);
                    result.getStepResults().add(skipped);
                    continue;
                }

                // Fencing check before starting step
                if (activeContext != null && (activeContext.isFenced() || (heartbeatService != null && heartbeatService.isFenced(result.getExecutionId())))) {
                    log.warn("Execution {} worker is fenced out. Halting before step {} ('{}')",
                            result.getExecutionId(), stepIndex, step.getName());
                    throw new StaleWorkerFencedException(result.getExecutionId(), activeContext.getClaimGeneration(), null);
                }

                // Cooperative cancellation check before starting the step
                if (activeContext != null && activeContext.isCancellationRequested()) {
                    sessionContext.setCancelled(true);
                    log.info("Execution {} was cancelled. Halting before step {} ('{}')",
                            result.getExecutionId(), stepIndex, step.getName());
                    for (int j = i; j < steps.size(); j++) {
                        TestStep remStep = steps.get(j);
                        StepExecutionResult skipped = new StepExecutionResult(remStep.getId(), j + 1, remStep.getName(), remStep.getAction());
                        skipped.setStatus(StepExecutionStatus.SKIPPED);
                        skipped.setDurationMs(0);
                        skipped.setClaimGeneration(activeContext != null ? activeContext.getClaimGeneration() : 1L);
                        skipped.setDataIterationIndex(currentIteration);
                        result.getStepResults().add(skipped);
                    }
                    result.setStatus(ExecutionStatus.CANCEL_PENDING);
                    break;
                }

                // Pre-step screenshot if requested
                if (request.getScreenshotBeforeStep()) {
                    Page activePage = sessionContext.getActivePage();
                    captureStepScreenshot(activePage, projectPath, result, stepIndex, ScreenshotPhase.BEFORE_STEP, request.getFullPageScreenshot());
                }

                Path resourceBaseDir = projectPath.resolve("resources");
                StepExecutionResult stepResult = stepExecutor.executeStep(
                        sessionContext,
                        result.getProjectId(),
                        step,
                        stepIndex,
                        timeoutMs,
                        objectResolver,
                        resourceBaseDir
                );
                stepResult.setClaimGeneration(activeContext != null ? activeContext.getClaimGeneration() : 1L);
                stepResult.setDataIterationIndex(currentIteration);
                result.getStepResults().add(stepResult);

                if (stepResult.getDownloadArtifact() != null) {
                    DownloadArtifact dl = stepResult.getDownloadArtifact();
                    result.getDownloads().add(dl);
                }

                if (stepResult.getStatus() == StepExecutionStatus.FAILED) {
                    hadFailure = true;
                    result.setStatus(ExecutionStatus.FAILED);
                    result.setFailedStepIndex(stepIndex);
                    result.setErrorMessage(String.format("Step %d ('%s') failed: %s",
                            stepIndex, step.getName(), stepResult.getErrorMessage()));
                    result.setFailureDetails(stepResult.getFailureDetails());

                    if (request.getScreenshotOnFailure()) {
                        Page activePage = sessionContext.getActivePage();
                        captureStepScreenshot(activePage, projectPath, result, stepIndex, ScreenshotPhase.FAILURE, request.getFullPageScreenshot());
                    }
                } else if (stepResult.getStatus() == StepExecutionStatus.ERROR) {
                    hadFailure = true;
                    result.setStatus(ExecutionStatus.ERROR);
                    result.setFailedStepIndex(stepIndex);
                    result.setErrorMessage(String.format("Step %d ('%s') encountered error: %s",
                            stepIndex, step.getName(), stepResult.getErrorMessage()));
                    result.setFailureDetails(stepResult.getFailureDetails());

                    if (request.getScreenshotOnFailure()) {
                        Page activePage = sessionContext.getActivePage();
                        captureStepScreenshot(activePage, projectPath, result, stepIndex, ScreenshotPhase.FAILURE, request.getFullPageScreenshot());
                    }
                } else {
                    // Post-step screenshot if requested
                    if (request.getScreenshotAfterStep()) {
                        Page activePage = sessionContext.getActivePage();
                        captureStepScreenshot(activePage, projectPath, result, stepIndex, ScreenshotPhase.AFTER_STEP, request.getFullPageScreenshot());
                    }
                }
            }

            if (!hadFailure) {
                if (activeContext != null && activeContext.isCancellationRequested()) {
                    result.setStatus(ExecutionStatus.CANCEL_PENDING);
                } else {
                    result.setStatus(ExecutionStatus.PASSED);
                }
            }
        }
    }

    private void captureStepScreenshot(Page page, Path projectPath, ExecutionResult result, int stepIndex, ScreenshotPhase phase, boolean fullPage) {
        if (page == null) return;
        try {
            if (page.isClosed()) return;
            byte[] bytes = page.screenshot(new Page.ScreenshotOptions()
                    .setFullPage(fullPage)
                    .setTimeout(5000));
            String filename = "step_" + stepIndex + "_" + phase.name().toLowerCase() + ".png";
            String relativeKey = "screenshots/" + filename;
            StoredArtifactMetadata meta = storageService.storeArtifact(projectPath, result.getProjectId(), result.getExecutionId(), relativeKey, bytes);

            ScreenshotArtifact artifact = new ScreenshotArtifact(
                    UUID.randomUUID().toString(),
                    stepIndex,
                    phase,
                    filename,
                    relativeKey,
                    meta.getStoredAt(),
                    meta.getFileSizeBytes(),
                    meta.getSha256Hash(),
                    meta.getContentType()
            );
            result.getScreenshots().add(artifact);

            // Associate with the corresponding step result
            for (StepExecutionResult stepRes : result.getStepResults()) {
                if (stepRes.getStepIndex() == stepIndex) {
                    stepRes.setScreenshotFilename(filename);
                    break;
                }
            }
            log.debug("Captured {} screenshot for step {} in execution {}", phase, stepIndex, result.getExecutionId());
        } catch (Exception ex) {
            log.warn("Failed to capture {} screenshot for step {} in execution {}: {}",
                    phase, stepIndex, result.getExecutionId(), ex.getMessage());
        }
    }

    private void recordExecution(ExecutionResult result) {
        executionsById.put(result.getExecutionId(), result);

        Deque<ExecutionResult> history = projectExecutions.computeIfAbsent(
                result.getProjectId(), k -> new ArrayDeque<>()
        );

        synchronized (history) {
            history.addFirst(result);
            while (history.size() > MAX_HISTORY_PER_PROJECT) {
                ExecutionResult removed = history.removeLast();
                if (removed != null) {
                    executionsById.remove(removed.getExecutionId());
                }
            }
        }
    }

    private ExecutionResponse waitForDistributedExecutionCompletion(Path projectPath, String projectId, String executionId, Integer timeoutMs, ActiveExecutionContext activeContext) {
        int timeout = (timeoutMs != null && timeoutMs > 0 ? timeoutMs : 15000);
        long maxWaitMs = Math.max(timeout * 3L, 60000L);
        long startTime = System.currentTimeMillis();
        long pollIntervalMs = 250L;

        while (System.currentTimeMillis() - startTime < maxWaitMs) {
            if (activeContext != null && activeContext.isCancellationRequested()) {
                log.info("Distributed execution {} cancellation detected during synchronous wait", executionId);
                break;
            }

            try {
                ExecutionResult current = reportFilesystemService.getExecution(projectPath, projectId, executionId);
                if (current != null && current.getStatus() != null && current.getStatus().isTerminal()) {
                    log.info("Synchronous distributed execution {} completed with terminal status: {}", executionId, current.getStatus());
                    return ExecutionResponse.fromDomain(current);
                }
            } catch (Exception ex) {
                log.debug("Polling status for distributed execution {}: {}", executionId, ex.getMessage());
            }

            try {
                Thread.sleep(pollIntervalMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                log.warn("Synchronous wait interrupted for distributed execution {}", executionId);
                break;
            }
        }

        ExecutionResult lastResult = null;
        try {
            lastResult = reportFilesystemService.getExecution(projectPath, projectId, executionId);
        } catch (Exception ex) {
            log.warn("Failed to retrieve final execution state for {}: {}", executionId, ex.getMessage());
        }

        if (lastResult == null || lastResult.getStatus() == null || !lastResult.getStatus().isTerminal()) {
            log.warn("Synchronous wait for distributed execution {} exceeded threshold of {}ms", executionId, maxWaitMs);
        }
        return lastResult != null ? ExecutionResponse.fromDomain(lastResult) : null;
    }

    private com.openautomate.dto.grid.ExecutionAssignmentPackage.TestCasePayloadDto mapTestCaseToPayload(TestCase tc) {
        List<com.openautomate.dto.grid.ExecutionAssignmentPackage.TestStepPayloadDto> stepDtos = new ArrayList<>();
        if (tc.getSteps() != null) {
            for (int i = 0; i < tc.getSteps().size(); i++) {
                TestStep s = tc.getSteps().get(i);
                com.openautomate.dto.grid.ExecutionAssignmentPackage.TestStepPayloadDto dto = new com.openautomate.dto.grid.ExecutionAssignmentPackage.TestStepPayloadDto();
                dto.setId(s.getId());
                dto.setStepIndex(i);
                dto.setName(s.getName());
                dto.setAction(s.getAction() != null ? s.getAction().name() : null);
                if (s.getParameters() != null) {
                    dto.setParameters(s.getParameters());
                    Object url = s.getParameters().get("url");
                    if (url != null) dto.setTargetUrl(url.toString());
                    Object text = s.getParameters().get("text");
                    if (text != null) dto.setInputText(text.toString());
                }
                dto.setTargetObjectId(s.getObjectId());
                stepDtos.add(dto);
            }
        }
        return new com.openautomate.dto.grid.ExecutionAssignmentPackage.TestCasePayloadDto(tc.getId(), tc.getName(), stepDtos);
    }

    private java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> mapObjectsToPayload(TestCase tc, TestObjectResolver resolver) {
        java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> map = new java.util.HashMap<>();
        if (tc.getSteps() != null && resolver != null) {
            for (TestStep s : tc.getSteps()) {
                if (s.getObjectId() != null && !s.getObjectId().isBlank()) {
                    collectObjectPayload(s.getObjectId(), resolver, map);
                }
                if (s.getParameters() != null) {
                    Object triggerObj = s.getParameters().get("triggerObjectId");
                    if (triggerObj != null && !triggerObj.toString().isBlank()) {
                        collectObjectPayload(triggerObj.toString().trim(), resolver, map);
                    }
                    Object optionObj = s.getParameters().get("optionObjectId");
                    if (optionObj != null && !optionObj.toString().isBlank()) {
                        collectObjectPayload(optionObj.toString().trim(), resolver, map);
                    }
                }
            }
        }
        return map;
    }

    private void collectObjectPayload(String objId, TestObjectResolver resolver, java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> map) {
        if (objId == null || objId.isBlank() || map.containsKey(objId)) {
            return;
        }
        TestObject obj = resolver.resolveObject(objId);
        if (obj != null) {
            List<com.openautomate.dto.grid.ExecutionAssignmentPackage.LocatorPayloadDto> locDtos = new ArrayList<>();
            if (obj.getLocators() != null) {
                for (com.openautomate.model.TestObjectLocator l : obj.getLocators()) {
                    locDtos.add(new com.openautomate.dto.grid.ExecutionAssignmentPackage.LocatorPayloadDto(
                            l.getStrategy() != null ? l.getStrategy().name() : null,
                            l.getValue(),
                            l.getPriority(),
                            l.isEnabled(),
                            l.getExact()
                    ));
                }
            }
            List<com.openautomate.dto.grid.ExecutionAssignmentPackage.FrameAncestryPayloadDto> ancDtos = new ArrayList<>();
            if (obj.getFrameAncestry() != null) {
                for (com.openautomate.model.FrameAncestryEntry fa : obj.getFrameAncestry()) {
                    List<com.openautomate.dto.grid.ExecutionAssignmentPackage.LocatorPayloadDto> faLocs = new ArrayList<>();
                    if (fa.getLocators() != null) {
                        for (com.openautomate.model.TestObjectLocator l : fa.getLocators()) {
                            faLocs.add(new com.openautomate.dto.grid.ExecutionAssignmentPackage.LocatorPayloadDto(
                                    l.getStrategy() != null ? l.getStrategy().name() : null,
                                    l.getValue(),
                                    l.getPriority(),
                                    l.isEnabled(),
                                    l.getExact()
                            ));
                        }
                    }
                    ancDtos.add(new com.openautomate.dto.grid.ExecutionAssignmentPackage.FrameAncestryPayloadDto(
                            fa.getLevel(), fa.getFrameName(), fa.getExpectedUrlPattern(), faLocs));
                }
            }
            map.put(objId, new com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto(
                    obj.getId(),
                    obj.getName(),
                    obj.getSchemaVersion() != null ? obj.getSchemaVersion() : "2.0",
                    obj.getTargetScope() != null ? obj.getTargetScope().name() : "ROOT_DOCUMENT",
                    obj.isIframeContainer(),
                    ancDtos,
                    locDtos
            ));
        }
    }

    @PreDestroy
    public void shutdown() {
        executorService.shutdown();
        cleanupWatchdogExecutor.shutdown();
    }
}
