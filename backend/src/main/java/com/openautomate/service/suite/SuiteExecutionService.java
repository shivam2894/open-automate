package com.openautomate.service.suite;

import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.SuiteExecutionConflictException;
import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.TestCase;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.*;
import com.openautomate.logging.LoggingContext;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.execution.SharedBrowserSession;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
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
 * Sequential execution service for Test Suites.
 * Validates suites, snapshots test cases, executes each test case sequentially via Stage 4's ExecutionService,
 * enforces failure policies (CONTINUE_ON_FAILURE, STOP_ON_FAILURE), updates live progress, and records history.
 */
@Service
public class SuiteExecutionService {

    private static final Logger log = LoggerFactory.getLogger(SuiteExecutionService.class);

    private final ProjectRegistryService projectRegistryService;
    private final TestSuiteService testSuiteService;
    private final TestCaseFilesystemService testCaseFilesystemService;
    private final ExecutionService executionService;
    private final SuiteExecutionHistoryService historyService;
    private final com.openautomate.service.git.GitRepositoryService gitRepositoryService;
    private final com.openautomate.service.git.GitRevisionDefinitionResolver gitRevisionDefinitionResolver;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private final com.openautomate.repository.SuiteExecutionJpaRepository suiteExecutionJpaRepository;
    private final com.openautomate.service.auth.SecurityAuditService securityAuditService;
    private final com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper concurrencyGatekeeper;
    private final com.openautomate.service.data.ProjectDataFileReader dataFileReader;
    private final com.openautomate.service.data.VariableInterpolator variableInterpolator;
    private com.openautomate.repository.DatasetJpaRepository datasetRepository;
    private com.openautomate.repository.DatasetVariableMappingJpaRepository mappingRepository;
    private com.openautomate.repository.DatasetExecutionSnapshotJpaRepository snapshotRepository;
    private com.openautomate.service.data.format.DatasetFormatRegistry datasetFormatRegistry;
    private final tools.jackson.databind.ObjectMapper objectMapper = new tools.jackson.databind.ObjectMapper();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDatasetRepository(com.openautomate.repository.DatasetJpaRepository datasetRepository) {
        this.datasetRepository = datasetRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMappingRepository(com.openautomate.repository.DatasetVariableMappingJpaRepository mappingRepository) {
        this.mappingRepository = mappingRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSnapshotRepository(com.openautomate.repository.DatasetExecutionSnapshotJpaRepository snapshotRepository) {
        this.snapshotRepository = snapshotRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setDatasetFormatRegistry(com.openautomate.service.data.format.DatasetFormatRegistry datasetFormatRegistry) {
        this.datasetFormatRegistry = datasetFormatRegistry;
    }

    private com.openautomate.service.execution.ExecutionHeartbeatService heartbeatService;
    private com.openautomate.service.cluster.ClusterNodeRegistryService clusterNodeRegistryService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setHeartbeatService(com.openautomate.service.execution.ExecutionHeartbeatService heartbeatService) {
        this.heartbeatService = heartbeatService;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setClusterNodeRegistryService(com.openautomate.service.cluster.ClusterNodeRegistryService clusterNodeRegistryService) {
        this.clusterNodeRegistryService = clusterNodeRegistryService;
    }

    private final ExecutorService suiteExecutor = Executors.newCachedThreadPool();
    private final ScheduledExecutorService suiteCleanupWatchdogExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "suite-cleanup-watchdog");
        t.setDaemon(true);
        return t;
    });

    private volatile long cleanupTimeoutMs = 15000; // 15s default

    // Track active runs to prevent concurrent execution of the same suite: projectId:suiteId -> suiteExecutionId
    private final ConcurrentHashMap<String, String> activeSuiteExecutions = new ConcurrentHashMap<>();
    // Track active suite execution contexts: suiteExecutionId -> ActiveSuiteContext
    private final ConcurrentHashMap<String, ActiveSuiteContext> activeSuiteContexts = new ConcurrentHashMap<>();

    public void setCleanupTimeoutMs(long cleanupTimeoutMs) {
        this.cleanupTimeoutMs = cleanupTimeoutMs;
    }

    public long getCleanupTimeoutMs() {
        return cleanupTimeoutMs;
    }

    public com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper getConcurrencyGatekeeper() {
        return concurrencyGatekeeper;
    }

    public static class SuiteExecutionTask {
        private final int taskIndex;
        private final int order;
        private final String testCaseId;
        private final String testCaseName;
        private final Integer iterationIndex;
        private final Integer totalIterations;
        private final Map<String, String> iterationVariables;
        private final String iterationDataSummary;
        private final String datasetPath;
        private final String datasetSha256;
        private final String datasetId;
        private final String datasetSnapshotId;
        private final String mappingId;
        private final String resolvedMapping;

        public SuiteExecutionTask(int taskIndex, int order, String testCaseId, String testCaseName,
                                  Integer iterationIndex, Integer totalIterations,
                                  Map<String, String> iterationVariables, String iterationDataSummary,
                                  String datasetPath, String datasetSha256) {
            this(taskIndex, order, testCaseId, testCaseName, iterationIndex, totalIterations,
                    iterationVariables, iterationDataSummary, datasetPath, datasetSha256,
                    null, null, null, null);
        }

        public SuiteExecutionTask(int taskIndex, int order, String testCaseId, String testCaseName,
                                  Integer iterationIndex, Integer totalIterations,
                                  Map<String, String> iterationVariables, String iterationDataSummary,
                                  String datasetPath, String datasetSha256,
                                  String datasetId, String datasetSnapshotId,
                                  String mappingId, String resolvedMapping) {
            this.taskIndex = taskIndex;
            this.order = order;
            this.testCaseId = testCaseId;
            this.testCaseName = testCaseName;
            this.iterationIndex = iterationIndex;
            this.totalIterations = totalIterations;
            this.iterationVariables = iterationVariables != null ? Map.copyOf(iterationVariables) : Collections.emptyMap();
            this.iterationDataSummary = iterationDataSummary;
            this.datasetPath = datasetPath;
            this.datasetSha256 = datasetSha256;
            this.datasetId = datasetId;
            this.datasetSnapshotId = datasetSnapshotId;
            this.mappingId = mappingId;
            this.resolvedMapping = resolvedMapping;
        }

        public int getTaskIndex() { return taskIndex; }
        public int getOrder() { return order; }
        public String getTestCaseId() { return testCaseId; }
        public String getTestCaseName() { return testCaseName; }
        public Integer getIterationIndex() { return iterationIndex; }
        public Integer getTotalIterations() { return totalIterations; }
        public Map<String, String> getIterationVariables() { return iterationVariables; }
        public String getIterationDataSummary() { return iterationDataSummary; }
        public String getDatasetPath() { return datasetPath; }
        public String getDatasetSha256() { return datasetSha256; }
        public String getDatasetId() { return datasetId; }
        public String getDatasetSnapshotId() { return datasetSnapshotId; }
        public String getMappingId() { return mappingId; }
        public String getResolvedMapping() { return resolvedMapping; }
    }

    public static class ActiveSuiteContext {
        private final String suiteExecutionId;
        private final String projectId;
        private final String suiteId;
        private final java.util.concurrent.atomic.AtomicBoolean cancellationRequested = new java.util.concurrent.atomic.AtomicBoolean(false);
        private volatile String cancellationReason;
        private volatile Instant cancellationRequestedAt;
        private volatile UUID cancelledByUserId;
        private final java.util.Set<String> activeChildExecutionIds = java.util.concurrent.ConcurrentHashMap.newKeySet();
        private volatile String currentChildExecutionId;
        private final java.util.concurrent.CountDownLatch completionLatch = new java.util.concurrent.CountDownLatch(1);

        public ActiveSuiteContext(String suiteExecutionId, String projectId, String suiteId) {
            this.suiteExecutionId = suiteExecutionId;
            this.projectId = projectId;
            this.suiteId = suiteId;
        }

        public String getSuiteExecutionId() {
            return suiteExecutionId;
        }

        public String getProjectId() {
            return projectId;
        }

        public String getSuiteId() {
            return suiteId;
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

        public String getCurrentChildExecutionId() {
            return currentChildExecutionId;
        }

        public void setCurrentChildExecutionId(String currentChildExecutionId) {
            this.currentChildExecutionId = currentChildExecutionId;
            if (currentChildExecutionId != null) {
                this.activeChildExecutionIds.add(currentChildExecutionId);
            }
        }

        public void addChildExecutionId(String executionId) {
            if (executionId != null) {
                this.activeChildExecutionIds.add(executionId);
                this.currentChildExecutionId = executionId;
            }
        }

        public void removeChildExecutionId(String executionId) {
            if (executionId != null) {
                this.activeChildExecutionIds.remove(executionId);
                if (Objects.equals(this.currentChildExecutionId, executionId)) {
                    this.currentChildExecutionId = activeChildExecutionIds.stream().findFirst().orElse(null);
                }
            }
        }

        public java.util.Set<String> getActiveChildExecutionIds() {
            return java.util.Collections.unmodifiableSet(activeChildExecutionIds);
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
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SuiteExecutionService(ProjectRegistryService projectRegistryService,
                                 TestSuiteService testSuiteService,
                                 TestCaseFilesystemService testCaseFilesystemService,
                                 ExecutionService executionService,
                                 SuiteExecutionHistoryService historyService,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.git.GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                                 com.openautomate.service.auth.ProjectSecurityService securityService,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.repository.SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.auth.SecurityAuditService securityAuditService,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper concurrencyGatekeeper,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.data.ProjectDataFileReader dataFileReader,
                                 @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.data.VariableInterpolator variableInterpolator) {
        this.projectRegistryService = java.util.Objects.requireNonNull(projectRegistryService, "ProjectRegistryService must not be null");
        this.testSuiteService = java.util.Objects.requireNonNull(testSuiteService, "TestSuiteService must not be null");
        this.testCaseFilesystemService = java.util.Objects.requireNonNull(testCaseFilesystemService, "TestCaseFilesystemService must not be null");
        this.executionService = java.util.Objects.requireNonNull(executionService, "ExecutionService must not be null");
        this.historyService = java.util.Objects.requireNonNull(historyService, "SuiteExecutionHistoryService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.gitRevisionDefinitionResolver = gitRevisionDefinitionResolver;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
        this.suiteExecutionJpaRepository = suiteExecutionJpaRepository;
        this.securityAuditService = securityAuditService;
        this.concurrencyGatekeeper = concurrencyGatekeeper != null ? concurrencyGatekeeper : new com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper(new com.openautomate.config.OpenAutomateProperties());
        this.dataFileReader = dataFileReader != null ? dataFileReader : new com.openautomate.service.data.ProjectDataFileReader();
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new com.openautomate.service.data.VariableInterpolator();
    }

    public SuiteExecutionService(ProjectRegistryService projectRegistryService,
                                 TestSuiteService testSuiteService,
                                 TestCaseFilesystemService testCaseFilesystemService,
                                 ExecutionService executionService,
                                 SuiteExecutionHistoryService historyService,
                                 com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                                 com.openautomate.service.git.GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                                 com.openautomate.service.auth.ProjectSecurityService securityService,
                                 com.openautomate.repository.SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                 com.openautomate.service.auth.SecurityAuditService securityAuditService,
                                 com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper concurrencyGatekeeper) {
        this(projectRegistryService,
             testSuiteService,
             testCaseFilesystemService,
             executionService,
             historyService,
             gitRepositoryService,
             gitRevisionDefinitionResolver,
             securityService,
             suiteExecutionJpaRepository,
             securityAuditService,
             concurrencyGatekeeper,
             null,
             null);
    }

    public SuiteExecutionService(ProjectRegistryService projectRegistryService,
                                 TestSuiteService testSuiteService,
                                 TestCaseFilesystemService testCaseFilesystemService,
                                 ExecutionService executionService,
                                 SuiteExecutionHistoryService historyService,
                                 com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                                 com.openautomate.service.git.GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                                 com.openautomate.service.auth.ProjectSecurityService securityService,
                                 com.openautomate.repository.SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                 com.openautomate.service.auth.SecurityAuditService securityAuditService) {
        this(projectRegistryService,
             testSuiteService,
             testCaseFilesystemService,
             executionService,
             historyService,
             gitRepositoryService,
             gitRevisionDefinitionResolver,
             securityService,
             suiteExecutionJpaRepository,
             securityAuditService,
             null);
    }

    public SuiteExecutionService(ProjectRegistryService projectRegistryService,
                                 TestSuiteService testSuiteService,
                                 TestCaseFilesystemService testCaseFilesystemService,
                                 ExecutionService executionService,
                                 SuiteExecutionHistoryService historyService,
                                 com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                                 com.openautomate.service.git.GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                                 com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(projectRegistryService,
             testSuiteService,
             testCaseFilesystemService,
             executionService,
             historyService,
             gitRepositoryService,
             gitRevisionDefinitionResolver,
             securityService,
             null,
             null,
             null);
    }

    public SuiteExecutionService(ProjectRegistryService projectRegistryService,
                                 TestSuiteService testSuiteService,
                                 TestCaseFilesystemService testCaseFilesystemService,
                                 ExecutionService executionService,
                                 SuiteExecutionHistoryService historyService,
                                 com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(projectRegistryService, testSuiteService, testCaseFilesystemService, executionService, historyService, null, null, securityService, null, null, null);
    }

    public SuiteExecutionService(ProjectRegistryService projectRegistryService,
                                 TestSuiteService testSuiteService,
                                 TestCaseFilesystemService testCaseFilesystemService,
                                 ExecutionService executionService,
                                 SuiteExecutionHistoryService historyService,
                                 com.openautomate.service.auth.ProjectSecurityService securityService,
                                 com.openautomate.service.auth.SecurityAuditService securityAuditService) {
        this(projectRegistryService, testSuiteService, testCaseFilesystemService, executionService, historyService, null, null, securityService, null, securityAuditService, null);
    }

    /**
     * Initiates asynchronous sequential execution of a test suite.
     */
    public SuiteExecutionResponse startSuiteExecution(String projectId, String suiteId, StartSuiteExecutionRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Path.of(project.getPath());

        ReentrantLock lock = gitRepositoryService != null ? gitRepositoryService.getProjectLock(projectPath) : null;
        if (lock != null) {
            lock.lock();
        }
        String commitSha;
        TestSuite suite;
        try {
            String rawRevision = (request != null && request.getGitRevision() != null && !request.getGitRevision().isBlank())
                    ? request.getGitRevision().trim()
                    : null;

            if (gitRepositoryService != null) {
                if (rawRevision == null || rawRevision.isBlank()) {
                    GitStatusResponse status = gitRepositoryService.getRepositoryStatus(projectPath);
                    if (status != null && status.getConflictingFiles() != null && !status.getConflictingFiles().isEmpty()) {
                        throw new GitOperationException("Cannot execute suite: repository has unresolved merge conflicts in "
                                + status.getConflictingFiles().size() + " file(s). Please resolve conflicts before executing.");
                    }
                }
                commitSha = gitRepositoryService.resolveRevision(projectPath, rawRevision);
            } else {
                commitSha = rawRevision;
            }

            suite = null;
            if (commitSha != null && gitRevisionDefinitionResolver != null) {
                suite = gitRevisionDefinitionResolver.readTestSuiteAtRevision(projectPath, commitSha, suiteId);
            }
            if (suite == null) {
                suite = testSuiteService.getTestSuiteEntity(projectId, suiteId);
            }

            // 1. Validate the suite before starting execution
            SuiteValidationResult validationResult = testSuiteService.validateSuiteDefinition(projectPath, suite);
            if (!validationResult.isValid()) {
                String issueSummary = validationResult.getIssues().stream()
                        .map(i -> i.getField() + ": " + i.getMessage())
                        .collect(Collectors.joining("; "));
                throw new TestSuiteValidationException(
                        String.format("Cannot execute suite '%s': contains %d validation error(s). %s",
                                suite.getName(), validationResult.getErrorCount(), issueSummary)
                );
            }
        } finally {
            if (lock != null) {
                lock.unlock();
            }
        }

        // Check concurrent execution policy
        String lockKey = projectId + ":" + suiteId;
        String executionId = "sexec-" + UUID.randomUUID().toString().substring(0, 12);
        String existingActive = activeSuiteExecutions.putIfAbsent(lockKey, executionId);
        if (existingActive != null) {
            throw new SuiteExecutionConflictException(projectId, suiteId, existingActive);
        }

        // 2. Capture a snapshot of the suite's ordered test case references at execution start
        List<TestSuiteTestCaseLink> snapshotLinks = new ArrayList<>(suite.getTestCases());
        snapshotLinks.sort(Comparator.comparingInt(TestSuiteTestCaseLink::getOrder));

        SuiteBrowserMode effectiveBrowserMode = (request != null && request.getBrowserMode() != null)
                ? request.getBrowserMode()
                : (suite.getBrowserMode() != null ? suite.getBrowserMode() : SuiteBrowserMode.ISOLATED);

        int effectiveWorkers = (request != null && request.getParallelWorkers() != null)
                ? request.getParallelWorkers()
                : (suite.getParallelWorkers() > 0 ? suite.getParallelWorkers() : 1);

        if (effectiveWorkers < 1 || effectiveWorkers > 8) {
            throw new TestSuiteValidationException("parallelWorkers must be between 1 and 8, but was " + effectiveWorkers);
        }

        if (effectiveWorkers > 1 && effectiveBrowserMode == SuiteBrowserMode.SHARED_SESSION) {
            throw new TestSuiteValidationException("Parallel execution requires ISOLATED browser mode. SHARED_SESSION is incompatible with parallelWorkers > 1.");
        }

        int maxProjectWorkers = concurrencyGatekeeper.getMaxProjectWorkers();
        if (effectiveWorkers > maxProjectWorkers) {
            throw new TestSuiteValidationException(
                    String.format("Requested parallelWorkers (%d) exceeds project concurrency limit (%d)",
                            effectiveWorkers, maxProjectWorkers));
        }

        SuiteExecutionResult result = new SuiteExecutionResult(
                executionId,
                projectId,
                suiteId,
                suite.getName(),
                suite.getFailurePolicy(),
                effectiveBrowserMode,
                effectiveWorkers
        );
        result.setGitCommitSha(commitSha);
        boolean hasDataProviders = snapshotLinks != null && snapshotLinks.stream().anyMatch(l ->
                l.getDataProvider() != null && l.getDataProvider().getDatasetId() != null && !l.getDataProvider().getDatasetId().isBlank());
        result.setDataDriven(hasDataProviders);
        if (hasDataProviders) {
            result.setDatasetPath("data-driven");
        }
        if (request != null) {
            result.setScheduleId(request.getScheduleId());
            result.setTriggerIdempotencyKey(request.getTriggerIdempotencyKey());
        }
        result.setStartTime(Instant.now());
        result.setStatus(SuiteExecutionStatus.RUNNING);

        String nodeId = clusterNodeRegistryService != null ? clusterNodeRegistryService.getNodeId() : "local-node";
        String incId = clusterNodeRegistryService != null ? clusterNodeRegistryService.getIncarnationId() : "default";
        String workerId = nodeId + ":" + incId + ":suite-coordinator";
        result.setClaimedByWorker(workerId);
        result.setClaimGeneration(1L);
        int leaseTtl = heartbeatService != null ? heartbeatService.getLeaseTtlSeconds() : 300;
        result.setClaimExpiresAt(Instant.now().plusSeconds(leaseTtl));
        result.setLastHeartbeatAt(Instant.now());

        // Pre-populate testCaseResults and tasks with QUEUED status from immutable revision or filesystem
        List<SuiteExecutionTask> tasks = new ArrayList<>();
        List<TestCaseExecutionSummary> summaries = new ArrayList<>();
        int taskOrder = 1;
        String suiteDatasetPath = null;
        String suiteDatasetSha256 = null;

        try {
            // Pre-persist initial suite execution record so foreign-key relations
            // (such as dataset_execution_snapshots referencing suite_executions) are valid
            historyService.saveExecutionReport(projectPath, result);
            if (heartbeatService != null) {
                heartbeatService.registerSuite(executionId, 1L, workerId);
            }

            for (TestSuiteTestCaseLink link : snapshotLinks) {
                String tcName = link.getTestCaseId();
                List<com.openautomate.model.TestStep> tcSteps = Collections.emptyList();
                if (commitSha != null && gitRevisionDefinitionResolver != null) {
                    try {
                        TestCase tcAtRev = gitRevisionDefinitionResolver.readTestCaseAtRevision(projectPath, commitSha, link.getTestCaseId());
                        if (tcAtRev != null) {
                            if (tcAtRev.getName() != null) {
                                tcName = tcAtRev.getName();
                            }
                            if (tcAtRev.getSteps() != null) {
                                tcSteps = tcAtRev.getSteps();
                            }
                        }
                    } catch (Exception ex) {
                        log.warn("Could not read test case {} from revision {}: {}", link.getTestCaseId(), commitSha, ex.getMessage());
                    }
                } else {
                    Optional<TestCase> tcOpt = testCaseFilesystemService.readTestCase(projectPath, link.getTestCaseId());
                    if (tcOpt.isPresent()) {
                        if (tcOpt.get().getName() != null) {
                            tcName = tcOpt.get().getName();
                        }
                        if (tcOpt.get().getSteps() != null) {
                            tcSteps = tcOpt.get().getSteps();
                        }
                    }
                }

                if (link.getDataProvider() != null && link.getDataProvider().getDatasetId() != null && !link.getDataProvider().getDatasetId().isBlank()) {
                    String datasetIdStr = link.getDataProvider().getDatasetId().trim();

                    if (datasetRepository == null) {
                        throw new TestSuiteValidationException("Dataset repository is unavailable for resolving dataset: " + datasetIdStr);
                    }

                    com.openautomate.repository.entity.DatasetEntity dataset = datasetRepository.findById(datasetIdStr)
                            .orElseThrow(() -> new TestSuiteValidationException("Dataset not found: " + datasetIdStr));

                    if (!projectId.equals(dataset.getProjectId())) {
                        throw new TestSuiteValidationException("Dataset '" + dataset.getName() + "' does not belong to project " + projectId);
                    }

                    Path datasetFile = projectPath.resolve(dataset.getStoragePath()).normalize();
                    if (!java.nio.file.Files.exists(datasetFile)) {
                        throw new TestSuiteValidationException("Dataset file on disk not found: " + dataset.getStoragePath());
                    }

                    // Read and parse under project lock
                    com.openautomate.model.data.TabularDataset parsed;
                    ReentrantLock projLock = gitRepositoryService != null ? gitRepositoryService.getProjectLock(projectPath) : null;
                    if (projLock != null) {
                        projLock.lock();
                    }
                    try (java.io.InputStream in = java.nio.file.Files.newInputStream(datasetFile)) {
                        com.openautomate.service.data.format.DatasetFormatHandler handler =
                                datasetFormatRegistry != null ? datasetFormatRegistry.resolveHandler(dataset.getFormat())
                                        : new com.openautomate.service.data.format.DatasetFormatRegistry().resolveHandler(dataset.getFormat());
                        parsed = handler.parse(in, dataset.getName());
                    } catch (Exception ex) {
                        throw new TestSuiteValidationException("Failed to read dataset '" + dataset.getName() + "': " + ex.getMessage());
                    } finally {
                        if (projLock != null) {
                            projLock.unlock();
                        }
                    }

                    if (parsed.getRows().isEmpty()) {
                        throw new TestSuiteValidationException(String.format("Dataset '%s' configured for test case '%s' contains no data rows.", dataset.getName(), tcName));
                    }

                    // Insert or reuse snapshot
                    String snapshotId = null;
                    if (snapshotRepository != null) {
                        try {
                            String columnsJson = objectMapper.writeValueAsString(parsed.getColumns());
                            String rowsJson = objectMapper.writeValueAsString(parsed.getRows());
                            snapshotId = snapshotRepository.insertOrReuseSnapshot(
                                    UUID.randomUUID().toString(),
                                    executionId,
                                    dataset.getId(),
                                    dataset.getName(),
                                    dataset.getVersion(),
                                    dataset.getSha256Hash(),
                                    dataset.getFormat(),
                                    parsed.getRows().size(),
                                    columnsJson,
                                    rowsJson
                            );
                            log.info("Created or reused dataset snapshot '{}' (dataset={}, executionId={}, rows={})",
                                    snapshotId, dataset.getName(), executionId, parsed.getRows().size());
                        } catch (Exception ex) {
                            log.error("Failed to insert or reuse snapshot for dataset {}: {}", dataset.getId(), ex.getMessage(), ex);
                            throw new TestSuiteValidationException("Snapshot creation failed: " + ex.getMessage());
                        }
                    }

                    // Resolve Mapping per variable (Tiers 1-4)
                    Set<String> requiredVars = com.openautomate.service.data.VariableInterpolator.extractVariableNames(tcSteps);

                    // Tier 1: Link-level overrides
                    Map<String, String> linkOverrides = link.getDataProvider().getMappingOverrides() != null
                            ? link.getDataProvider().getMappingOverrides() : Collections.emptyMap();

                    // Tier 2: Named profile
                    Map<String, String> namedRules = Collections.emptyMap();
                    String mappingIdStr = link.getDataProvider().getMappingId();
                    if (mappingIdStr != null && !mappingIdStr.isBlank()) {
                        if (mappingRepository != null) {
                            com.openautomate.repository.entity.DatasetVariableMappingEntity profile = mappingRepository.findById(mappingIdStr.trim())
                                    .orElseThrow(() -> new TestSuiteValidationException("Mapping profile not found: " + mappingIdStr));
                            if (!dataset.getId().equals(profile.getDatasetId())) {
                                throw new TestSuiteValidationException("Mapping profile '" + profile.getName() + "' does not belong to dataset " + dataset.getName());
                            }
                            if (profile.getMappingRules() != null && !profile.getMappingRules().isBlank()) {
                                try {
                                    namedRules = objectMapper.readValue(profile.getMappingRules(), new tools.jackson.core.type.TypeReference<Map<String, String>>() {});
                                } catch (Exception ignored) {}
                            }
                        }
                    }

                    // Tier 3: Default profile
                    Map<String, String> defaultRules = Collections.emptyMap();
                    if (mappingRepository != null) {
                        Optional<com.openautomate.repository.entity.DatasetVariableMappingEntity> defaultProfile =
                                mappingRepository.findByDatasetIdAndIsDefaultTrue(dataset.getId());
                        if (defaultProfile.isPresent() && defaultProfile.get().getMappingRules() != null && !defaultProfile.get().getMappingRules().isBlank()) {
                            try {
                                defaultRules = objectMapper.readValue(defaultProfile.get().getMappingRules(), new tools.jackson.core.type.TypeReference<Map<String, String>>() {});
                            } catch (Exception ignored) {}
                        }
                    }

                    // Tier 4: Direct column match against parsed.getColumns()
                    Set<String> availableColumns = new HashSet<>(parsed.getColumns());

                    Map<String, String> resolvedMapping = new LinkedHashMap<>();
                    if (requiredVars.isEmpty()) {
                        for (String col : parsed.getColumns()) {
                            resolvedMapping.put(col, col);
                        }
                    } else {
                        for (String varName : requiredVars) {
                            String matchedCol = null;
                            if (linkOverrides.containsKey(varName)) {
                                matchedCol = linkOverrides.get(varName);
                            } else if (namedRules.containsKey(varName)) {
                                matchedCol = namedRules.get(varName);
                            } else if (defaultRules.containsKey(varName)) {
                                matchedCol = defaultRules.get(varName);
                            } else if (availableColumns.contains(varName)) {
                                // Tier 4 (Fallback): Exact, case-sensitive direct column match
                                matchedCol = varName;
                            }

                            if (matchedCol == null || !availableColumns.contains(matchedCol)) {
                                throw new TestSuiteValidationException("Dataset mapping validation failed: Required variable '" + varName
                                        + "' cannot be satisfied (matched column: '" + matchedCol + "') in dataset '" + dataset.getName() + "'");
                            }
                            resolvedMapping.put(varName, matchedCol);
                        }
                    }

                    String resolvedMappingJson = null;
                    try {
                        resolvedMappingJson = objectMapper.writeValueAsString(resolvedMapping);
                    } catch (Exception ignored) {}

                    if (suiteDatasetPath == null) {
                        suiteDatasetPath = dataset.getStoragePath();
                        suiteDatasetSha256 = dataset.getSha256Hash();
                    }

                    List<Map<String, String>> rows = parsed.getRows();
                    int totalRows = rows.size();
                    for (int r = 0; r < totalRows; r++) {
                        int iterIndex = r + 1;
                        Map<String, String> rowData = rows.get(r);
                        Map<String, String> mappedVars = new LinkedHashMap<>();
                        for (Map.Entry<String, String> entry : resolvedMapping.entrySet()) {
                            mappedVars.put(entry.getKey(), rowData.getOrDefault(entry.getValue(), ""));
                        }
                        String maskedSummary = variableInterpolator.buildMaskedDataSummary(mappedVars);
                        String iterName = String.format("%s [%d/%d]", tcName, iterIndex, totalRows);
                        SuiteExecutionTask task = new SuiteExecutionTask(
                                tasks.size(),
                                taskOrder++,
                                link.getTestCaseId(),
                                iterName,
                                iterIndex,
                                totalRows,
                                mappedVars,
                                maskedSummary,
                                dataset.getStoragePath(),
                                dataset.getSha256Hash(),
                                dataset.getId().toString(),
                                snapshotId,
                                link.getDataProvider().getMappingId(),
                                resolvedMappingJson
                        );
                        tasks.add(task);
                        TestCaseExecutionSummary summary = new TestCaseExecutionSummary(
                                task.getOrder(),
                                task.getTestCaseId(),
                                task.getTestCaseName(),
                                task.getIterationIndex(),
                                task.getTotalIterations(),
                                task.getIterationDataSummary()
                        );
                        summary.setDatasetPath(task.getDatasetPath());
                        summary.setDatasetSha256(task.getDatasetSha256());
                        summary.setDatasetId(task.getDatasetId());
                        summary.setDatasetSnapshotId(task.getDatasetSnapshotId());
                        summary.setMappingId(task.getMappingId());
                        summary.setResolvedMapping(task.getResolvedMapping());
                        summaries.add(summary);
                    }
                } else {
                    SuiteExecutionTask task = new SuiteExecutionTask(
                            tasks.size(),
                            taskOrder++,
                            link.getTestCaseId(),
                            tcName,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null
                    );
                    tasks.add(task);
                    summaries.add(new TestCaseExecutionSummary(task.getOrder(), task.getTestCaseId(), task.getTestCaseName()));
                }
            }
        } catch (Exception ex) {
            if (heartbeatService != null) {
                heartbeatService.unregisterSuite(executionId);
            }
            activeSuiteExecutions.remove(lockKey);
            result.setStatus(SuiteExecutionStatus.FAILED);
            result.setEndTime(Instant.now());
            result.setFailureSummary("Initialization failed: " + ex.getMessage());
            result.setStopReason(ex.getMessage());
            try {
                historyService.saveExecutionReport(projectPath, result);
            } catch (Exception saveEx) {
                log.error("Failed to persist failed initialization state: {}", saveEx.getMessage());
            }
            if (ex instanceof RuntimeException) {
                throw (RuntimeException) ex;
            }
            throw new TestSuiteValidationException(ex.getMessage());
        }

        if (suiteDatasetPath != null) {
            result.setDatasetPath(suiteDatasetPath);
        }
        result.setDatasetSha256(suiteDatasetSha256);
        result.setTotalTestCases(tasks.size());
        result.setTestCaseResults(summaries);

        // Record initial state in memory and update persistent execution record with queued tasks
        historyService.recordExecutionState(result);
        historyService.saveExecutionReport(projectPath, result);

        // Asynchronously execute on worker thread
        StartSuiteExecutionRequest execReq = request != null ? request : new StartSuiteExecutionRequest();
        com.openautomate.model.execution.BrowserEngine engine = execReq.getBrowser() != null
                ? execReq.getBrowser()
                : (suite.getBrowser() != null ? suite.getBrowser() : com.openautomate.model.execution.BrowserEngine.CHROMIUM);
        result.setBrowser(engine);
        result.setScreenshotOnFailure(execReq.getScreenshotOnFailure());
        result.setScreenshotBeforeStep(execReq.getScreenshotBeforeStep());
        result.setScreenshotAfterStep(execReq.getScreenshotAfterStep());
        result.setFullPageScreenshot(execReq.getFullPageScreenshot());
        result.setTraceMode(execReq.getTraceMode());

        if (LoggingContext.getCorrelationId() == null) {
            LoggingContext.setCorrelationId("suite-" + UUID.randomUUID().toString().substring(0, 12));
        }
        LoggingContext.setProjectId(projectId);
        LoggingContext.setSuiteId(suiteId);
        LoggingContext.setExecutionId(executionId);

        ActiveSuiteContext activeSuiteContext = new ActiveSuiteContext(executionId, projectId, suiteId);
        activeSuiteContexts.put(executionId, activeSuiteContext);

        final org.springframework.security.core.context.SecurityContext callingSecurityContext =
                org.springframework.security.core.context.SecurityContextHolder.getContext();

        suiteExecutor.submit(LoggingContext.wrap(() -> {
            if (callingSecurityContext != null && callingSecurityContext.getAuthentication() != null) {
                org.springframework.security.core.context.SecurityContextHolder.setContext(callingSecurityContext);
            }
            try {
                LoggingContext.setProjectId(projectId);
                LoggingContext.setSuiteId(suiteId);
                LoggingContext.setExecutionId(executionId);
                if (effectiveWorkers > 1) {
                    runParallelSuite(projectPath, result, tasks, execReq, lockKey, activeSuiteContext, effectiveWorkers);
                } else {
                    runSequentialSuite(projectPath, result, tasks, execReq, lockKey, activeSuiteContext);
                }
            } catch (Throwable t) {
                log.error("Unexpected error in suite execution {}: {}", executionId, t.getMessage(), t);
                result.setStatus(SuiteExecutionStatus.FAILED);
                result.setEndTime(Instant.now());
                result.setFailureSummary("Internal execution error: " + t.getMessage());
                historyService.saveExecutionReport(projectPath, result);
            } finally {
                if (heartbeatService != null) {
                    heartbeatService.unregisterSuite(executionId);
                }
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
                activeSuiteContext.markCompleted();
                activeSuiteContexts.remove(executionId);
                activeSuiteExecutions.remove(lockKey);
                LoggingContext.clear();
            }
        }));

        return SuiteExecutionResponse.fromDomain(result);
    }

    public ActiveSuiteContext getActiveSuiteContext(String suiteExecutionId) {
        return activeSuiteContexts.get(suiteExecutionId);
    }

    public ConcurrentHashMap<String, ActiveSuiteContext> getActiveSuiteContexts() {
        return activeSuiteContexts;
    }

    /**
     * Cancels an in-flight or queued suite execution, or safely returns terminal status if already completed.
     */
    @org.springframework.transaction.annotation.Transactional
    public SuiteExecutionResponse cancelSuiteExecution(String projectId, String suiteId, String executionId, String reason) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Path.of(project.getPath());

        SuiteExecutionResult result = historyService.getExecution(projectPath, projectId, executionId);
        if (result == null) {
            throw new com.openautomate.exception.SuiteExecutionNotFoundException(projectId, executionId);
        }

        if (!projectId.equals(result.getProjectId())) {
            log.warn("IDOR attempt: suite execution {} belongs to project {}, not requested project {}",
                    executionId, result.getProjectId(), projectId);
            throw new com.openautomate.exception.SuiteExecutionNotFoundException(projectId, executionId);
        }

        if (suiteId != null && !suiteId.isBlank() && !suiteId.equals(result.getSuiteId())) {
            log.warn("Suite mismatch: execution {} belongs to suite {}, not requested suite {}",
                    executionId, result.getSuiteId(), suiteId);
            throw new com.openautomate.exception.SuiteExecutionNotFoundException(projectId, executionId);
        }

        // Idempotency: If already in a terminal state (PASSED, FAILED, ERROR, CANCELLED), return existing result (HTTP 200)
        if (result.getStatus().isTerminal()) {
            log.info("Suite execution {} is already in terminal state {}, cancel is a no-op",
                    executionId, result.getStatus());
            return SuiteExecutionResponse.fromDomain(result);
        }

        // Idempotency: If already CANCEL_PENDING, return current state (HTTP 202)
        if (result.getStatus() == SuiteExecutionStatus.CANCEL_PENDING) {
            log.info("Suite execution {} is already in CANCEL_PENDING state", executionId);
            return SuiteExecutionResponse.fromDomain(result);
        }

        com.openautomate.repository.entity.UserEntity currentUser = null;
        try {
            currentUser = securityService.getCurrentUser();
        } catch (Exception ignored) {}

        UUID userId = currentUser != null ? currentUser.getId() : null;
        String email = currentUser != null ? currentUser.getEmail() : null;

        Instant requestedAt = Instant.now();
        String sanitizedReason = (reason != null && !reason.isBlank()) ? reason.trim() : "User cancellation request";

        // Transition RUNNING / QUEUED -> CANCEL_PENDING
        result.setStatus(SuiteExecutionStatus.CANCEL_PENDING);
        result.setCancellationReason(sanitizedReason);
        result.setCancellationRequestedAt(requestedAt);
        result.setCancelledByUserId(userId);

        // Signal active suite context
        ActiveSuiteContext activeCtx = activeSuiteContexts.get(executionId);
        if (activeCtx != null) {
            activeCtx.requestCancellation(sanitizedReason, userId);
            scheduleSuiteCancellationTimeoutWatchdog(projectId, suiteId, executionId, projectPath, activeCtx, result);
            for (String childExecId : activeCtx.getActiveChildExecutionIds()) {
                if (childExecId != null) {
                    try {
                        executionService.cancelExecution(projectId, childExecId, sanitizedReason);
                    } catch (Exception ex) {
                        log.warn("Failed to propagate cancellation to in-flight child execution {}: {}", childExecId, ex.getMessage());
                    }
                }
            }
            String singleChild = activeCtx.getCurrentChildExecutionId();
            if (singleChild != null && !activeCtx.getActiveChildExecutionIds().contains(singleChild)) {
                try {
                    executionService.cancelExecution(projectId, singleChild, sanitizedReason);
                } catch (Exception ex) {
                    log.warn("Failed to propagate cancellation to child execution {}: {}", singleChild, ex.getMessage());
                }
            }
        }

        // Update database status conditionally
        if (suiteExecutionJpaRepository != null) {
            try {
                suiteExecutionJpaRepository.transitionStatusConditionally(
                        executionId,
                        java.util.List.of(SuiteExecutionStatus.RUNNING, SuiteExecutionStatus.QUEUED),
                        SuiteExecutionStatus.CANCEL_PENDING,
                        requestedAt,
                        sanitizedReason
                );
            } catch (Exception ex) {
                log.warn("Database status transition for suite execution {} failed: {}", executionId, ex.getMessage());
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
                            "suiteExecutionId", executionId,
                            "suiteId", result.getSuiteId() != null ? result.getSuiteId() : "",
                            "reason", sanitizedReason
                    )
            );
        }

        historyService.recordExecutionState(result);
        log.info("Suite execution {} transitioned to CANCEL_PENDING (requested by user {})", executionId, email);

        return SuiteExecutionResponse.fromDomain(result);
    }

    private void scheduleSuiteCancellationTimeoutWatchdog(String projectId, String suiteId, String executionId, Path projectPath, ActiveSuiteContext activeContext, SuiteExecutionResult result) {
        suiteCleanupWatchdogExecutor.schedule(LoggingContext.wrap(() -> {
            try {
                LoggingContext.setProjectId(projectId);
                LoggingContext.setSuiteId(suiteId);
                LoggingContext.setExecutionId(executionId);
                if (activeContext != null && !activeContext.isCompleted()) {
                    log.warn("Cancellation cleanup for suite execution {} exceeded timeout ({}ms). Enforcing UNCONFIRMED_TIMEOUT.",
                            executionId, cleanupTimeoutMs);
                    if (result.getStatus() == SuiteExecutionStatus.CANCEL_PENDING) {
                        result.setStatus(SuiteExecutionStatus.ERROR);
                        result.setCleanupStatus("UNCONFIRMED_TIMEOUT");
                        result.setFailureSummary("Suite cancellation cleanup timed out: worker failed to complete teardown within timeout threshold");
                        result.setEndTime(Instant.now());
                        if (result.getStartTime() != null) {
                            result.setDurationMs(Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
                        }
                        historyService.recordExecutionState(result);
                        try {
                            historyService.saveExecutionReport(projectPath, result);
                        } catch (Exception ex) {
                            log.warn("Failed to persist suite execution report on cleanup timeout: {}", ex.getMessage());
                        }
                        if (suiteExecutionJpaRepository != null) {
                            try {
                                suiteExecutionJpaRepository.finalizeCancellation(
                                        executionId,
                                        SuiteExecutionStatus.CANCEL_PENDING,
                                        SuiteExecutionStatus.ERROR,
                                        "UNCONFIRMED_TIMEOUT",
                                        result.getEndTime(),
                                        result.getDurationMs()
                                );
                            } catch (Exception ex) {
                                log.warn("Failed to update database for suite execution {} timeout: {}", executionId, ex.getMessage());
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                log.error("Error in suite cancellation cleanup watchdog for execution {}: {}", executionId, t.getMessage(), t);
            } finally {
                LoggingContext.clear();
            }
        }), cleanupTimeoutMs, TimeUnit.MILLISECONDS);
    }

    private void runSequentialSuite(Path projectPath,
                                   SuiteExecutionResult result,
                                   List<SuiteExecutionTask> tasks,
                                   StartSuiteExecutionRequest request,
                                   String lockKey) {
        runSequentialSuite(projectPath, result, tasks, request, lockKey, activeSuiteContexts.get(result.getSuiteExecutionId()));
    }

    /**
     * Executes test cases sequentially on the worker thread.
     */
    private void runSequentialSuite(Path projectPath,
                                   SuiteExecutionResult result,
                                   List<SuiteExecutionTask> tasks,
                                   StartSuiteExecutionRequest request,
                                   String lockKey,
                                   ActiveSuiteContext activeSuiteContext) {
        log.info("Starting sequential execution {} of suite '{}' ({} test cases, failure policy: {}, browser mode: {})",
                result.getSuiteExecutionId(), result.getSuiteName(), tasks.size(), result.getFailurePolicy(), result.getBrowserMode());

        int passed = 0;
        int failed = 0;
        int notRun = 0;
        boolean stoppedEarly = false;
        String stopReason = null;

        SharedBrowserSession sharedSession = null;
        try {
            if (result.getBrowserMode() == SuiteBrowserMode.SHARED_SESSION) {
                ExecutionRequest initReq = new ExecutionRequest();
                initReq.setBrowser(result.getBrowser());
                initReq.setHeadless(request.getHeadless());
                initReq.setSlowMoMs(request.getSlowMoMs());
                initReq.setTimeoutMs(request.getTimeoutMs());
                initReq.setScreenshotOnFailure(request.getScreenshotOnFailure());
                initReq.setScreenshotBeforeStep(request.getScreenshotBeforeStep());
                initReq.setScreenshotAfterStep(request.getScreenshotAfterStep());
                initReq.setFullPageScreenshot(request.getFullPageScreenshot());
                initReq.setTraceMode(request.getTraceMode());
                sharedSession = executionService.createSharedBrowserSession(initReq);
            }

            for (int i = 0; i < tasks.size(); i++) {
                SuiteExecutionTask task = tasks.get(i);
                TestCaseExecutionSummary summary = result.getTestCaseResults().get(i);

                if (heartbeatService != null && heartbeatService.isSuiteFenced(result.getSuiteExecutionId())) {
                    log.warn("Suite execution {} is fenced out. Halting remaining tasks.", result.getSuiteExecutionId());
                    stoppedEarly = true;
                }

                if (stoppedEarly || (activeSuiteContext != null && activeSuiteContext.isCancellationRequested())) {
                    summary.setStatus(TestCaseExecutionSummaryStatus.NOT_RUN);
                    notRun++;
                    continue;
                }

                // Update live progress
                result.setCurrentTestCaseIndex(i + 1);
                result.setCurrentTestCaseId(task.getTestCaseId());
                result.setCurrentTestCaseName(summary.getTestCaseName());
                summary.setStatus(TestCaseExecutionSummaryStatus.RUNNING);
                historyService.recordExecutionState(result);

                Instant tcStart = Instant.now();
                ExecutionRequest tcExecReq = new ExecutionRequest();
                tcExecReq.setBrowser(result.getBrowser());
                tcExecReq.setHeadless(request.getHeadless());
                tcExecReq.setSlowMoMs(request.getSlowMoMs());
                tcExecReq.setTimeoutMs(request.getTimeoutMs());
                tcExecReq.setScreenshotOnFailure(request.getScreenshotOnFailure());
                tcExecReq.setScreenshotBeforeStep(request.getScreenshotBeforeStep());
                tcExecReq.setScreenshotAfterStep(request.getScreenshotAfterStep());
                tcExecReq.setFullPageScreenshot(request.getFullPageScreenshot());
                tcExecReq.setTraceMode(request.getTraceMode());
                tcExecReq.setGitRevision(result.getGitCommitSha());
                tcExecReq.setSuiteExecutionId(result.getSuiteExecutionId());

                tcExecReq.setDataIterationIndex(task.getIterationIndex());
                tcExecReq.setTotalIterations(task.getTotalIterations());
                tcExecReq.setIterationDataSummary(task.getIterationDataSummary());
                tcExecReq.setDatasetPath(task.getDatasetPath());
                tcExecReq.setDatasetSha256(task.getDatasetSha256());
                tcExecReq.setIterationVariables(task.getIterationVariables());

                String childExecId = "exec-" + UUID.randomUUID().toString().substring(0, 12);
                summary.setExecutionId(childExecId);
                tcExecReq.setExecutionId(childExecId);
                if (activeSuiteContext != null) {
                    activeSuiteContext.setCurrentChildExecutionId(childExecId);
                }

                try {
                    LoggingContext.setProjectId(result.getProjectId());
                    LoggingContext.setSuiteId(result.getSuiteExecutionId());
                    LoggingContext.setTestCaseId(task.getTestCaseId());
                    LoggingContext.setExecutionId(childExecId);

                    // Execute test case synchronously on this worker thread (shared session or isolated)
                    ExecutionResponse tcResponse = (sharedSession != null)
                            ? executionService.executeWithSession(result.getProjectId(), task.getTestCaseId(), tcExecReq, sharedSession)
                            : executionService.startExecution(result.getProjectId(), task.getTestCaseId(), tcExecReq, true);

                    summary.setExecutionId(tcResponse.getExecutionId());
                    summary.setDurationMs(tcResponse.getDurationMs());
                    summary.setTraceArtifact(tcResponse.getTraceArtifact());

                    if (tcResponse.getStatus() == ExecutionStatus.CANCELLED) {
                        summary.setStatus(TestCaseExecutionSummaryStatus.CANCELLED);
                        summary.setErrorMessage(tcResponse.getCancellationReason());
                        log.info("Suite {} - Test case {}/{} '{}' CANCELLED",
                                result.getSuiteExecutionId(), (i + 1), tasks.size(), summary.getTestCaseName());
                    } else if (tcResponse.getStatus() == ExecutionStatus.PASSED) {
                        summary.setStatus(TestCaseExecutionSummaryStatus.PASSED);
                        passed++;
                        log.info("Suite {} - Test case {}/{} '{}' PASSED",
                                result.getSuiteExecutionId(), (i + 1), tasks.size(), summary.getTestCaseName());
                    } else {
                        summary.setStatus(tcResponse.getStatus() == ExecutionStatus.ERROR
                                ? TestCaseExecutionSummaryStatus.ERROR
                                : TestCaseExecutionSummaryStatus.FAILED);
                        summary.setErrorMessage(tcResponse.getErrorMessage());
                        failed++;
                        log.warn("Suite {} - Test case {}/{} '{}' {} (Error: {})",
                                result.getSuiteExecutionId(), (i + 1), tasks.size(), summary.getTestCaseName(),
                                summary.getStatus(), tcResponse.getErrorMessage());

                        if (result.getFailurePolicy() == FailurePolicy.STOP_ON_FAILURE) {
                            stoppedEarly = true;
                            stopReason = String.format("Execution stopped at test case #%d ('%s') due to STOP_ON_FAILURE policy: %s",
                                    (i + 1), summary.getTestCaseName(), tcResponse.getErrorMessage());
                            log.info("Suite {} - STOP_ON_FAILURE triggered; remaining {} test cases will be NOT_RUN",
                                    result.getSuiteExecutionId(), (tasks.size() - (i + 1)));
                        }
                    }
                } catch (Exception ex) {
                    summary.setStatus(TestCaseExecutionSummaryStatus.ERROR);
                    summary.setDurationMs(Duration.between(tcStart, Instant.now()).toMillis());
                    summary.setErrorMessage("Execution failed to dispatch or start: " + ex.getMessage());
                    failed++;
                    log.error("Suite {} - Exception during test case {}: {}",
                            result.getSuiteExecutionId(), summary.getTestCaseName(), ex.getMessage(), ex);

                    if (result.getFailurePolicy() == FailurePolicy.STOP_ON_FAILURE) {
                        stoppedEarly = true;
                        stopReason = String.format("Execution stopped at test case #%d ('%s') due to STOP_ON_FAILURE policy: %s",
                                (i + 1), summary.getTestCaseName(), ex.getMessage());
                    }
                } finally {
                    if (activeSuiteContext != null) {
                        activeSuiteContext.setCurrentChildExecutionId(null);
                    }
                    LoggingContext.setExecutionId(result.getSuiteExecutionId());
                    LoggingContext.setTestCaseId(null);
                }

                // Update running counts
                result.setPassedCount(passed);
                result.setFailedCount(failed);
                result.setNotRunCount(notRun);
                historyService.recordExecutionState(result);
            }
        } finally {
            boolean cleanupSuccess = true;
            if (sharedSession != null) {
                try {
                    if (sharedSession.getContext() != null) {
                        try {
                            sharedSession.getContext().tracing().stop();
                        } catch (Exception ignored) {}
                    }
                    sharedSession.close();
                } catch (Exception ex) {
                    cleanupSuccess = false;
                    log.error("Error closing shared browser session for suite {}: {}", result.getSuiteExecutionId(), ex.getMessage());
                }
            }

            // Finalize suite execution using Precedence: ERROR > CANCELLED > FAILED > PASSED
            result.setEndTime(Instant.now());
            result.setDurationMs(Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
            result.setPassedCount(passed);
            result.setFailedCount(failed);
            result.setNotRunCount(notRun);
            result.setCurrentTestCaseIndex(0);
            result.setCurrentTestCaseId(null);
            result.setCurrentTestCaseName(null);

            boolean hasErrorChild = false;
            boolean hasCancelledChild = false;
            for (TestCaseExecutionSummary s : result.getTestCaseResults()) {
                if (s.getStatus() == TestCaseExecutionSummaryStatus.ERROR) {
                    hasErrorChild = true;
                } else if (s.getStatus() == TestCaseExecutionSummaryStatus.CANCELLED) {
                    hasCancelledChild = true;
                }
            }

            if (hasErrorChild || !cleanupSuccess) {
                result.setStatus(SuiteExecutionStatus.ERROR);
                result.setCleanupStatus("UNCONFIRMED_TIMEOUT");
                result.setFailureSummary("Suite execution encountered error or unconfirmed cleanup timeout");
                log.info("Suite execution {} finalized with ERROR (unconfirmed cleanup or error child)", result.getSuiteExecutionId());
            } else if ((activeSuiteContext != null && activeSuiteContext.isCancellationRequested()) || hasCancelledChild) {
                result.setStatus(SuiteExecutionStatus.CANCELLED);
                result.setCleanupStatus("CLEAN_EXIT");
                if (activeSuiteContext != null) {
                    result.setCancellationReason(activeSuiteContext.getCancellationReason());
                    result.setCancellationRequestedAt(activeSuiteContext.getCancellationRequestedAt());
                    result.setCancelledByUserId(activeSuiteContext.getCancelledByUserId());
                }
                log.info("Suite execution {} finalized with CANCELLED (CLEAN_EXIT)", result.getSuiteExecutionId());
            } else if (failed > 0) {
                result.setStatus(SuiteExecutionStatus.FAILED);
                result.setCleanupStatus("CLEAN_EXIT");
                result.setFailureSummary(stoppedEarly && stopReason != null
                        ? stopReason
                        : String.format("%d of %d test cases failed.", failed, tasks.size()));
                result.setStopReason(stopReason);
            } else {
                result.setStatus(SuiteExecutionStatus.PASSED);
                result.setCleanupStatus("CLEAN_EXIT");
            }

            log.info("Completed suite execution {} - Status: {}, Passed: {}, Failed: {}, NotRun: {}, Duration: {}ms",
                    result.getSuiteExecutionId(), result.getStatus(), passed, failed, notRun, result.getDurationMs());

            // Atomically persist report to disk
            historyService.saveExecutionReport(projectPath, result);

            // Database status finalization for cancellation
            if (suiteExecutionJpaRepository != null && activeSuiteContext != null && activeSuiteContext.isCancellationRequested()) {
                try {
                    suiteExecutionJpaRepository.finalizeCancellation(
                            result.getSuiteExecutionId(),
                            SuiteExecutionStatus.CANCEL_PENDING,
                            result.getStatus(),
                            result.getCleanupStatus(),
                            result.getEndTime(),
                            result.getDurationMs()
                    );
                } catch (Exception ex) {
                    log.warn("Database status finalization for suite execution {} failed: {}", result.getSuiteExecutionId(), ex.getMessage());
                }
            }
        }
    }

    /**
     * Executes test cases concurrently using multiple worker threads.
     * Enforces suite-level throttling (parallelWorkers), project-level limits (max 8), and global capacity (max 16).
     * Maintains thread-confined Playwright browser isolation per worker.
     */
    private void runParallelSuite(Path projectPath,
                                  SuiteExecutionResult result,
                                  List<SuiteExecutionTask> tasks,
                                  StartSuiteExecutionRequest request,
                                  String lockKey,
                                  ActiveSuiteContext activeSuiteContext,
                                  int parallelWorkers) {
        log.info("Starting parallel execution {} of suite '{}' ({} test cases, {} parallel workers, failure policy: {})",
                result.getSuiteExecutionId(), result.getSuiteName(), tasks.size(), parallelWorkers, result.getFailurePolicy());

        java.util.concurrent.atomic.AtomicInteger passed = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger failed = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger notRun = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicBoolean stoppedEarly = new java.util.concurrent.atomic.AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicReference<String> stopReason = new java.util.concurrent.atomic.AtomicReference<>(null);

        java.util.concurrent.Semaphore suiteThrottle = new java.util.concurrent.Semaphore(parallelWorkers);
        java.util.concurrent.CountDownLatch completionLatch = new java.util.concurrent.CountDownLatch(tasks.size());

        try {
            for (int i = 0; i < tasks.size(); i++) {
                final int index = i;
                final SuiteExecutionTask task = tasks.get(index);
                final TestCaseExecutionSummary summary = result.getTestCaseResults().get(index);

                if (heartbeatService != null && heartbeatService.isSuiteFenced(result.getSuiteExecutionId())) {
                    log.warn("Suite execution {} is fenced out. Halting parallel scheduling.", result.getSuiteExecutionId());
                    stoppedEarly.set(true);
                }

                if (stoppedEarly.get() || (activeSuiteContext != null && activeSuiteContext.isCancellationRequested())) {
                    summary.setStatus(TestCaseExecutionSummaryStatus.NOT_RUN);
                    notRun.incrementAndGet();
                    completionLatch.countDown();
                    continue;
                }

                // Acquire suite throttle permit before dispatching to limit active tasks within this suite
                try {
                    suiteThrottle.acquire();
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    summary.setStatus(TestCaseExecutionSummaryStatus.NOT_RUN);
                    notRun.incrementAndGet();
                    completionLatch.countDown();
                    stoppedEarly.set(true);
                    continue;
                }

                if (heartbeatService != null && heartbeatService.isSuiteFenced(result.getSuiteExecutionId())) {
                    log.warn("Suite execution {} is fenced out. Halting parallel scheduling.", result.getSuiteExecutionId());
                    stoppedEarly.set(true);
                }

                if (stoppedEarly.get() || (activeSuiteContext != null && activeSuiteContext.isCancellationRequested())) {
                    summary.setStatus(TestCaseExecutionSummaryStatus.NOT_RUN);
                    notRun.incrementAndGet();
                    suiteThrottle.release();
                    completionLatch.countDown();
                    continue;
                }

                final org.springframework.security.core.context.SecurityContext suiteSecurityContext =
                        org.springframework.security.core.context.SecurityContextHolder.getContext();

                concurrencyGatekeeper.getExecutor().submit(LoggingContext.wrap(() -> {
                    if (suiteSecurityContext != null && suiteSecurityContext.getAuthentication() != null) {
                        org.springframework.security.core.context.SecurityContextHolder.setContext(suiteSecurityContext);
                    }
                    com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper.WorkerPermit permit = null;
                    ExecutionResponse tcResponse = null;
                    String childExecId = "exec-" + UUID.randomUUID().toString().substring(0, 12);
                    try {
                        LoggingContext.setProjectId(result.getProjectId());
                        LoggingContext.setSuiteId(result.getSuiteExecutionId());
                        LoggingContext.setTestCaseId(task.getTestCaseId());
                        LoggingContext.setExecutionId(childExecId);

                        // 1. Acquire gatekeeper permit (enforces project <= 8 and global <= 16 limits)
                        permit = concurrencyGatekeeper.acquirePermit(result.getProjectId(), 30, TimeUnit.SECONDS);

                        if (heartbeatService != null && heartbeatService.isSuiteFenced(result.getSuiteExecutionId())) {
                    log.warn("Suite execution {} is fenced out. Halting parallel scheduling.", result.getSuiteExecutionId());
                    stoppedEarly.set(true);
                }

                if (stoppedEarly.get() || (activeSuiteContext != null && activeSuiteContext.isCancellationRequested())) {
                            summary.setStatus(TestCaseExecutionSummaryStatus.NOT_RUN);
                            notRun.incrementAndGet();
                            return;
                        }

                        // 2. Mark running and register in active context
                        summary.setStatus(TestCaseExecutionSummaryStatus.RUNNING);
                        summary.setExecutionId(childExecId);
                        if (activeSuiteContext != null) {
                            activeSuiteContext.addChildExecutionId(childExecId);
                        }
                        result.setCurrentTestCaseName("Parallel Execution (" + parallelWorkers + " workers)");
                        historyService.recordExecutionState(result);

                        Instant tcStart = Instant.now();
                        ExecutionRequest tcExecReq = new ExecutionRequest();
                        tcExecReq.setBrowser(result.getBrowser());
                        tcExecReq.setHeadless(request.getHeadless());
                        tcExecReq.setSlowMoMs(request.getSlowMoMs());
                        tcExecReq.setTimeoutMs(request.getTimeoutMs());
                        tcExecReq.setScreenshotOnFailure(request.getScreenshotOnFailure());
                        tcExecReq.setScreenshotBeforeStep(request.getScreenshotBeforeStep());
                        tcExecReq.setScreenshotAfterStep(request.getScreenshotAfterStep());
                        tcExecReq.setFullPageScreenshot(request.getFullPageScreenshot());
                        tcExecReq.setTraceMode(request.getTraceMode());
                        tcExecReq.setGitRevision(result.getGitCommitSha());
                        tcExecReq.setSuiteExecutionId(result.getSuiteExecutionId());
                        tcExecReq.setExecutionId(childExecId);

                        tcExecReq.setDataIterationIndex(task.getIterationIndex());
                        tcExecReq.setTotalIterations(task.getTotalIterations());
                        tcExecReq.setIterationDataSummary(task.getIterationDataSummary());
                        tcExecReq.setDatasetPath(task.getDatasetPath());
                        tcExecReq.setDatasetSha256(task.getDatasetSha256());
                        tcExecReq.setIterationVariables(task.getIterationVariables());

                        // 3. Execute test case synchronously on this thread with isolated Playwright session
                        tcResponse = executionService.startExecution(
                                result.getProjectId(),
                                task.getTestCaseId(),
                                tcExecReq,
                                true
                        );

                        summary.setExecutionId(tcResponse.getExecutionId());
                        summary.setDurationMs(tcResponse.getDurationMs());
                        summary.setTraceArtifact(tcResponse.getTraceArtifact());

                        if (tcResponse.getStatus() == ExecutionStatus.CANCELLED) {
                            summary.setStatus(TestCaseExecutionSummaryStatus.CANCELLED);
                            summary.setErrorMessage(tcResponse.getCancellationReason());
                            log.info("Suite {} - Parallel worker test case {}/{} '{}' CANCELLED",
                                    result.getSuiteExecutionId(), (index + 1), tasks.size(), summary.getTestCaseName());
                        } else if (tcResponse.getStatus() == ExecutionStatus.PASSED) {
                            summary.setStatus(TestCaseExecutionSummaryStatus.PASSED);
                            passed.incrementAndGet();
                            log.info("Suite {} - Parallel worker test case {}/{} '{}' PASSED",
                                    result.getSuiteExecutionId(), (index + 1), tasks.size(), summary.getTestCaseName());
                        } else {
                            summary.setStatus(tcResponse.getStatus() == ExecutionStatus.ERROR
                                    ? TestCaseExecutionSummaryStatus.ERROR
                                    : TestCaseExecutionSummaryStatus.FAILED);
                            summary.setErrorMessage(tcResponse.getErrorMessage());
                            failed.incrementAndGet();
                            log.warn("Suite {} - Parallel worker test case {}/{} '{}' {} (Error: {})",
                                    result.getSuiteExecutionId(), (index + 1), tasks.size(), summary.getTestCaseName(),
                                    summary.getStatus(), tcResponse.getErrorMessage());

                            if (result.getFailurePolicy() == FailurePolicy.STOP_ON_FAILURE) {
                                stoppedEarly.set(true);
                                String reason = String.format("Execution stopped at test case #%d ('%s') due to STOP_ON_FAILURE policy: %s",
                                        (index + 1), summary.getTestCaseName(), tcResponse.getErrorMessage());
                                stopReason.compareAndSet(null, reason);
                                log.info("Suite {} - STOP_ON_FAILURE triggered; remaining unstarted test cases will be NOT_RUN",
                                        result.getSuiteExecutionId());
                            }
                        }
                    } catch (Exception ex) {
                        summary.setStatus(TestCaseExecutionSummaryStatus.ERROR);
                        summary.setErrorMessage("Execution failed to dispatch or start: " + ex.getMessage());
                        failed.incrementAndGet();
                        log.error("Suite {} - Exception in parallel worker for test case {}: {}",
                                result.getSuiteExecutionId(), summary.getTestCaseName(), ex.getMessage(), ex);

                        if (result.getFailurePolicy() == FailurePolicy.STOP_ON_FAILURE) {
                            stoppedEarly.set(true);
                            String reason = String.format("Execution stopped at test case #%d ('%s') due to STOP_ON_FAILURE policy: %s",
                                    (index + 1), summary.getTestCaseName(), ex.getMessage());
                            stopReason.compareAndSet(null, reason);
                        }
                    } finally {
                        if (activeSuiteContext != null) {
                            activeSuiteContext.removeChildExecutionId(childExecId);
                        }
                        if (permit != null) {
                            try {
                                if (tcResponse != null && "UNCONFIRMED_TIMEOUT".equals(tcResponse.getCleanupStatus())) {
                                    permit.quarantine(Thread.currentThread());
                                } else {
                                    permit.close();
                                }
                            } catch (Exception e) {
                                log.warn("Error closing worker permit: {}", e.getMessage());
                            }
                        }
                        suiteThrottle.release();
                        completionLatch.countDown();

                        result.setPassedCount(passed.get());
                        result.setFailedCount(failed.get());
                        result.setNotRunCount(notRun.get());
                        historyService.recordExecutionState(result);
                        org.springframework.security.core.context.SecurityContextHolder.clearContext();
                        LoggingContext.clear();
                    }
                }));
            }

            try {
                completionLatch.await();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                log.warn("Suite execution thread interrupted waiting for parallel children: {}", result.getSuiteExecutionId());
            }
        } finally {
            // Finalize suite execution using Precedence: ERROR > CANCELLED > FAILED > PASSED
            result.setEndTime(Instant.now());
            result.setDurationMs(Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
            result.setPassedCount(passed.get());
            result.setFailedCount(failed.get());
            result.setNotRunCount(notRun.get());
            result.setCurrentTestCaseIndex(0);
            result.setCurrentTestCaseId(null);
            result.setCurrentTestCaseName(null);

            boolean hasErrorChild = false;
            boolean hasCancelledChild = false;
            for (TestCaseExecutionSummary s : result.getTestCaseResults()) {
                if (s.getStatus() == TestCaseExecutionSummaryStatus.ERROR) {
                    hasErrorChild = true;
                } else if (s.getStatus() == TestCaseExecutionSummaryStatus.CANCELLED) {
                    hasCancelledChild = true;
                }
            }

            if (hasErrorChild) {
                result.setStatus(SuiteExecutionStatus.ERROR);
                result.setCleanupStatus("CLEAN_EXIT");
                result.setFailureSummary("Suite execution encountered error in one or more test cases");
                log.info("Suite execution {} finalized with ERROR (error child present)", result.getSuiteExecutionId());
            } else if ((activeSuiteContext != null && activeSuiteContext.isCancellationRequested()) || hasCancelledChild) {
                result.setStatus(SuiteExecutionStatus.CANCELLED);
                result.setCleanupStatus("CLEAN_EXIT");
                if (activeSuiteContext != null) {
                    result.setCancellationReason(activeSuiteContext.getCancellationReason());
                    result.setCancellationRequestedAt(activeSuiteContext.getCancellationRequestedAt());
                    result.setCancelledByUserId(activeSuiteContext.getCancelledByUserId());
                }
                log.info("Suite execution {} finalized with CANCELLED (CLEAN_EXIT)", result.getSuiteExecutionId());
            } else if (failed.get() > 0) {
                result.setStatus(SuiteExecutionStatus.FAILED);
                result.setCleanupStatus("CLEAN_EXIT");
                result.setFailureSummary(stoppedEarly.get() && stopReason.get() != null
                        ? stopReason.get()
                        : String.format("%d of %d test cases failed.", failed.get(), tasks.size()));
                result.setStopReason(stopReason.get());
            } else {
                result.setStatus(SuiteExecutionStatus.PASSED);
                result.setCleanupStatus("CLEAN_EXIT");
            }

            log.info("Completed parallel suite execution {} - Status: {}, Passed: {}, Failed: {}, NotRun: {}, Duration: {}ms",
                    result.getSuiteExecutionId(), result.getStatus(), passed.get(), failed.get(), notRun.get(), result.getDurationMs());

            // Atomically persist report to disk
            historyService.saveExecutionReport(projectPath, result);

            // Database status finalization for cancellation
            if (suiteExecutionJpaRepository != null && activeSuiteContext != null && activeSuiteContext.isCancellationRequested()) {
                try {
                    suiteExecutionJpaRepository.finalizeCancellation(
                            result.getSuiteExecutionId(),
                            SuiteExecutionStatus.CANCEL_PENDING,
                            result.getStatus(),
                            result.getCleanupStatus(),
                            result.getEndTime(),
                            result.getDurationMs()
                    );
                } catch (Exception ex) {
                    log.warn("Database status finalization for suite execution {} failed: {}", result.getSuiteExecutionId(), ex.getMessage());
                }
            }
        }
    }

    /**
     * Retrieves an execution result by ID within a project.
     */
    public SuiteExecutionResponse getExecution(String projectId, String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Path.of(project.getPath());

        SuiteExecutionResult result = historyService.getExecution(projectPath, projectId, executionId);
        return SuiteExecutionResponse.fromDomain(result);
    }

    /**
     * Lists suite executions for a given project, optionally filtered by suite ID.
     */
    public List<SuiteExecutionResponse> listExecutions(String projectId, String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Path.of(project.getPath());

        return historyService.listExecutions(projectPath, projectId, suiteId).stream()
                .map(SuiteExecutionResponse::fromDomain)
                .collect(Collectors.toList());
    }

    /**
     * Retrieves an exported suite report file (JSON or HTML) as a Spring Resource.
     */
    public org.springframework.core.io.Resource getSuiteReportResource(String projectId, String executionId, String extension) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Path.of(project.getPath());

        Path reportPath = historyService.resolveExecutionReportPath(projectPath, executionId, extension);
        SuiteExecutionResult result = historyService.getExecution(projectPath, projectId, executionId);
        if ("html".equals(extension)) {
            String html = historyService.getReportExporter().exportSuiteToHtml(result);
            try {
                if (reportPath.getParent() != null) {
                    java.nio.file.Files.createDirectories(reportPath.getParent());
                }
                java.nio.file.Files.writeString(reportPath, html, java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.IOException e) {
                log.error("Failed to generate suite html report: {}", e.getMessage());
            }
        } else if ("json".equals(extension) && !java.nio.file.Files.exists(reportPath)) {
            String json = historyService.getReportExporter().exportSuiteToJson(result);
            try {
                if (reportPath.getParent() != null) {
                    java.nio.file.Files.createDirectories(reportPath.getParent());
                }
                java.nio.file.Files.writeString(reportPath, json, java.nio.charset.StandardCharsets.UTF_8);
            } catch (java.io.IOException e) {
                log.error("Failed to generate suite json report: {}", e.getMessage());
            }
        }

        if (!java.nio.file.Files.exists(reportPath)) {
            throw new com.openautomate.exception.SuiteExecutionNotFoundException(projectId, executionId);
        }
        return new org.springframework.core.io.FileSystemResource(reportPath);
    }

    @PreDestroy
    public void shutdown() {
        log.info("Shutting down SuiteExecutionService thread pools...");
        suiteExecutor.shutdownNow();
        suiteCleanupWatchdogExecutor.shutdownNow();
        try {
            suiteCleanupWatchdogExecutor.awaitTermination(1, TimeUnit.SECONDS);
            suiteExecutor.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
