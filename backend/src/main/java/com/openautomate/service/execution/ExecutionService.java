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
import com.openautomate.model.execution.*;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.ConditionClause;
import com.openautomate.model.flow.ConditionalNode;
import com.openautomate.model.flow.LoopNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.flow.TestNodeTreeWalker;
import com.openautomate.model.flow.VariableNode;
import com.openautomate.model.flow.WaitNode;
import com.openautomate.service.execution.flow.*;
import com.openautomate.repository.entity.ExecutionEntity;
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
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.io.IOException;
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
 * Manages execution lifecycle, browser lifecycle, step sequencing, screenshot
 * capture,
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
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.healing.BackendHealingProposalPublisherFactory healingProposalPublisherFactory;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.healing.ElementFingerprintService elementFingerprintService;

    public void setHealingProposalPublisherFactory(
            com.openautomate.service.healing.BackendHealingProposalPublisherFactory healingProposalPublisherFactory) {
        this.healingProposalPublisherFactory = healingProposalPublisherFactory;
    }

    public void setElementFingerprintService(
            com.openautomate.service.healing.ElementFingerprintService elementFingerprintService) {
        this.elementFingerprintService = elementFingerprintService;
    }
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
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.FlowComponentService flowComponentService;
    private final com.openautomate.service.grid.ExecutionDispatchService dispatchService;
    private com.openautomate.service.data.DataProviderExecutionOrchestrator dataProviderExecutionOrchestrator;
    private com.openautomate.service.websocket.ExecutionPubSubBridge executionPubSubBridge;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.telemetry.PlaywrightStepMetricsService stepMetricsService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.telemetry.PlatformExecutionMetricsService platformExecutionMetricsService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.repository.ExecutionArtifactJpaRepository artifactJpaRepository;

    @Autowired(required = false)
    public void setDataProviderExecutionOrchestrator(
            com.openautomate.service.data.DataProviderExecutionOrchestrator dataProviderExecutionOrchestrator) {
        this.dataProviderExecutionOrchestrator = dataProviderExecutionOrchestrator;
    }

    @Autowired(required = false)
    public void setExecutionPubSubBridge(
            com.openautomate.service.websocket.ExecutionPubSubBridge executionPubSubBridge) {
        this.executionPubSubBridge = executionPubSubBridge;
    }

    private final ExecutorService executorService = Executors.newCachedThreadPool();
    private final ScheduledExecutorService cleanupWatchdogExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "execution-cleanup-watchdog");
        t.setDaemon(true);
        return t;
    });

    private volatile long cleanupTimeoutMs = 10000; // 10s default

    // In-memory execution history: executionId -> ExecutionResult
    private final ConcurrentHashMap<String, ExecutionResult> executionsById = new ConcurrentHashMap<>();
    // In-memory project execution deque: projectId -> Deque of ExecutionResults
    // (newest first)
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
        private final java.util.concurrent.atomic.AtomicBoolean cancellationRequested = new java.util.concurrent.atomic.AtomicBoolean(
                false);
        private volatile String cancellationReason;
        private volatile Instant cancellationRequestedAt;
        private volatile UUID cancelledByUserId;
        private final java.util.concurrent.CountDownLatch completionLatch = new java.util.concurrent.CountDownLatch(1);
        private volatile long claimGeneration = 1L;
        private volatile String workerId;
        private final java.util.concurrent.atomic.AtomicBoolean fenced = new java.util.concurrent.atomic.AtomicBoolean(
                false);
        private volatile BrowserSessionContext sessionContext;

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

        public BrowserSessionContext getSessionContext() {
            return sessionContext;
        }

        public void setSessionContext(BrowserSessionContext sessionContext) {
            this.sessionContext = sessionContext;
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
        this.projectRegistryService = java.util.Objects.requireNonNull(projectRegistryService,
                "ProjectRegistryService must not be null");
        this.testCaseService = java.util.Objects.requireNonNull(testCaseService, "TestCaseService must not be null");
        this.validationService = java.util.Objects.requireNonNull(validationService,
                "TestCaseValidationService must not be null");
        this.objectFilesystemService = java.util.Objects.requireNonNull(objectFilesystemService,
                "ObjectRepositoryFilesystemService must not be null");
        this.stepExecutor = java.util.Objects.requireNonNull(stepExecutor, "StepExecutor must not be null");
        this.storageService = java.util.Objects.requireNonNull(storageService,
                "ArtifactStorageService must not be null");
        this.reportFilesystemService = java.util.Objects.requireNonNull(reportFilesystemService,
                "ExecutionReportFilesystemService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.gitRevisionDefinitionResolver = gitRevisionDefinitionResolver;
        this.securityService = java.util.Objects.requireNonNull(securityService,
                "ProjectSecurityService must not be null");
        this.executionJpaRepository = executionJpaRepository;
        this.stepExecutionResultJpaRepository = stepExecutionResultJpaRepository;
        this.securityAuditService = securityAuditService;
        this.heartbeatService = heartbeatService;
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator
                : new com.openautomate.service.data.VariableInterpolator();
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
                new com.openautomate.service.storage.LocalFilesystemArtifactStorageService(
                        (com.openautomate.config.OpenAutomateProperties) null, projectRegistryService),
                new ExecutionReportFilesystemService(
                        new com.openautomate.service.storage.LocalFilesystemArtifactStorageService(
                                (com.openautomate.config.OpenAutomateProperties) null, projectRegistryService),
                        new ExecutionReportExporter()),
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
     * @param request    optional execution configuration (headless, timeout,
     *                   screenshot, trace)
     * @param sync       if true, blocks until execution completes; if false, runs
     *                   asynchronously
     * @return ExecutionResponse representing current status
     */
    @Autowired(required = false)
    private ExecutionTargetResolver executionTargetResolver;

    private static final ExecutionTargetResolver DEFAULT_TARGET_RESOLVER = new ExecutionTargetResolver();

    private ExecutionTargetResolver getTargetResolver() {
        return executionTargetResolver != null ? executionTargetResolver : DEFAULT_TARGET_RESOLVER;
    }

    public ExecutionResponse startExecution(String projectId, String testCaseId, ExecutionRequest request,
            boolean sync) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        ExecutionRequest execRequest = request != null ? request : new ExecutionRequest();
        ExecutionTargetResolver.ResolvedTarget resolvedTarget = getTargetResolver().resolve(execRequest, dispatchService);
        ResolvedExecutionTarget target = resolveExecutionTarget(projectPath, project, testCaseId, execRequest);
        TestCase testCase = target.testCase;
        TestObjectResolver objectResolver = target.objectResolver;

        if (dataProviderExecutionOrchestrator != null
                && dataProviderExecutionOrchestrator.shouldExpand(testCase, execRequest)) {
            return executeMultiIteration(projectPath, project, testCase, execRequest, objectResolver, sync);
        }

        String executionId = (execRequest.getExecutionId() != null && !execRequest.getExecutionId().isBlank())
                ? execRequest.getExecutionId().trim()
                : UUID.randomUUID().toString();
        ExecutionResult result = new ExecutionResult(executionId, projectId, testCaseId, testCase.getName());
        result.setGitCommitSha(target.commitSha);
        result.setClaimGeneration(1L);
        result.setClaimedByWorker(Thread.currentThread().getName());
        result.setClaimExpiresAt(Instant.now().plusSeconds(300));
        result.setLastHeartbeatAt(Instant.now());
        int totalSteps = TestNodeTreeWalker.countTotalNodes(testCase.getNodes());
        result.setTotalSteps(totalSteps);
        result.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
        result.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
        result.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
        result.setFullPageScreenshot(execRequest.getFullPageScreenshot());
        result.setTraceMode(execRequest.getTraceMode());
        result.setParentExecutionId(execRequest.getParentExecutionId());
        result.setSuiteExecutionId(execRequest.getSuiteExecutionId());
        result.setDataIterationIndex(execRequest.getDataIterationIndex());
        result.setTotalIterations(execRequest.getTotalIterations());
        result.setIterationDataSummary(execRequest.getIterationDataSummary());
        result.setDatasetPath(execRequest.getDatasetPath());
        result.setDatasetSha256(execRequest.getDatasetSha256());
        result.setBrowser(execRequest.getBrowser() != null ? execRequest.getBrowser()
                : com.openautomate.model.execution.BrowserEngine.CHROMIUM);
        result.setRecordVideo(execRequest.getRecordVideo());
        result.setCaptureConsoleLogs(execRequest.getCaptureConsoleLogs());
        result.setExecutionTarget(resolvedTarget.executionTarget());
        result.setTargetWorkerId(resolvedTarget.targetWorkerId());

        recordExecution(result);
        reportFilesystemService.recordExecutionState(result);

        boolean isDistributed = resolvedTarget.isDistributed();

        if (isDistributed) {
            if (dispatchService == null) {
                throw new IllegalStateException(
                        "Distributed execution is requested, but ExecutionDispatchService is not configured");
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
            Map<String, com.openautomate.model.flow.FlowComponent> bundledComponents = flowComponentService != null
                    ? flowComponentService.collectTransitiveComponents(projectId, testCase.getNodes())
                    : Collections.emptyMap();
            if (!bundledComponents.isEmpty()) {
                Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.FlowComponentPayloadDto> compDtos = new LinkedHashMap<>();
                for (Map.Entry<String, com.openautomate.model.flow.FlowComponent> entry : bundledComponents.entrySet()) {
                    com.openautomate.model.flow.FlowComponent fc = entry.getValue();
                    var dto = new com.openautomate.dto.grid.ExecutionAssignmentPackage.FlowComponentPayloadDto();
                    dto.setId(fc.getId());
                    dto.setName(fc.getName());
                    dto.setDescription(fc.getDescription());
                    dto.setSchemaVersion(fc.getSchemaVersion());
                    dto.setInputParameters(fc.getInputParameters());
                    dto.setOutputParameters(fc.getOutputParameters());
                    dto.setNodes(fc.getNodes());
                    compDtos.put(entry.getKey(), dto);
                }
                pkg.setComponents(compDtos);
            }
            java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> bundledObjects =
                    new java.util.HashMap<>(mapObjectsToPayload(testCase.getNodes(), objectResolver));
            for (com.openautomate.model.flow.FlowComponent fc : bundledComponents.values()) {
                bundledObjects.putAll(mapObjectsToPayload(fc.getNodes(), objectResolver));
            }
            pkg.setTestObjects(bundledObjects);

            com.openautomate.dto.grid.ExecutionAssignmentPackage.ExecutionConfigurationDto configDto = new com.openautomate.dto.grid.ExecutionAssignmentPackage.ExecutionConfigurationDto();
            configDto.setBrowserEngine(result.getBrowser().name());
            configDto.setBrowserChannel(result.getBrowser().name().toLowerCase());
            configDto.setHeadless(execRequest.getHeadless());
            configDto.setTimeoutMs(execRequest.getTimeoutMs());
            configDto.setExecutionTimeoutMs(execRequest.getExecutionTimeoutMs());
            configDto.setSlowMoMs(execRequest.getSlowMoMs());
            configDto.setTraceMode(execRequest.getTraceMode() != null ? execRequest.getTraceMode().name() : "OFF");
            configDto.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
            configDto.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
            configDto.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
            configDto.setFullPageScreenshot(execRequest.getFullPageScreenshot());
            configDto.setRecordVideo(Boolean.TRUE.equals(execRequest.getRecordVideo()));
            configDto.setCaptureConsoleLogs(Boolean.TRUE.equals(execRequest.getCaptureConsoleLogs()));
            pkg.setExecutionConfiguration(configDto);

            com.openautomate.model.grid.BrowserEngine gridBrowserEngine = com.openautomate.model.grid.BrowserEngine
                    .valueOf(result.getBrowser().name());
            String dispatchScope = resolvedTarget.executionTarget() == com.openautomate.model.execution.ExecutionTarget.PERSONAL_AGENT
                    ? "PERSONAL_AGENT"
                    : "SHARED_GRID";
            java.util.UUID dispatchOwnerUserId = resolvedTarget.executionTarget() == com.openautomate.model.execution.ExecutionTarget.PERSONAL_AGENT
                    ? (execRequest.getTargetOwnerUserId() != null ? execRequest.getTargetOwnerUserId() : getTargetResolver().extractCurrentUserId())
                    : null;
            dispatchService.enqueueExecution(
                    executionId,
                    projectId,
                    execRequest.getSuiteExecutionId(),
                    100,
                    gridBrowserEngine,
                    result.getBrowser().name().toLowerCase(),
                    pkg,
                    dispatchScope,
                    dispatchOwnerUserId,
                    resolvedTarget.targetWorkerId());
            log.info("Distributed execution {} for test case {} enqueued successfully", executionId, testCaseId);

            if (!sync) {
                return ExecutionResponse.fromDomain(result);
            }

            ActiveExecutionContext activeContext = new ActiveExecutionContext(executionId, projectId,
                    Thread.currentThread());
            activeContext.setClaimGeneration(result.getClaimGeneration());
            activeContext.setWorkerId(Thread.currentThread().getName());
            activeExecutionContexts.put(executionId, activeContext);
            try {
                return waitForDistributedExecutionCompletion(projectPath, projectId, executionId,
                        execRequest.getTimeoutMs(), activeContext);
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
            final SecurityContext callingSecurityContext = SecurityContextHolder.getContext();
            executorService.submit(LoggingContext.wrap(() -> {
                if (callingSecurityContext != null && callingSecurityContext.getAuthentication() != null) {
                    SecurityContextHolder.setContext(callingSecurityContext);
                }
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
                    SecurityContextHolder.clearContext();
                }
            }));
            return ExecutionResponse.fromDomain(result);
        }
    }

    private ExecutionResponse executeMultiIteration(
            Path projectPath, Project project, TestCase testCase, ExecutionRequest execRequest,
            TestObjectResolver objectResolver, boolean sync) {
        String parentExecutionId = (execRequest.getExecutionId() != null && !execRequest.getExecutionId().isBlank())
                ? execRequest.getExecutionId().trim()
                : UUID.randomUUID().toString();

        ExecutionTargetResolver.ResolvedTarget resolvedTarget = getTargetResolver().resolve(execRequest, dispatchService);
        ExecutionResult parentResult = new ExecutionResult(parentExecutionId, project.getId(), testCase.getId(),
                testCase.getName());
        parentResult.setExecutionTarget(resolvedTarget.executionTarget());
        parentResult.setTargetWorkerId(resolvedTarget.targetWorkerId());
        parentResult.setGitCommitSha(execRequest.getGitRevision());
        parentResult.setStatus(ExecutionStatus.RUNNING);
        parentResult.setStartTime(Instant.now());
        parentResult.setBrowser(execRequest.getBrowser() != null ? execRequest.getBrowser()
                : com.openautomate.model.execution.BrowserEngine.CHROMIUM);
        parentResult.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
        parentResult.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
        parentResult.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
        parentResult.setFullPageScreenshot(execRequest.getFullPageScreenshot());
        parentResult.setTraceMode(execRequest.getTraceMode());
        parentResult.setRecordVideo(execRequest.getRecordVideo());
        parentResult.setCaptureConsoleLogs(execRequest.getCaptureConsoleLogs());
        recordExecution(parentResult);
        reportFilesystemService.recordExecutionState(parentResult);
        reportFilesystemService.saveExecutionReport(projectPath, parentResult);

        com.openautomate.model.data.DataProviderConfig dpConfig = dataProviderExecutionOrchestrator
                .resolveConfig(testCase, execRequest);
        com.openautomate.service.data.DataProviderExecutionOrchestrator.DataExpansionResult expansion = dataProviderExecutionOrchestrator
                .expand(project.getId(), projectPath, testCase, dpConfig, parentExecutionId, false);

        if (expansion.isDatasetEmpty()) {
            parentResult.setStatus(ExecutionStatus.ERROR);
            parentResult.setErrorMessage("DATASET_EMPTY: Dataset contains 0 rows.");
            parentResult.setEndTime(Instant.now());
            parentResult.setDurationMs(0);
            recordExecution(parentResult);
            reportFilesystemService.recordExecutionState(parentResult);
            reportFilesystemService.saveExecutionReport(projectPath, parentResult);
            return ExecutionResponse.fromDomain(parentResult);
        }

        int totalIterations = expansion.getIterations().size();
        parentResult.setTotalIterations(totalIterations);
        parentResult.setDatasetPath(expansion.getDatasetPath());
        parentResult.setDatasetSha256(expansion.getDatasetSha256());
        recordExecution(parentResult);
        reportFilesystemService.recordExecutionState(parentResult);
        reportFilesystemService.saveExecutionReport(projectPath, parentResult);

        ActiveExecutionContext activeParentContext = new ActiveExecutionContext(parentExecutionId, project.getId(),
                Thread.currentThread());
        activeParentContext.setWorkerId(Thread.currentThread().getName());
        activeExecutionContexts.put(parentExecutionId, activeParentContext);

        final SecurityContext callingSecurityContext = SecurityContextHolder.getContext();

        Runnable iterationTask = () -> {
            if (callingSecurityContext != null && callingSecurityContext.getAuthentication() != null) {
                SecurityContextHolder.setContext(callingSecurityContext);
            }
            try {
                boolean stopOnFailure = expansion
                        .getIterationFailurePolicy() == com.openautomate.model.data.DataProviderConfig.IterationFailurePolicy.STOP_ON_FAILURE;
                boolean shouldStop = false;

                for (com.openautomate.service.data.DataProviderExecutionOrchestrator.IterationPayload iter : expansion
                        .getIterations()) {
                    if (activeParentContext.isCancellationRequested()) {
                        log.info("Parent execution {} received cancellation request. Halting remaining iterations.",
                                parentExecutionId);
                        shouldStop = true;
                    }

                    if (shouldStop) {
                        String skippedExecId = parentExecutionId + "-it-" + iter.getIterationIndex();
                        ExecutionResult skippedResult = new ExecutionResult(skippedExecId, project.getId(),
                                testCase.getId(), testCase.getName());
                        skippedResult.setParentExecutionId(parentExecutionId);
                        skippedResult.setDataIterationIndex(iter.getIterationIndex());
                        skippedResult.setTotalIterations(totalIterations);
                        skippedResult.setIterationDataSummary(iter.getDataSummary());
                        skippedResult.setDatasetPath(expansion.getDatasetPath());
                        skippedResult.setDatasetSha256(expansion.getDatasetSha256());
                        skippedResult.setStatus(ExecutionStatus.SKIPPED);
                        skippedResult.setExecutionTarget(resolvedTarget.executionTarget());
                        skippedResult.setTargetWorkerId(resolvedTarget.targetWorkerId());
                        skippedResult.setDurationMs(0);
                        skippedResult.setTotalSteps(0);
                        skippedResult.setStartTime(Instant.now());
                        skippedResult.setEndTime(Instant.now());
                        recordExecution(skippedResult);
                        reportFilesystemService.recordExecutionState(skippedResult);
                        reportFilesystemService.saveExecutionReport(projectPath, skippedResult);
                        continue;
                    }

                    String childExecId = parentExecutionId + "-it-" + iter.getIterationIndex();
                    ExecutionRequest childReq = cloneRequestForIteration(execRequest, childExecId, parentExecutionId,
                            iter, expansion);

                    ExecutionResponse childResp = startExecution(project.getId(), testCase.getId(), childReq, true);

                    if (stopOnFailure && (childResp.getStatus() == ExecutionStatus.FAILED
                            || childResp.getStatus() == ExecutionStatus.ERROR)) {
                        log.info("STOP_ON_FAILURE triggered on iteration {} for parent execution {}",
                                iter.getIterationIndex(), parentExecutionId);
                        shouldStop = true;
                    }
                }

                // Finalize parent
                List<ExecutionEntity> childEntities = executionJpaRepository != null
                        ? executionJpaRepository.findByParentExecutionIdOrderByDataIterationIndexAsc(parentExecutionId)
                        : Collections.emptyList();
                List<ExecutionStatus> childStatuses = new ArrayList<>();
                if (!childEntities.isEmpty()) {
                    for (ExecutionEntity e : childEntities) {
                        if (e.getStatus() != null) {
                            childStatuses.add(e.getStatus());
                        }
                    }
                }

                List<ExecutionResult> childResults = new ArrayList<>();
                for (int i = 1; i <= totalIterations; i++) {
                    ExecutionResult r = executionsById.get(parentExecutionId + "-it-" + i);
                    if (r != null) {
                        childResults.add(r);
                    }
                }
                if (childStatuses.isEmpty()) {
                    for (ExecutionResult r : childResults) {
                        if (r.getStatus() != null) {
                            childStatuses.add(r.getStatus());
                        }
                    }
                }
                if (childResults.isEmpty() && !childEntities.isEmpty()) {
                    for (ExecutionEntity e : childEntities) {
                        try {
                            childResults.add(e.toModel());
                        } catch (Exception ex) {
                            log.warn("Could not map child entity {} to model: {}", e.getId(), ex.getMessage());
                        }
                    }
                }
                parentResult.setChildIterations(childResults);

                boolean parentCancelled = activeParentContext.isCancellationRequested();
                ExecutionStatus aggregatedStatus = dataProviderExecutionOrchestrator
                        .aggregateParentStatus(childStatuses, parentCancelled, false);

                // Authoritative failure protection: An authoritative failure must not be
                // overwritten by later cancellation
                if (parentResult.getStatus() != null && parentResult.getStatus().isTerminal()
                        && (parentResult.getStatus() == ExecutionStatus.FAILED
                                || parentResult.getStatus() == ExecutionStatus.ERROR)) {
                    if (aggregatedStatus == ExecutionStatus.CANCELLED || aggregatedStatus == ExecutionStatus.PASSED
                            || aggregatedStatus == ExecutionStatus.SKIPPED) {
                        aggregatedStatus = parentResult.getStatus();
                    }
                }

                parentResult.setStatus(aggregatedStatus);
                if (parentCancelled && aggregatedStatus == ExecutionStatus.CANCELLED) {
                    parentResult.setCancellationReason(activeParentContext.getCancellationReason());
                    parentResult.setCancellationRequestedAt(activeParentContext.getCancellationRequestedAt());
                    parentResult.setCancelledByUserId(activeParentContext.getCancelledByUserId());
                }
                parentResult.setEndTime(Instant.now());
                if (parentResult.getStartTime() != null) {
                    parentResult.setDurationMs(
                            Duration.between(parentResult.getStartTime(), parentResult.getEndTime()).toMillis());
                }
                recordExecution(parentResult);
                reportFilesystemService.recordExecutionState(parentResult);
                reportFilesystemService.saveExecutionReport(projectPath, parentResult);
            } catch (Exception ex) {
                log.error("Failed during multi-iteration execution {}: {}", parentExecutionId, ex.getMessage(), ex);
                parentResult.setStatus(ExecutionStatus.ERROR);
                parentResult.setErrorMessage(ex.getMessage());
                parentResult.setEndTime(Instant.now());
                recordExecution(parentResult);
                reportFilesystemService.recordExecutionState(parentResult);
                reportFilesystemService.saveExecutionReport(projectPath, parentResult);
            } finally {
                activeParentContext.markCompleted();
                activeExecutionContexts.remove(parentExecutionId);
                SecurityContextHolder.clearContext();
            }
        };

        if (sync) {
            iterationTask.run();
            return ExecutionResponse.fromDomain(parentResult);
        } else {
            executorService.submit(LoggingContext.wrap(iterationTask));
            return ExecutionResponse.fromDomain(parentResult);
        }
    }

    private ExecutionRequest cloneRequestForIteration(
            ExecutionRequest parentReq, String childExecId, String parentExecId,
            com.openautomate.service.data.DataProviderExecutionOrchestrator.IterationPayload iter,
            com.openautomate.service.data.DataProviderExecutionOrchestrator.DataExpansionResult expansion) {
        ExecutionRequest req = new ExecutionRequest();
        req.setExecutionId(childExecId);
        req.setParentExecutionId(parentExecId);
        req.setHeadless(parentReq.getHeadless());
        req.setTimeoutMs(parentReq.getTimeoutMs());
        req.setExecutionTimeoutMs(parentReq.getExecutionTimeoutMs());
        req.setSlowMoMs(parentReq.getSlowMoMs());
        req.setScreenshotOnFailure(parentReq.getScreenshotOnFailure());
        req.setScreenshotBeforeStep(parentReq.getScreenshotBeforeStep());
        req.setScreenshotAfterStep(parentReq.getScreenshotAfterStep());
        req.setFullPageScreenshot(parentReq.getFullPageScreenshot());
        req.setTraceMode(parentReq.getTraceMode());
        req.setBrowser(parentReq.getBrowser());
        req.setGitRevision(parentReq.getGitRevision());
        req.setDistributed(parentReq.getDistributed());
        req.setExecutionTarget(parentReq.getExecutionTarget());
        req.setTargetWorkerId(parentReq.getTargetWorkerId());
        req.setTargetOwnerUserId(parentReq.getTargetOwnerUserId());
        req.setRecordVideo(parentReq.getRecordVideo());
        req.setCaptureConsoleLogs(parentReq.getCaptureConsoleLogs());

        req.setDataIterationIndex(iter.getIterationIndex());
        req.setTotalIterations(iter.getTotalIterations());
        req.setIterationVariables(iter.getVariables());
        req.setIterationDataSummary(iter.getDataSummary());
        req.setDatasetPath(expansion.getDatasetPath());
        req.setDatasetSha256(expansion.getDatasetSha256());

        return req;
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<ExecutionResponse> getExecutionIterations(String projectId, String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        List<ExecutionResponse> iterations = new ArrayList<>();
        if (executionJpaRepository != null) {
            List<ExecutionEntity> entities = executionJpaRepository
                    .findByParentExecutionIdOrderByDataIterationIndexAsc(executionId);
            if (entities != null && !entities.isEmpty()) {
                return entities.stream().map(e -> ExecutionResponse.fromDomain(e.toModel()))
                        .collect(Collectors.toList());
            }

            // If not found by parentExecutionId, executionId could be a child execution or
            // iteration itself
            java.util.Optional<ExecutionEntity> currentOpt = executionJpaRepository.findById(executionId);
            if (currentOpt.isPresent()) {
                ExecutionEntity current = currentOpt.get();
                if (current.getParentExecutionId() != null) {
                    entities = executionJpaRepository
                            .findByParentExecutionIdOrderByDataIterationIndexAsc(current.getParentExecutionId());
                    if (entities != null && !entities.isEmpty()) {
                        return entities.stream().map(e -> ExecutionResponse.fromDomain(e.toModel()))
                                .collect(Collectors.toList());
                    }
                } else if (current.getSuiteExecutionId() != null && current.getTestCaseId() != null) {
                    entities = executionJpaRepository
                            .findBySuiteExecutionIdAndTestCaseIdOrderByDataIterationIndexAsc(
                                    current.getSuiteExecutionId(), current.getTestCaseId());
                    if (entities != null && !entities.isEmpty()) {
                        return entities.stream().map(e -> ExecutionResponse.fromDomain(e.toModel()))
                                .collect(Collectors.toList());
                    }
                }
            }
        }
        for (ExecutionResult r : executionsById.values()) {
            if (executionId.equals(r.getParentExecutionId())) {
                iterations.add(ExecutionResponse.fromDomain(r));
            }
        }
        if (iterations.isEmpty()) {
            ExecutionResult current = executionsById.get(executionId);
            if (current != null) {
                if (current.getParentExecutionId() != null) {
                    for (ExecutionResult r : executionsById.values()) {
                        if (current.getParentExecutionId().equals(r.getParentExecutionId())) {
                            iterations.add(ExecutionResponse.fromDomain(r));
                        }
                    }
                } else if (current.getSuiteExecutionId() != null && current.getTestCaseId() != null) {
                    for (ExecutionResult r : executionsById.values()) {
                        if (current.getSuiteExecutionId().equals(r.getSuiteExecutionId())
                                && current.getTestCaseId().equals(r.getTestCaseId())) {
                            iterations.add(ExecutionResponse.fromDomain(r));
                        }
                    }
                }
            }
        }
        iterations
                .sort(Comparator.comparingInt(a -> a.getDataIterationIndex() != null ? a.getDataIterationIndex() : 0));
        return iterations;
    }

    /**
     * Creates and initializes a shared Playwright browser instance, context, and
     * page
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
            try {
                playwright.close();
            } catch (Exception ignored) {
            }
            throw new RuntimeException("Failed to initialize shared browser session: " + e.getMessage(), e);
        }
    }

    /**
     * Executes a test case synchronously using an existing shared browser session.
     * Preserves browser context, cookies, storage, and current page without closing
     * them in finally.
     */
    public ExecutionResponse executeWithSession(String projectId, String testCaseId, ExecutionRequest request,
            SharedBrowserSession sharedSession) {
        if (sharedSession == null || sharedSession.isClosed()) {
            return startExecution(projectId, testCaseId, request, true);
        }

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        ExecutionRequest execRequest = request != null ? request : new ExecutionRequest();
        ExecutionTargetResolver.ResolvedTarget resolvedTarget = getTargetResolver().resolveForSharedSession(execRequest);
        ResolvedExecutionTarget target = resolveExecutionTarget(projectPath, project, testCaseId, execRequest);
        TestCase testCase = target.testCase;
        TestObjectResolver objectResolver = target.objectResolver;

        if (dataProviderExecutionOrchestrator != null
                && dataProviderExecutionOrchestrator.shouldExpand(testCase, execRequest)) {
            return executeMultiIteration(projectPath, project, testCase, execRequest, objectResolver, true);
        }

        String executionId = (execRequest.getExecutionId() != null && !execRequest.getExecutionId().isBlank())
                ? execRequest.getExecutionId().trim()
                : UUID.randomUUID().toString();
        ExecutionResult result = new ExecutionResult(executionId, projectId, testCaseId, testCase.getName());
        result.setGitCommitSha(target.commitSha);
        result.setClaimGeneration(1L);
        result.setClaimedByWorker(Thread.currentThread().getName());
        result.setClaimExpiresAt(Instant.now().plusSeconds(300));
        result.setLastHeartbeatAt(Instant.now());
        int totalSteps = TestNodeTreeWalker.countTotalNodes(testCase.getNodes());
        result.setTotalSteps(totalSteps);
        result.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
        result.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
        result.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
        result.setFullPageScreenshot(execRequest.getFullPageScreenshot());
        result.setTraceMode(execRequest.getTraceMode());
        result.setParentExecutionId(execRequest.getParentExecutionId());
        result.setDataIterationIndex(execRequest.getDataIterationIndex());
        result.setTotalIterations(execRequest.getTotalIterations());
        result.setIterationDataSummary(execRequest.getIterationDataSummary());
        result.setDatasetPath(execRequest.getDatasetPath());
        result.setDatasetSha256(execRequest.getDatasetSha256());
        result.setBrowser(execRequest.getBrowser() != null ? execRequest.getBrowser()
                : com.openautomate.model.execution.BrowserEngine.CHROMIUM);
        result.setRecordVideo(execRequest.getRecordVideo());
        result.setCaptureConsoleLogs(execRequest.getCaptureConsoleLogs());
        result.setExecutionTarget(resolvedTarget.executionTarget());

        recordExecution(result);
        reportFilesystemService.recordExecutionState(result);

        ActiveExecutionContext activeContext = new ActiveExecutionContext(executionId, projectId,
                Thread.currentThread());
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
                log.warn("Failed to start tracing chunk in shared session for test case '{}': {}", testCase.getName(),
                        ex.getMessage());
            }
        }

        if (heartbeatService != null) {
            heartbeatService.register(result.getExecutionId(), activeContext.getClaimGeneration(),
                    activeContext.getWorkerId());
        }

        try {
            runExecutionOnPage(projectPath, result, testCase, execRequest, sharedSession.getPage(), objectResolver,
                    activeContext);
        } catch (StaleWorkerFencedException swfe) {
            log.warn("Shared execution {} worker was fenced out (generation {}). Halting cleanly.",
                    result.getExecutionId(), activeContext.getClaimGeneration());
        } catch (PlaywrightException pe) {
            log.error("Playwright error during shared execution {} for test case '{}': {}", result.getExecutionId(),
                    testCase.getName(), pe.getMessage(), pe);
            result.setStatus(ExecutionStatus.ERROR);
            result.setErrorMessage("Playwright Browser Error: " + pe.getMessage());
        } catch (Exception ex) {
            log.error("Unexpected error during shared execution {} for test case '{}': {}", result.getExecutionId(),
                    testCase.getName(), ex.getMessage(), ex);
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
                        || (execRequest.getTraceMode() == TraceRecordingMode.ON_FAILURE
                                && (result.getStatus() == ExecutionStatus.FAILED
                                        || result.getStatus() == ExecutionStatus.ERROR));

                if (shouldSaveTrace) {
                    try {
                        Path tracePath = storageService.resolveExecutionArtifactPath(projectPath, result.getProjectId(),
                                result.getExecutionId(), "traces/trace.zip");
                        sharedSession.getContext().tracing()
                                .stopChunk(new Tracing.StopChunkOptions().setPath(tracePath));
                        long size = Files.exists(tracePath) ? Files.size(tracePath) : 0L;
                        result.setTraceArtifact(new TraceArtifact("trace.zip", "traces/trace.zip",
                                TraceCaptureStatus.RECORDED, Instant.now(), size));
                        log.info("Saved Playwright trace chunk for execution {} at {}", result.getExecutionId(),
                                tracePath);
                    } catch (Exception ex) {
                        log.error("Failed to export trace chunk for execution {}: {}", result.getExecutionId(),
                                ex.getMessage(), ex);
                        result.setTraceArtifact(
                                TraceArtifact.failed("Failed to export trace chunk: " + ex.getMessage()));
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
                log.error("Failed to persist execution report for {}: {}", result.getExecutionId(), ex.getMessage(),
                        ex);
                if (Boolean.TRUE.equals(request.getRecordVideo()) && result.getStatus() == ExecutionStatus.PASSED) {
                    result.setVideoArtifacts(Collections.emptyList());
                    result.setStatus(ExecutionStatus.FAILED);
                    result.setErrorMessage(
                            "Video recording was requested but artifact persistence failed: " + ex.getMessage());
                    StepFailureDetails details = new StepFailureDetails();
                    details.setErrorCategory("ARTIFACT_FINALIZATION_FAILURE");
                    details.setMessage(
                            "Video recording was requested but artifact persistence failed: " + ex.getMessage());
                    details.setTechnicalDetails(ex.toString());
                    result.setFailureDetails(details);
                }
            }

            // Database status finalization for cancellation or completion with
            // claim_generation fencing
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
                                result.getDurationMs());
                        if (updated == 0) {
                            log.warn(
                                    "Database status finalization: zero rows updated in finalizeCancellationFenced for {}",
                                    result.getExecutionId());
                        }
                    } else {
                        int updated = result.getFailedInvocationId() != null
                                ? executionJpaRepository.finalizeExecutionFencedWithInvocation(
                                        result.getExecutionId(),
                                        activeContext.getClaimGeneration(),
                                        ExecutionStatus.RUNNING,
                                        result.getStatus(),
                                        result.getCleanupStatus(),
                                        result.getEndTime(),
                                        result.getDurationMs(),
                                        result.getErrorMessage(),
                                        result.getFailedStepIndex(),
                                        result.getFailedInvocationId())
                                : executionJpaRepository.finalizeExecutionFenced(
                                        result.getExecutionId(),
                                        activeContext.getClaimGeneration(),
                                        ExecutionStatus.RUNNING,
                                        result.getStatus(),
                                        result.getCleanupStatus(),
                                        result.getEndTime(),
                                        result.getDurationMs(),
                                        result.getErrorMessage(),
                                        result.getFailedStepIndex());
                        if (updated == 0) {
                            log.warn(
                                    "Database status finalization: zero rows updated in finalizeExecutionFenced for {}. Worker is fenced.",
                                    result.getExecutionId());
                        }
                    }
                } catch (Exception ex) {
                    log.warn("Database status finalization for shared execution {} failed: {}", result.getExecutionId(),
                            ex.getMessage());
                }
            }
            publishExecutionCompletedEvent(result);

            if (heartbeatService != null) {
                heartbeatService.unregister(result.getExecutionId());
            }

            activeContext.markCompleted();
            activeExecutionContexts.remove(executionId);

            log.info("Completed execution {} (shared session '{}') for test case '{}': status={}, duration={}ms",
                    result.getExecutionId(), sharedSession.getSessionId(), testCase.getName(), result.getStatus(),
                    result.getDurationMs());
        }

        return ExecutionResponse.fromDomain(result);
    }

    private ResolvedExecutionTarget resolveExecutionTarget(Path projectPath, Project project, String testCaseId,
            ExecutionRequest execRequest) {
        ReentrantLock lock = gitRepositoryService != null ? gitRepositoryService.getProjectLock(projectPath) : null;
        if (lock != null) {
            lock.lock();
        }
        try {
            String rawRevision = execRequest.getGitRevision();
            String commitSha;
            if (gitRepositoryService != null) {
                // If no revision explicitly requested, ensure repository has no unresolved
                // merge conflicts
                if (rawRevision == null || rawRevision.isBlank()) {
                    GitStatusResponse status = gitRepositoryService.getRepositoryStatus(projectPath);
                    if (status.getConflictingFiles() != null && !status.getConflictingFiles().isEmpty()) {
                        throw new GitOperationException(
                                "Cannot execute test: repository has unresolved merge conflicts in "
                                        + status.getConflictingFiles().size()
                                        + " file(s). Please resolve conflicts before executing.");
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
                objectResolver = objectId -> gitRevisionDefinitionResolver.readObjectAtRevision(projectPath, targetSha,
                        objectId);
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
                        ? gitRevisionDefinitionResolver.readAllObjectsAtRevision(projectPath, commitSha).stream()
                                .map(TestObject::getId).collect(Collectors.toSet())
                        : Collections.emptySet();
                TestCaseValidationResult valResult = validationService.validate(testCase, objectIds);
                if (!valResult.isValid() && valResult.getErrorCount() > 0) {
                    String issueSummary = valResult.getIssues().stream()
                            .map(i -> i.getMessage())
                            .collect(Collectors.joining("; "));
                    throw new TestCaseValidationException(
                            String.format(
                                    "Cannot execute test case '%s' at revision %s: contains %d validation error(s). %s",
                                    testCase.getName(), commitSha, valResult.getErrorCount(), issueSummary));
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
                            testCase.getName(), valResult.getErrorCount(), issueSummary));
        }
        return testCase;
    }

    /**
     * Retrieves the execution result by ID within a project, reading from memory or
     * disk.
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
     * Bounded step revalidation and gap reconciliation endpoint (Phase 05 Domain 3
     * §3).
     * Returns steps after sinceSequence with max page_size of 200.
     */
    public com.openautomate.dto.execution.ExecutionStepSyncResponseDto syncExecutionSteps(
            String projectId, String executionId, long sinceSequence, int pageSize) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        int boundedPageSize = Math.min(Math.max(pageSize, 1), 200);

        List<StepExecutionResult> allSteps = null;
        if (stepExecutionResultJpaRepository != null) {
            List<com.openautomate.repository.entity.StepExecutionResultEntity> entities = stepExecutionResultJpaRepository
                    .findByExecutionIdOrderByExecutionSeqAsc(executionId);
            if (entities != null && !entities.isEmpty()) {
                Map<String, com.openautomate.repository.entity.StepExecutionResultEntity> latestStepsByKey = new LinkedHashMap<>();
                for (com.openautomate.repository.entity.StepExecutionResultEntity se : entities) {
                    int iter = se.getDataIterationIndex();
                    int seq = se.getExecutionSeq() > 0 ? se.getExecutionSeq() : se.getStepIndex();
                    String key = iter + ":" + seq;
                    com.openautomate.repository.entity.StepExecutionResultEntity existing = latestStepsByKey.get(key);
                    if (existing == null
                            || se.getClaimGeneration() > existing.getClaimGeneration()
                            || (se.getClaimGeneration() == existing.getClaimGeneration()
                                && se.getInvocationRevision() > existing.getInvocationRevision())) {
                        latestStepsByKey.put(key, se);
                    }
                }
                allSteps = latestStepsByKey.values().stream()
                        .sorted(Comparator.comparingInt(se -> se.getExecutionSeq() > 0 ? se.getExecutionSeq() : se.getStepIndex()))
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

        long latestCommittedSequence = allSteps.isEmpty() ? 0 : allSteps.stream()
                .mapToLong(s -> s.getExecutionSeq() > 0 ? s.getExecutionSeq() : s.getStepIndex())
                .max()
                .orElse(0);
        List<StepExecutionResult> filtered = allSteps.stream()
                .filter(s -> (s.getExecutionSeq() > 0 ? s.getExecutionSeq() : s.getStepIndex()) > sinceSequence)
                .toList();

        boolean hasMore = filtered.size() > boundedPageSize;
        List<StepExecutionResult> paged = hasMore ? filtered.subList(0, boundedPageSize) : filtered;

        long fromSequence = sinceSequence;
        long toSequence = paged.isEmpty() ? sinceSequence : paged.stream()
                .mapToLong(s -> s.getExecutionSeq() > 0 ? s.getExecutionSeq() : s.getStepIndex())
                .max()
                .orElse(sinceSequence);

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
     * Resumes a paused execution (WAITING_FOR_USER), optionally storing an uploaded file
     * as a RESUME_UPLOAD artifact for the waiting worker to fetch and bind to the pause variable.
     */
    @org.springframework.transaction.annotation.Transactional
    public ExecutionResponse resumeExecution(String projectId, String executionId,
            org.springframework.web.multipart.MultipartFile file) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        com.openautomate.repository.entity.ExecutionEntity entity = executionJpaRepository
                .findByIdForUpdate(executionId)
                .orElseThrow(() -> new ExecutionNotFoundException(projectId, executionId));

        if (entity.getProject() != null && !projectId.equals(entity.getProject().getId())) {
            throw new ExecutionNotFoundException(projectId, executionId);
        }
        if (entity.getStatus() != ExecutionStatus.WAITING_FOR_USER) {
            throw new com.openautomate.exception.ProjectConflictException(
                    "Execution is not waiting for user input (current status: " + entity.getStatus() + ").");
        }

        String resumeArtifactId = null;
        if (file != null && !file.isEmpty()) {
            if (artifactJpaRepository == null) {
                throw new IllegalStateException("Artifact repository is not available to store resume file.");
            }
            String originalName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "resumed-file";
            String safeName = originalName.replaceAll("[^a-zA-Z0-9._-]", "_");
            if (safeName.isBlank()) safeName = "resumed-file";
            String artifactId = java.util.UUID.randomUUID().toString();
            String storageKey = "resume/" + artifactId + "_" + safeName;

            try (java.io.InputStream is = file.getInputStream()) {
                com.openautomate.model.storage.StoredArtifactMetadata storedMeta =
                        storageService.storeArtifact(projectPath, projectId, executionId, storageKey, is);

                com.openautomate.repository.entity.ExecutionArtifactEntity art =
                        new com.openautomate.repository.entity.ExecutionArtifactEntity();
                art.setId(artifactId);
                art.setExecution(entity);
                art.setArtifactType("RESUME_UPLOAD");
                art.setFilename(safeName);
                art.setStorageKey(storageKey);
                art.setContentType(file.getContentType() != null && !file.getContentType().isBlank()
                        ? file.getContentType() : "application/octet-stream");
                art.setFileSizeBytes(storedMeta.getFileSizeBytes());
                art.setSha256Hash(storedMeta.getSha256Hash());
                art.setStepIndex(entity.getPauseStepIndex());
                art.setCapturedAt(Instant.now());
                artifactJpaRepository.saveAndFlush(art);
                resumeArtifactId = artifactId;
            } catch (java.io.IOException ioe) {
                throw new RuntimeException("Failed to store uploaded resume file: " + ioe.getMessage(), ioe);
            }
        }

        entity.setResumeArtifactId(resumeArtifactId);
        entity.setResumedAt(Instant.now());
        entity.setStatus(ExecutionStatus.RUNNING);
        executionJpaRepository.saveAndFlush(entity);

        ExecutionResult result = entity.toModel();
        executionsById.put(executionId, result);
        if (executionPubSubBridge != null) {
            executionPubSubBridge.publishEvent(executionId, java.util.Map.of(
                    "type", "EXECUTION_RESUMED",
                    "executionId", executionId,
                    "status", ExecutionStatus.RUNNING.name()
            ));
        }

        return ExecutionResponse.fromDomain(result);
    }

    /**
     * Cancels an in-flight or queued execution, or safely returns terminal status
     * if already completed.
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

        // Idempotency: If already in a terminal state (PASSED, FAILED, ERROR,
        // CANCELLED), return existing result (HTTP 200)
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
        } catch (Exception ignored) {
        }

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

        // Propagate cancellation to child iterations if this is a parent
        // multi-iteration execution
        if (executionJpaRepository != null) {
            try {
                List<ExecutionEntity> childEntities = executionJpaRepository.findByParentExecutionId(executionId);
                for (ExecutionEntity child : childEntities) {
                    if (child.getStatus() != null && !child.getStatus().isTerminal()) {
                        ActiveExecutionContext childContext = activeExecutionContexts.get(child.getId());
                        if (childContext != null) {
                            childContext.requestCancellation(sanitizedReason, userId);
                        }
                        if (child.getStatus() == ExecutionStatus.QUEUED) {
                            if (dispatchService != null) {
                                dispatchService.cancelQueuedExecution(child.getId());
                            }
                            executionJpaRepository.transitionStatusConditionally(
                                    child.getId(),
                                    ExecutionStatus.QUEUED,
                                    ExecutionStatus.CANCELLED,
                                    requestedAt,
                                    sanitizedReason);
                        } else if (child.getStatus() == ExecutionStatus.RUNNING) {
                            executionJpaRepository.transitionStatusConditionally(
                                    child.getId(),
                                    ExecutionStatus.RUNNING,
                                    ExecutionStatus.CANCEL_PENDING,
                                    requestedAt,
                                    sanitizedReason);
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Child execution cancellation propagation failed for parent {}: {}", executionId,
                        ex.getMessage());
            }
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
                            sanitizedReason);
                } else {
                    executionJpaRepository.transitionStatusConditionally(
                            executionId,
                            ExecutionStatus.RUNNING,
                            ExecutionStatus.CANCEL_PENDING,
                            requestedAt,
                            sanitizedReason);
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
                            "reason", sanitizedReason));
        }

        reportFilesystemService.recordExecutionState(result);
        log.info("Execution {} transitioned to CANCEL_PENDING (requested by user {})", executionId, email);

        return ExecutionResponse.fromDomain(result);
    }

    private void scheduleCancellationTimeoutWatchdog(String projectId, String executionId, Path projectPath,
            ActiveExecutionContext activeContext, ExecutionResult result) {
        cleanupWatchdogExecutor.schedule(LoggingContext.wrap(() -> {
            try {
                LoggingContext.setProjectId(projectId);
                LoggingContext.setExecutionId(executionId);
                if (activeContext != null && !activeContext.isCompleted()) {
                    log.warn(
                            "Cancellation cleanup for execution {} exceeded timeout ({}ms). Enforcing UNCONFIRMED_TIMEOUT.",
                            executionId, cleanupTimeoutMs);
                    Thread worker = activeContext.getWorkerThread();
                    if (worker != null) {
                        worker.interrupt();
                    }
                    if (result.getStatus() == ExecutionStatus.CANCEL_PENDING) {
                        result.setStatus(ExecutionStatus.ERROR);
                        result.setCleanupStatus("UNCONFIRMED_TIMEOUT");
                        result.setErrorMessage(
                                "Cancellation cleanup timed out: worker failed to complete teardown within timeout threshold");
                        result.setEndTime(Instant.now());
                        if (result.getStartTime() != null) {
                            result.setDurationMs(
                                    Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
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
                                        result.getDurationMs());
                            } catch (Exception ex) {
                                log.warn("Failed to update database for execution {} timeout: {}", executionId,
                                        ex.getMessage());
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                log.error("Error in cancellation cleanup watchdog for execution {}: {}", executionId, t.getMessage(),
                        t);
            } finally {
                LoggingContext.clear();
            }
        }), cleanupTimeoutMs, TimeUnit.MILLISECONDS);
    }

    private void runExecution(Path projectPath, ExecutionResult result, TestCase testCase, ExecutionRequest request,
            TestObjectResolver objectResolver) {
        runExecution(projectPath, result, testCase, request, objectResolver,
                activeExecutionContexts.get(result.getExecutionId()));
    }

    private void runExecution(Path projectPath, ExecutionResult result, TestCase testCase, ExecutionRequest request,
            TestObjectResolver objectResolver, ActiveExecutionContext activeContext) {
        log.info("Starting execution {} for test case '{}' ({}) in project {}",
                result.getExecutionId(), testCase.getName(), testCase.getId(), result.getProjectId());

        // Fast-path: If cancellation was requested before execution actually started
        if (activeContext != null && activeContext.isCancellationRequested()) {
            log.info("Execution {} was cancelled before start. Skipping all nodes.", result.getExecutionId());
            List<TestNodeTreeWalker.WalkedNode> walked = TestNodeTreeWalker.collectAllNodes(testCase.getNodes());
            int seq = 1;
            for (TestNodeTreeWalker.WalkedNode w : walked) {
                TestNode n = w.node();
                ActionType act = (n instanceof ActionNode an) ? an.getAction() : null;
                StepExecutionResult skipped = new StepExecutionResult(n.getId(), seq, n.getName(), act);
                skipped.setInvocationId(UUID.randomUUID().toString());
                skipped.setInvocationRevision(1L);
                skipped.setEventId(UUID.randomUUID().toString());
                skipped.setAuthoredNodeId(n.getId());
                skipped.setExecutionPath(w.path());
                skipped.setDepth(w.depth());
                skipped.setNodeType(n.getNodeType());
                skipped.setExecutionSeq(seq);
                skipped.setSkipReason("EXECUTION_CANCELLED");
                skipped.setStatus(StepExecutionStatus.SKIPPED);
                skipped.setDurationMs(0);
                result.getStepResults().add(skipped);
                seq++;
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
        Path videoStagingDir = null;
        boolean tracingStarted = false;
        boolean hasSensitiveData = false;

        if (heartbeatService != null) {
            heartbeatService.register(result.getExecutionId(), activeContext.getClaimGeneration(),
                    activeContext.getWorkerId());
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

            Browser.NewContextOptions contextOptions = new Browser.NewContextOptions()
                    .setIgnoreHTTPSErrors(true);
            if (Boolean.TRUE.equals(request.getRecordVideo())) {
                result.setRecordVideo(true);
                try {
                    videoStagingDir = Files
                            .createTempDirectory("openautomate_video_staging_" + result.getExecutionId() + "_");
                    contextOptions.setRecordVideoDir(videoStagingDir)
                            .setRecordVideoSize(BrowserVideoManager.CANONICAL_WIDTH,
                                    BrowserVideoManager.CANONICAL_HEIGHT);
                } catch (Exception ex) {
                    log.warn("Failed to create video staging directory for execution {}: {}", result.getExecutionId(),
                            ex.getMessage());
                }
            }
            context = browser.newContext(contextOptions);
            context.setDefaultTimeout(timeoutMs);

            if (request.getIterationVariables() != null) {
                for (String key : request.getIterationVariables().keySet()) {
                    if (com.openautomate.service.data.VariableInterpolator.isSensitiveKey(key)) {
                        hasSensitiveData = true;
                        break;
                    }
                }
            }
            if (!hasSensitiveData && testCase.getNodes() != null) {
                for (ActionNode step : TestNodeTreeWalker.collectActionNodes(testCase.getNodes())) {
                    if (step.getSensitiveParameterKeys() != null && !step.getSensitiveParameterKeys().isEmpty()) {
                        hasSensitiveData = true;
                        break;
                    }
                    if (step.getParameters() != null) {
                        for (Map.Entry<String, Object> param : step.getParameters().entrySet()) {
                            if (com.openautomate.service.data.VariableInterpolator.isSensitiveKey(param.getKey())) {
                                hasSensitiveData = true;
                                break;
                            }
                            if (param.getValue() instanceof String valStr &&
                                    (valStr.toLowerCase().contains("password")
                                            || valStr.toLowerCase().contains("secret")
                                            || valStr.toLowerCase().contains("token"))) {
                                hasSensitiveData = true;
                                break;
                            }
                        }
                    }
                    if (hasSensitiveData)
                        break;
                    if (step.getObjectId() != null && objectResolver != null) {
                        TestObject obj = objectResolver.resolveObject(step.getObjectId());
                        if (obj != null) {
                            if (obj.getName() != null && obj.getName().toLowerCase().contains("password")) {
                                hasSensitiveData = true;
                                break;
                            }
                            if (obj.getLocators() != null) {
                                for (var loc : obj.getLocators()) {
                                    if (loc.getValue() != null && loc.getValue().toLowerCase().contains("password")) {
                                        hasSensitiveData = true;
                                        break;
                                    }
                                }
                            }
                        }
                    }
                    if (hasSensitiveData)
                        break;
                }
            }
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
            log.error("Playwright browser infrastructure error during execution {}: {}", result.getExecutionId(),
                    pe.getMessage(), pe);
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
                boolean dynamicSensitiveDetected = false;
                if (result.getStepResults() != null) {
                    for (var sr : result.getStepResults()) {
                        if (sr.isSensitive() || (sr.getSensitiveParameterKeys() != null
                                && !sr.getSensitiveParameterKeys().isEmpty())) {
                            dynamicSensitiveDetected = true;
                            break;
                        }
                    }
                }
                boolean shouldSaveTrace = (request.getTraceMode() == TraceRecordingMode.ALL
                        || (request.getTraceMode() == TraceRecordingMode.ON_FAILURE
                                && (result.getStatus() == ExecutionStatus.FAILED
                                        || result.getStatus() == ExecutionStatus.ERROR)));

                if (shouldSaveTrace) {
                    try {
                        Path tracePath = storageService.resolveExecutionArtifactPath(projectPath, result.getProjectId(),
                                result.getExecutionId(), "traces/trace.zip");
                        context.tracing().stop(new Tracing.StopOptions().setPath(tracePath));
                        long size = Files.exists(tracePath) ? Files.size(tracePath) : 0L;
                        String sha256 = Files.exists(tracePath) ? storageService.computeSha256(tracePath) : null;
                        result.setTraceArtifact(new TraceArtifact("trace.zip", "traces/trace.zip",
                                TraceCaptureStatus.RECORDED, Instant.now(), size, sha256, "application/zip"));
                        log.info("Saved Playwright trace for execution {} at {} (size: {} bytes, sha256: {})",
                                result.getExecutionId(), tracePath, size, sha256);
                    } catch (Exception ex) {
                        log.error("Failed to export trace for execution {}: {}", result.getExecutionId(),
                                ex.getMessage(), ex);
                        result.setTraceArtifact(TraceArtifact.failed("Failed to export trace: " + ex.getMessage()));
                    }
                } else {
                    try {
                        context.tracing().stop();
                        result.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISCARDED));
                    } catch (Exception ex) {
                        log.warn("Failed to discard trace: {}", ex.getMessage());
                    }
                    try {
                        Path tracePath = storageService.resolveExecutionArtifactPath(projectPath, result.getProjectId(),
                                result.getExecutionId(), "traces/trace.zip");
                        if (Files.exists(tracePath)) {
                            Files.deleteIfExists(tracePath);
                        }
                    } catch (Exception ignored) {
                    }
                }
            } else {
                result.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISABLED));
            }

            // Guaranteed cleanup of Playwright resources on worker thread
            boolean cleanupSuccess = true;
            if (page != null) {
                try {
                    page.close();
                } catch (Exception ex) {
                    cleanupSuccess = false;
                    log.warn("Page close failed: {}", ex.getMessage());
                }
            }
            Exception contextCloseEx = null;
            if (context != null) {
                try {
                    context.close();
                } catch (Exception ex) {
                    cleanupSuccess = false;
                    contextCloseEx = ex;
                    log.warn("Context close failed: {}", ex.getMessage());
                }
            }

            // Finalize Video Recording
            if (Boolean.TRUE.equals(request.getRecordVideo())) {
                try {
                    if (contextCloseEx != null) {
                        throw new IOException("Browser context closure failed before video finalization: "
                                + contextCloseEx.getMessage(), contextCloseEx);
                    }
                    BrowserSessionContext sessionCtx = (activeContext != null) ? activeContext.getSessionContext()
                            : null;
                    Path videoDestDir = (storageService != null && projectPath != null && result.getProjectId() != null)
                            ? storageService.resolveExecutionArtifactPath(projectPath, result.getProjectId(),
                                    result.getExecutionId(), "videos")
                            : (projectPath != null
                                    ? projectPath.resolve("artifacts").resolve(result.getExecutionId())
                                            .resolve("videos")
                                    : Path.of("videos"));

                    List<VideoArtifact> artifacts = Collections.emptyList();
                    if (sessionCtx != null && sessionCtx.getVideoManager() != null) {
                        artifacts = sessionCtx.getVideoManager().finalizeVideos(videoDestDir, result.getExecutionId());
                    }
                    result.setVideoArtifacts(artifacts);

                    boolean hasPrimaryVideo = artifacts.stream()
                            .anyMatch(a -> BrowserVideoManager.PRIMARY_VIDEO_FILENAME.equals(a.getFilename())
                                    && a.getFileSizeBytes() > 0);

                    if (!hasPrimaryVideo) {
                        throw new IOException("Primary video artifact '" + BrowserVideoManager.PRIMARY_VIDEO_FILENAME
                                + "' was not produced or is empty");
                    }
                } catch (Exception ex) {
                    log.error("Video finalization failed for execution {}: {}", result.getExecutionId(),
                            ex.getMessage(), ex);
                    if (contextCloseEx != null && ex != contextCloseEx) {
                        ex.addSuppressed(contextCloseEx);
                    }
                    result.setVideoArtifacts(Collections.emptyList());
                    if (result.getStatus() == ExecutionStatus.PASSED) {
                        // Rule 2: Passing steps transition to FAILED with ARTIFACT_FINALIZATION_FAILURE
                        result.setStatus(ExecutionStatus.FAILED);
                        result.setErrorMessage(
                                "Video recording was requested but artifact finalization failed: " + ex.getMessage());
                        StepFailureDetails details = new StepFailureDetails();
                        details.setErrorCategory("ARTIFACT_FINALIZATION_FAILURE");
                        details.setMessage(
                                "Video recording was requested but artifact finalization failed: " + ex.getMessage());
                        String techDetails = ex.toString();
                        if (ex.getSuppressed() != null && ex.getSuppressed().length > 0) {
                            for (Throwable s : ex.getSuppressed()) {
                                techDetails += "\nSuppressed: " + s.toString();
                            }
                        }
                        details.setTechnicalDetails(techDetails);
                        result.setFailureDetails(details);
                    } else {
                        // Rule 1: Step failure preserved; attach technical detail to failureDetails
                        if (result.getFailureDetails() != null) {
                            String existing = result.getFailureDetails().getTechnicalDetails();
                            result.getFailureDetails().setTechnicalDetails(
                                    (existing != null ? existing + "\n" : "") +
                                            "Diagnostic: video finalization failure: " + ex.getMessage() +
                                            (contextCloseEx != null
                                                    ? "\nDiagnostic: context close failure: "
                                                            + contextCloseEx.getMessage()
                                                    : ""));
                        }
                    }
                } finally {
                    if (videoStagingDir != null) {
                        try (var stream = Files.walk(videoStagingDir)) {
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
            } else {
                // When recordVideo is false, if context close failed and test steps failed,
                // attach suppressed context close
                if (contextCloseEx != null && result.getStatus() != ExecutionStatus.PASSED) {
                    if (result.getFailureDetails() != null) {
                        String existing = result.getFailureDetails().getTechnicalDetails();
                        result.getFailureDetails().setTechnicalDetails(
                                (existing != null ? existing + "\n" : "") +
                                        "Diagnostic: context close failure: " + contextCloseEx.getMessage());
                    }
                }
            }

            if (browser != null) {
                try {
                    browser.close();
                } catch (Exception ex) {
                    cleanupSuccess = false;
                    log.warn("Browser close failed: {}", ex.getMessage());
                }
            }
            if (playwright != null) {
                try {
                    playwright.close();
                } catch (Exception ex) {
                    cleanupSuccess = false;
                    log.warn("Playwright close failed: {}", ex.getMessage());
                }
            }

            // Lifecycle correctness: handle cancellation and cleanup confirmation
            if (activeContext != null && activeContext.isCancellationRequested()) {
                result.setCancellationReason(activeContext.getCancellationReason());
                result.setCancellationRequestedAt(activeContext.getCancellationRequestedAt());
                result.setCancelledByUserId(activeContext.getCancelledByUserId());
                if (!cleanupSuccess) {
                    result.setStatus(ExecutionStatus.ERROR);
                    result.setCleanupStatus("UNCONFIRMED_TIMEOUT");
                    result.setErrorMessage(
                            "Cancellation cleanup could not be confirmed: Playwright resource close failed");
                    log.error("Execution {} cancelled but cleanup unconfirmed -> ERROR (UNCONFIRMED_TIMEOUT)",
                            result.getExecutionId());
                } else if (result.getStatus() == ExecutionStatus.ERROR) {
                    // Precedence: ERROR > CANCELLED
                    result.setCleanupStatus("CLEAN_EXIT");
                    log.info(
                            "Execution {} encountered ERROR before/during cancellation; preserving ERROR (ERROR > CANCELLED)",
                            result.getExecutionId());
                } else if (result.getStatus() == ExecutionStatus.FAILED) {
                    // Precedence: completed failed test retains FAILED outcome
                    result.setCleanupStatus("CLEAN_EXIT");
                    log.info("Execution {} failed before cancellation took effect; preserving FAILED",
                            result.getExecutionId());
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
                log.error("Failed to persist execution report for {}: {}", result.getExecutionId(), ex.getMessage(),
                        ex);
                if (Boolean.TRUE.equals(request.getRecordVideo()) && result.getStatus() == ExecutionStatus.PASSED) {
                    result.setVideoArtifacts(Collections.emptyList());
                    result.setStatus(ExecutionStatus.FAILED);
                    result.setErrorMessage(
                            "Video recording was requested but artifact persistence failed: " + ex.getMessage());
                    StepFailureDetails details = new StepFailureDetails();
                    details.setErrorCategory("ARTIFACT_FINALIZATION_FAILURE");
                    details.setMessage(
                            "Video recording was requested but artifact persistence failed: " + ex.getMessage());
                    details.setTechnicalDetails(ex.toString());
                    result.setFailureDetails(details);
                }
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
                                result.getDurationMs());
                        if (updated == 0) {
                            log.warn(
                                    "Database status finalization: zero rows updated in finalizeCancellationFenced for {}",
                                    result.getExecutionId());
                        }
                    } else {
                        int updated = result.getFailedInvocationId() != null
                                ? executionJpaRepository.finalizeExecutionFencedWithInvocation(
                                        result.getExecutionId(),
                                        activeContext.getClaimGeneration(),
                                        ExecutionStatus.RUNNING,
                                        result.getStatus(),
                                        result.getCleanupStatus(),
                                        result.getEndTime(),
                                        result.getDurationMs(),
                                        result.getErrorMessage(),
                                        result.getFailedStepIndex(),
                                        result.getFailedInvocationId())
                                : executionJpaRepository.finalizeExecutionFenced(
                                        result.getExecutionId(),
                                        activeContext.getClaimGeneration(),
                                        ExecutionStatus.RUNNING,
                                        result.getStatus(),
                                        result.getCleanupStatus(),
                                        result.getEndTime(),
                                        result.getDurationMs(),
                                        result.getErrorMessage(),
                                        result.getFailedStepIndex());
                        if (updated == 0) {
                            log.warn(
                                    "Database status finalization: zero rows updated in finalizeExecutionFenced for {}. Worker is fenced.",
                                    result.getExecutionId());
                        }
                    }
                } catch (Exception ex) {
                    log.warn("Database status finalization for execution {} failed: {}", result.getExecutionId(),
                            ex.getMessage());
                }
            }
            publishExecutionCompletedEvent(result);

            if (heartbeatService != null) {
                heartbeatService.unregister(result.getExecutionId());
            }

            log.info("Completed execution {} for test case '{}': status={}, duration={}ms",
                    result.getExecutionId(), testCase.getName(), result.getStatus(), result.getDurationMs());
        }
    }

    private void runExecutionOnPage(Path projectPath, ExecutionResult result, TestCase testCase,
            ExecutionRequest request, Page page, TestObjectResolver objectResolver,
            ActiveExecutionContext activeContext) {
        int timeoutMs = request.getTimeoutMs();
        List<TestNode> nodes = testCase.getNodes() != null ? testCase.getNodes() : List.of();
        Map<String, String> rowVariables = request.getIterationVariables();
        int currentIteration = request.getDataIterationIndex() != null ? request.getDataIterationIndex() : 1;
        long claimGen = activeContext != null ? activeContext.getClaimGeneration() : 1L;

        Path executionArtifactDir = projectPath.resolve("artifacts").resolve(result.getExecutionId());
        try (BrowserSessionContext sessionContext = new BrowserSessionContext(page.context(), page,
                executionArtifactDir, result.getExecutionId(), Boolean.TRUE.equals(request.getRecordVideo()))) {
            if (activeContext != null) {
                activeContext.setSessionContext(sessionContext);
            }
            long overallTestCaseTimeoutMs = com.openautomate.service.execution.flow.ExecutionTimeoutCalculator
                    .computeOverallTestCaseTimeoutMs(request.getExecutionTimeoutMs(), timeoutMs, nodes);
            long testCaseDeadlineNano = System.nanoTime() + (overallTestCaseTimeoutMs * 1_000_000L);
            sessionContext.setTestCaseDeadlineNano(testCaseDeadlineNano);

            ExecutionVariableStack variableStack = new ExecutionVariableStack(rowVariables);
            ExecutionGuard guard = new ExecutionGuard() {
                @Override
                public boolean isCancelled() {
                    if (activeContext != null && activeContext.isCancellationRequested()) {
                        sessionContext.setCancelled(true);
                        return true;
                    }
                    return false;
                }

                @Override
                public Optional<String> cancellationReason() {
                    return activeContext != null
                            ? Optional.ofNullable(activeContext.getCancellationReason())
                            : Optional.empty();
                }

                @Override
                public boolean isFenced() {
                    return activeContext != null && (activeContext.isFenced()
                            || (heartbeatService != null && heartbeatService.isFenced(result.getExecutionId())));
                }
            };

            ActionStepPreparer preparer = (interpolatedStep, nodeCtx) -> {
                if (guard.isFenced()) {
                    throw new StaleWorkerFencedException(result.getExecutionId(), claimGen, null);
                }
                if (Boolean.TRUE.equals(request.getScreenshotBeforeStep())) {
                    Page activePage = sessionContext.getActivePage();
                    captureStepScreenshot(activePage, projectPath, result, nodeCtx.getExecutionSeq(),
                            nodeCtx.getInvocationId(), ScreenshotPhase.BEFORE_STEP,
                            Boolean.TRUE.equals(request.getFullPageScreenshot()));
                }
                return null;
            };

            ActionStepPostProcessor postProcessor = (interpolatedStep, stepResult, nodeCtx) -> {
                if (stepResult.getDownloadArtifact() != null) {
                    DownloadArtifact dl = stepResult.getDownloadArtifact();
                    dl.setInvocationId(nodeCtx.getInvocationId());
                    dl.setExecutionSeq(nodeCtx.getExecutionSeq());
                    result.getDownloads().add(dl);
                }
                if (stepResult.getStatus() == StepExecutionStatus.FAILED
                        || stepResult.getStatus() == StepExecutionStatus.ERROR) {
                    if (Boolean.TRUE.equals(request.getScreenshotOnFailure())) {
                        Page activePage = sessionContext.getActivePage();
                        captureStepScreenshot(activePage, projectPath, result, nodeCtx.getExecutionSeq(),
                                nodeCtx.getInvocationId(), ScreenshotPhase.FAILURE,
                                Boolean.TRUE.equals(request.getFullPageScreenshot()));
                    }
                } else if (Boolean.TRUE.equals(request.getScreenshotAfterStep())) {
                    Page activePage = sessionContext.getActivePage();
                    captureStepScreenshot(activePage, projectPath, result, nodeCtx.getExecutionSeq(),
                            nodeCtx.getInvocationId(), ScreenshotPhase.AFTER_STEP,
                            Boolean.TRUE.equals(request.getFullPageScreenshot()));
                }
            };

            FlowTelemetrySink telemetrySink = new FlowTelemetrySink() {
                @Override
                public void onInvocationStarted(StepExecutionResult startedEvent) {
                    if (guard.isFenced()) {
                        throw new StaleWorkerFencedException(result.getExecutionId(), claimGen, null);
                    }
                    publishStepProgressEvent(result.getExecutionId(), startedEvent);
                }

                @Override
                public void onInvocationCompleted(StepExecutionResult terminalEvent) {
                    result.getStepResults().add(terminalEvent);
                    publishStepProgressEvent(result.getExecutionId(), terminalEvent);
                }
            };

            sessionContext.setExecutionTarget("LOCAL_ENGINE");
            sessionContext.setTestCaseId(result.getTestCaseId());
            if (healingProposalPublisherFactory != null) {
                sessionContext.setSelfHealingEngine(
                        new com.openautomate.service.execution.healing.SelfHealingEngine(
                                healingProposalPublisherFactory.forProject(result.getProjectId())));
            }
            if (elementFingerprintService != null) {
                final String fpProjectId = result.getProjectId();
                sessionContext.setReferenceFingerprintLookup(objId -> {
                    try {
                        return elementFingerprintService.getActiveFingerprint(fpProjectId, objId).fingerprint();
                    } catch (Exception ignored) {
                        return null;
                    }
                });
                sessionContext.setReferenceFingerprintIdLookup(objId -> {
                    try {
                        return elementFingerprintService.getActiveFingerprint(fpProjectId, objId).id();
                    } catch (Exception ignored) {
                        return null;
                    }
                });
            }

            FlowExecutionContext flowContext = new FlowExecutionContext(
                    result.getExecutionId(),
                    result.getProjectId(),
                    currentIteration,
                    claimGen,
                    sessionContext,
                    objectResolver,
                    projectPath.resolve("resources"),
                    timeoutMs,
                    variableStack,
                    null,
                    guard,
                    telemetrySink,
                    preparer,
                    postProcessor,
                    Collections.emptyMap()
            );
            if (flowComponentService != null) {
                flowContext.setComponentResolver(flowComponentService);
            }

            FlowExecutionEngine flowEngine = new FlowExecutionEngine(stepExecutor, variableInterpolator);
            FlowExecutionResult flowResult = flowEngine.execute(nodes, flowContext);

            if (guard.isFenced()) {
                throw new StaleWorkerFencedException(result.getExecutionId(), claimGen, null);
            }

            if (stepMetricsService != null && flowResult.getInvocationResults() != null) {
                flowResult.getInvocationResults().forEach(stepMetricsService::recordInvocation);
            }
            if (platformExecutionMetricsService != null) {
                ExecutionStatus mappedStatus = switch (flowResult.getStatus()) {
                    case PASSED -> ExecutionStatus.PASSED;
                    case FAILED -> ExecutionStatus.FAILED;
                    case ERROR -> ExecutionStatus.ERROR;
                    case CANCELLED -> ExecutionStatus.CANCELLED;
                };
                platformExecutionMetricsService.recordTerminalExecution(mappedStatus);
            }

            result.setFailedInvocationId(flowResult.getFailedInvocationId());
            result.setFailedStepIndex(flowResult.getFailedExecutionSeq());

            switch (flowResult.getStatus()) {
                case CANCELLED -> result.setStatus(
                        (activeContext != null && activeContext.isCancellationRequested())
                                ? ExecutionStatus.CANCEL_PENDING
                                : ExecutionStatus.CANCELLED);
                case ERROR -> {
                    result.setStatus(ExecutionStatus.ERROR);
                    StepExecutionResult failedStep = flowResult.getInvocationResults().stream()
                            .filter(r -> r.getStatus() == StepExecutionStatus.ERROR)
                            .findFirst()
                            .orElse(null);
                    int seq = failedStep != null ? failedStep.getExecutionSeq()
                            : (flowResult.getFailedExecutionSeq() != null ? flowResult.getFailedExecutionSeq() : 1);
                    String stepName = failedStep != null ? failedStep.getStepName() : "Node";
                    result.setErrorMessage(String.format("Step %d ('%s') encountered error: %s",
                            seq, stepName, flowResult.getErrorMessage()));
                    if (failedStep != null) {
                        result.setFailureDetails(failedStep.getFailureDetails());
                    }
                }
                case FAILED -> {
                    result.setStatus(ExecutionStatus.FAILED);
                    StepExecutionResult failedStep = flowResult.getInvocationResults().stream()
                            .filter(r -> r.getStatus() == StepExecutionStatus.FAILED)
                            .findFirst()
                            .orElse(null);
                    int seq = failedStep != null ? failedStep.getExecutionSeq()
                            : (flowResult.getFailedExecutionSeq() != null ? flowResult.getFailedExecutionSeq() : 1);
                    String stepName = failedStep != null ? failedStep.getStepName() : "Node";
                    result.setErrorMessage(String.format("Step %d ('%s') failed: %s",
                            seq, stepName, flowResult.getErrorMessage()));
                    if (failedStep != null) {
                        result.setFailureDetails(failedStep.getFailureDetails());
                    }
                }
                case PASSED -> {
                    if (activeContext != null && activeContext.isCancellationRequested()) {
                        result.setStatus(ExecutionStatus.CANCEL_PENDING);
                    } else {
                        result.setStatus(ExecutionStatus.PASSED);
                    }
                }
            }
        }
    }

    private void captureStepScreenshot(Page page, Path projectPath, ExecutionResult result, int stepIndex,
            ScreenshotPhase phase, boolean fullPage) {
        captureStepScreenshot(page, projectPath, result, stepIndex, null, phase, fullPage);
    }

    private void captureStepScreenshot(Page page, Path projectPath, ExecutionResult result, int stepIndex,
            String invocationId, ScreenshotPhase phase, boolean fullPage) {
        if (page == null)
            return;
        try {
            if (page.isClosed())
                return;
            byte[] bytes = page.screenshot(new Page.ScreenshotOptions()
                    .setFullPage(fullPage)
                    .setTimeout(5000));
            String filename = "step_" + stepIndex + "_" + phase.name().toLowerCase() + ".png";
            String relativeKey = "screenshots/" + filename;
            StoredArtifactMetadata meta = storageService.storeArtifact(projectPath, result.getProjectId(),
                    result.getExecutionId(), relativeKey, bytes);

            ScreenshotArtifact artifact = new ScreenshotArtifact(
                    UUID.randomUUID().toString(),
                    stepIndex,
                    phase,
                    filename,
                    relativeKey,
                    meta.getStoredAt(),
                    meta.getFileSizeBytes(),
                    meta.getSha256Hash(),
                    meta.getContentType());
            artifact.setInvocationId(invocationId);
            artifact.setExecutionSeq(stepIndex);
            result.getScreenshots().add(artifact);

            // Associate with the corresponding step result
            for (StepExecutionResult stepRes : result.getStepResults()) {
                if ((invocationId != null && invocationId.equals(stepRes.getInvocationId()))
                        || stepRes.getStepIndex() == stepIndex) {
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

    private void publishStepProgressEvent(String executionId, StepExecutionResult stepResult) {
        if (executionPubSubBridge == null || stepResult == null) {
            return;
        }
        Map<String, Object> wsEvent = new LinkedHashMap<>();
        wsEvent.put("type", "STEP_PROGRESS");
        wsEvent.put("executionId", executionId);
        wsEvent.put("invocationId", stepResult.getInvocationId());
        wsEvent.put("invocationRevision", stepResult.getInvocationRevision());
        wsEvent.put("eventId", stepResult.getEventId());
        wsEvent.put("authoredNodeId", stepResult.getAuthoredNodeId());
        wsEvent.put("parentInvocationId", stepResult.getParentInvocationId());
        wsEvent.put("executionPath", stepResult.getExecutionPath());
        wsEvent.put("nodeType", stepResult.getNodeType() != null ? stepResult.getNodeType().name() : "ACTION");
        wsEvent.put("executionSeq", stepResult.getExecutionSeq());
        wsEvent.put("stepIndex", stepResult.getExecutionSeq() > 0 ? stepResult.getExecutionSeq() : stepResult.getStepIndex());
        wsEvent.put("stepId", stepResult.getStepId());
        wsEvent.put("stepName", stepResult.getStepName());
        wsEvent.put("action", stepResult.getAction() != null ? stepResult.getAction().name() : null);
        wsEvent.put("status", stepResult.getStatus() != null ? stepResult.getStatus().name() : "RUNNING");
        wsEvent.put("durationMs", stepResult.getDurationMs());
        wsEvent.put("skipReason", stepResult.getSkipReason());
        wsEvent.put("errorCode", stepResult.getErrorCode());
        wsEvent.put("errorMessage", stepResult.getErrorMessage());
        wsEvent.put("diagnostic", stepResult.getDiagnostic());
        executionPubSubBridge.publishEvent(executionId, wsEvent);
    }

    private void publishExecutionCompletedEvent(ExecutionResult result) {
        if (executionPubSubBridge == null || result == null || result.getStatus() == null) {
            return;
        }
        if (result.getStatus() == ExecutionStatus.QUEUED
                || result.getStatus() == ExecutionStatus.RUNNING
                || result.getStatus() == ExecutionStatus.CANCEL_PENDING) {
            return;
        }
        Map<String, Object> completionEvent = new LinkedHashMap<>();
        completionEvent.put("type", "EXECUTION_COMPLETED");
        completionEvent.put("executionId", result.getExecutionId());
        completionEvent.put("status", result.getStatus().name());
        completionEvent.put("durationMs", result.getDurationMs());
        completionEvent.put("errorMessage", result.getErrorMessage());
        completionEvent.put("failedStepIndex", result.getFailedStepIndex());
        completionEvent.put("failedInvocationId", result.getFailedInvocationId());
        executionPubSubBridge.publishEvent(result.getExecutionId(), completionEvent);
    }

    private void recordExecution(ExecutionResult result) {
        executionsById.put(result.getExecutionId(), result);

        Deque<ExecutionResult> history = projectExecutions.computeIfAbsent(
                result.getProjectId(), k -> new ArrayDeque<>());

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

    private ExecutionResponse waitForDistributedExecutionCompletion(Path projectPath, String projectId,
            String executionId, Integer timeoutMs, ActiveExecutionContext activeContext) {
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
                    log.info("Synchronous distributed execution {} completed with terminal status: {}", executionId,
                            current.getStatus());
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
            log.warn("Synchronous wait for distributed execution {} exceeded threshold of {}ms", executionId,
                    maxWaitMs);
        }
        return lastResult != null ? ExecutionResponse.fromDomain(lastResult) : null;
    }

    private com.openautomate.dto.grid.ExecutionAssignmentPackage.TestCasePayloadDto mapTestCaseToPayload(TestCase tc) {
        return new com.openautomate.dto.grid.ExecutionAssignmentPackage.TestCasePayloadDto(
                tc.getId(), tc.getName(), tc.getNodes());
    }

    private java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> mapObjectsToPayload(
            TestCase tc, TestObjectResolver resolver) {
        return mapObjectsToPayload(tc != null ? tc.getNodes() : null, resolver);
    }

    private java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> mapObjectsToPayload(
            List<TestNode> nodes, TestObjectResolver resolver) {
        java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> map = new java.util.HashMap<>();
        if (nodes != null && resolver != null) {
            for (TestNodeTreeWalker.WalkedNode walked : TestNodeTreeWalker.collectAllNodes(nodes)) {
                TestNode node = walked.node();
                if (node instanceof ActionNode s) {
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
                } else if (node instanceof VariableNode v && v.getObjectId() != null && !v.getObjectId().isBlank()) {
                    collectObjectPayload(v.getObjectId(), resolver, map);
                } else if (node instanceof ConditionalNode c) {
                    for (var b : c.getBranches()) {
                        if (b != null) collectConditionObjects(b.getCondition(), resolver, map);
                    }
                } else if (node instanceof WaitNode w) {
                    collectConditionObjects(w.getCondition(), resolver, map);
                } else if (node instanceof LoopNode l) {
                    collectConditionObjects(l.getCondition(), resolver, map);
                }
            }
        }
        return map;
    }

    private void collectConditionObjects(
            com.openautomate.model.flow.ConditionGroup group,
            TestObjectResolver resolver,
            java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> map) {
        if (group == null) return;
        for (ConditionClause clause : group.getClauses()) {
            if (clause != null && clause.getObjectId() != null && !clause.getObjectId().isBlank()) {
                collectObjectPayload(clause.getObjectId(), resolver, map);
            }
        }
        for (var nested : group.getNestedGroups()) {
            collectConditionObjects(nested, resolver, map);
        }
    }

    private void collectObjectPayload(String objId, TestObjectResolver resolver,
            java.util.Map<String, com.openautomate.dto.grid.ExecutionAssignmentPackage.TestObjectPayloadDto> map) {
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
                            l.getExact()));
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
                                    l.getExact()));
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
                    locDtos));
        }
    }

    @PreDestroy
    public void shutdown() {
        executorService.shutdown();
        cleanupWatchdogExecutor.shutdown();
    }
}
