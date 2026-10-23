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
import com.openautomate.exception.TestCaseValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.*;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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

    private final ExecutorService executorService = Executors.newCachedThreadPool();

    // In-memory execution history: executionId -> ExecutionResult
    private final ConcurrentHashMap<String, ExecutionResult> executionsById = new ConcurrentHashMap<>();
    // In-memory project execution deque: projectId -> Deque of ExecutionResults (newest first)
    private final ConcurrentHashMap<String, Deque<ExecutionResult>> projectExecutions = new ConcurrentHashMap<>();

    @Autowired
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
             new com.openautomate.service.storage.LocalFilesystemArtifactStorageService((com.openautomate.config.OpenAutomateProperties) null, projectRegistryService),
             new ExecutionReportFilesystemService(new com.openautomate.service.storage.LocalFilesystemArtifactStorageService((com.openautomate.config.OpenAutomateProperties) null, projectRegistryService), new ExecutionReportExporter()),
             null,
             null,
             securityService);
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

        String executionId = UUID.randomUUID().toString();
        ExecutionResult result = new ExecutionResult(executionId, projectId, testCaseId, testCase.getName());
        result.setGitCommitSha(target.commitSha);
        int totalSteps = testCase.getSteps() != null ? testCase.getSteps().size() : 0;
        result.setTotalSteps(totalSteps);
        result.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
        result.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
        result.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
        result.setFullPageScreenshot(execRequest.getFullPageScreenshot());
        result.setTraceMode(execRequest.getTraceMode());

        recordExecution(result);
        reportFilesystemService.recordExecutionState(result);

        if (sync) {
            runExecution(projectPath, result, testCase, execRequest, objectResolver);
            return ExecutionResponse.fromDomain(result);
        } else {
            executorService.submit(() -> runExecution(projectPath, result, testCase, execRequest, objectResolver));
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
        log.info("Creating shared browser session '{}' (headless={}, timeoutMs={}, traceMode={})",
                sessionId, execRequest.getHeadless(), execRequest.getTimeoutMs(), execRequest.getTraceMode());

        Playwright playwright = Playwright.create();
        try {
            BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                    .setHeadless(execRequest.getHeadless())
                    .setSlowMo(execRequest.getSlowMoMs());

            Browser browser = playwright.chromium().launch(launchOptions);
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

        String executionId = UUID.randomUUID().toString();
        ExecutionResult result = new ExecutionResult(executionId, projectId, testCaseId, testCase.getName());
        result.setGitCommitSha(target.commitSha);
        int totalSteps = testCase.getSteps() != null ? testCase.getSteps().size() : 0;
        result.setTotalSteps(totalSteps);
        result.setScreenshotOnFailure(execRequest.getScreenshotOnFailure());
        result.setScreenshotBeforeStep(execRequest.getScreenshotBeforeStep());
        result.setScreenshotAfterStep(execRequest.getScreenshotAfterStep());
        result.setFullPageScreenshot(execRequest.getFullPageScreenshot());
        result.setTraceMode(execRequest.getTraceMode());

        recordExecution(result);
        reportFilesystemService.recordExecutionState(result);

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

        try {
            runExecutionOnPage(projectPath, result, testCase, execRequest, sharedSession.getPage(), objectResolver);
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

            // Persist report and export HTML/JSON
            try {
                reportFilesystemService.saveExecutionReport(projectPath, result);
            } catch (Exception ex) {
                log.error("Failed to persist execution report for {}: {}", result.getExecutionId(), ex.getMessage(), ex);
            }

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

    private void runExecution(Path projectPath, ExecutionResult result, TestCase testCase, ExecutionRequest request, TestObjectResolver objectResolver) {
        log.info("Starting execution {} for test case '{}' ({}) in project {}",
                result.getExecutionId(), testCase.getName(), testCase.getId(), result.getProjectId());

        int timeoutMs = request.getTimeoutMs();
        Playwright playwright = null;
        Browser browser = null;
        BrowserContext context = null;
        Page page = null;
        boolean tracingStarted = false;

        try {
            playwright = Playwright.create();
            BrowserType.LaunchOptions launchOptions = new BrowserType.LaunchOptions()
                    .setHeadless(request.getHeadless())
                    .setSlowMo(request.getSlowMoMs());

            browser = playwright.chromium().launch(launchOptions);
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

            runExecutionOnPage(projectPath, result, testCase, request, page, objectResolver);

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

            // Guaranteed cleanup of Playwright resources
            if (page != null) {
                try { page.close(); } catch (Exception ignored) {}
            }
            if (context != null) {
                try { context.close(); } catch (Exception ignored) {}
            }
            if (browser != null) {
                try { browser.close(); } catch (Exception ignored) {}
            }
            if (playwright != null) {
                try { playwright.close(); } catch (Exception ignored) {}
            }

            // Persist report and export HTML/JSON
            try {
                reportFilesystemService.saveExecutionReport(projectPath, result);
            } catch (Exception ex) {
                log.error("Failed to persist execution report for {}: {}", result.getExecutionId(), ex.getMessage(), ex);
            }

            log.info("Completed execution {} for test case '{}': status={}, duration={}ms",
                    result.getExecutionId(), testCase.getName(), result.getStatus(), result.getDurationMs());
        }
    }

    private void runExecutionOnPage(Path projectPath, ExecutionResult result, TestCase testCase, ExecutionRequest request, Page page, TestObjectResolver objectResolver) {
        int timeoutMs = request.getTimeoutMs();
        List<TestStep> steps = testCase.getSteps() != null ? testCase.getSteps() : List.of();
        boolean hadFailure = false;

        for (int i = 0; i < steps.size(); i++) {
            TestStep step = steps.get(i);
            int stepIndex = i + 1;

            if (hadFailure) {
                StepExecutionResult skipped = new StepExecutionResult(step.getId(), stepIndex, step.getName(), step.getAction());
                skipped.setStatus(StepExecutionStatus.SKIPPED);
                skipped.setDurationMs(0);
                result.getStepResults().add(skipped);
                continue;
            }

            // Pre-step screenshot if requested
            if (request.getScreenshotBeforeStep()) {
                captureStepScreenshot(page, projectPath, result, stepIndex, ScreenshotPhase.BEFORE_STEP, request.getFullPageScreenshot());
            }

            StepExecutionResult stepResult = stepExecutor.executeStep(page, result.getProjectId(), step, stepIndex, timeoutMs, objectResolver);
            result.getStepResults().add(stepResult);

            if (stepResult.getStatus() == StepExecutionStatus.FAILED) {
                hadFailure = true;
                result.setStatus(ExecutionStatus.FAILED);
                result.setFailedStepIndex(stepIndex);
                result.setErrorMessage(String.format("Step %d ('%s') failed: %s",
                        stepIndex, step.getName(), stepResult.getErrorMessage()));
                result.setFailureDetails(stepResult.getFailureDetails());

                if (request.getScreenshotOnFailure()) {
                    captureStepScreenshot(page, projectPath, result, stepIndex, ScreenshotPhase.FAILURE, request.getFullPageScreenshot());
                }
            } else if (stepResult.getStatus() == StepExecutionStatus.ERROR) {
                hadFailure = true;
                result.setStatus(ExecutionStatus.ERROR);
                result.setFailedStepIndex(stepIndex);
                result.setErrorMessage(String.format("Step %d ('%s') encountered error: %s",
                        stepIndex, step.getName(), stepResult.getErrorMessage()));
                result.setFailureDetails(stepResult.getFailureDetails());

                if (request.getScreenshotOnFailure()) {
                    captureStepScreenshot(page, projectPath, result, stepIndex, ScreenshotPhase.FAILURE, request.getFullPageScreenshot());
                }
            } else {
                // Post-step screenshot if requested
                if (request.getScreenshotAfterStep()) {
                    captureStepScreenshot(page, projectPath, result, stepIndex, ScreenshotPhase.AFTER_STEP, request.getFullPageScreenshot());
                }
            }
        }

        if (!hadFailure) {
            result.setStatus(ExecutionStatus.PASSED);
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

    @PreDestroy
    public void shutdown() {
        executorService.shutdown();
    }
}
