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

    private final ExecutorService suiteExecutor = Executors.newCachedThreadPool();

    // Track active runs to prevent concurrent execution of the same suite: projectId:suiteId -> suiteExecutionId
    private final ConcurrentHashMap<String, String> activeSuiteExecutions = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public SuiteExecutionService(ProjectRegistryService projectRegistryService,
                                 TestSuiteService testSuiteService,
                                 TestCaseFilesystemService testCaseFilesystemService,
                                 ExecutionService executionService,
                                 SuiteExecutionHistoryService historyService,
                                 com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                                 com.openautomate.service.git.GitRevisionDefinitionResolver gitRevisionDefinitionResolver,
                                 com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.projectRegistryService = java.util.Objects.requireNonNull(projectRegistryService, "ProjectRegistryService must not be null");
        this.testSuiteService = java.util.Objects.requireNonNull(testSuiteService, "TestSuiteService must not be null");
        this.testCaseFilesystemService = java.util.Objects.requireNonNull(testCaseFilesystemService, "TestCaseFilesystemService must not be null");
        this.executionService = java.util.Objects.requireNonNull(executionService, "ExecutionService must not be null");
        this.historyService = java.util.Objects.requireNonNull(historyService, "SuiteExecutionHistoryService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.gitRevisionDefinitionResolver = gitRevisionDefinitionResolver;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
    }

    public SuiteExecutionService(ProjectRegistryService projectRegistryService,
                                 TestSuiteService testSuiteService,
                                 TestCaseFilesystemService testCaseFilesystemService,
                                 ExecutionService executionService,
                                 SuiteExecutionHistoryService historyService,
                                 com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(projectRegistryService, testSuiteService, testCaseFilesystemService, executionService, historyService, null, null, securityService);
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
                    if (status.getConflictingFiles() != null && !status.getConflictingFiles().isEmpty()) {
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

        SuiteExecutionResult result = new SuiteExecutionResult(
                executionId,
                projectId,
                suiteId,
                suite.getName(),
                suite.getFailurePolicy(),
                effectiveBrowserMode
        );
        result.setGitCommitSha(commitSha);
        result.setTotalTestCases(snapshotLinks.size());
        result.setStartTime(Instant.now());
        result.setStatus(SuiteExecutionStatus.RUNNING);

        // Pre-populate testCaseResults with QUEUED status from immutable revision or filesystem
        List<TestCaseExecutionSummary> summaries = new ArrayList<>();
        int order = 1;
        for (TestSuiteTestCaseLink link : snapshotLinks) {
            String tcName = link.getTestCaseId();
            if (commitSha != null && gitRevisionDefinitionResolver != null) {
                try {
                    TestCase tcAtRev = gitRevisionDefinitionResolver.readTestCaseAtRevision(projectPath, commitSha, link.getTestCaseId());
                    if (tcAtRev != null && tcAtRev.getName() != null) {
                        tcName = tcAtRev.getName();
                    }
                } catch (Exception ex) {
                    log.warn("Could not read test case {} from revision {}: {}", link.getTestCaseId(), commitSha, ex.getMessage());
                }
            } else {
                Optional<TestCase> tcOpt = testCaseFilesystemService.readTestCase(projectPath, link.getTestCaseId());
                if (tcOpt.isPresent() && tcOpt.get().getName() != null) {
                    tcName = tcOpt.get().getName();
                }
            }
            summaries.add(new TestCaseExecutionSummary(order++, link.getTestCaseId(), tcName));
        }
        result.setTestCaseResults(summaries);

        // Record initial state in memory
        historyService.recordExecutionState(result);

        // Asynchronously execute sequentially on worker thread
        StartSuiteExecutionRequest execReq = request != null ? request : new StartSuiteExecutionRequest();
        result.setScreenshotOnFailure(execReq.getScreenshotOnFailure());
        result.setScreenshotBeforeStep(execReq.getScreenshotBeforeStep());
        result.setScreenshotAfterStep(execReq.getScreenshotAfterStep());
        result.setFullPageScreenshot(execReq.getFullPageScreenshot());
        result.setTraceMode(execReq.getTraceMode());

        suiteExecutor.submit(() -> {
            try {
                runSequentialSuite(projectPath, result, snapshotLinks, execReq, lockKey);
            } catch (Throwable t) {
                log.error("Unexpected error in suite execution {}: {}", executionId, t.getMessage(), t);
                result.setStatus(SuiteExecutionStatus.FAILED);
                result.setEndTime(Instant.now());
                result.setFailureSummary("Internal execution error: " + t.getMessage());
                historyService.saveExecutionReport(projectPath, result);
            } finally {
                activeSuiteExecutions.remove(lockKey);
            }
        });

        return SuiteExecutionResponse.fromDomain(result);
    }

    /**
     * Executes test cases sequentially on the worker thread.
     */
    private void runSequentialSuite(Path projectPath,
                                   SuiteExecutionResult result,
                                   List<TestSuiteTestCaseLink> links,
                                   StartSuiteExecutionRequest request,
                                   String lockKey) {
        log.info("Starting sequential execution {} of suite '{}' ({} test cases, failure policy: {}, browser mode: {})",
                result.getSuiteExecutionId(), result.getSuiteName(), links.size(), result.getFailurePolicy(), result.getBrowserMode());

        int passed = 0;
        int failed = 0;
        int notRun = 0;
        boolean stoppedEarly = false;
        String stopReason = null;

        SharedBrowserSession sharedSession = null;
        try {
            if (result.getBrowserMode() == SuiteBrowserMode.SHARED_SESSION) {
                ExecutionRequest initReq = new ExecutionRequest();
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

            for (int i = 0; i < links.size(); i++) {
                TestSuiteTestCaseLink link = links.get(i);
                TestCaseExecutionSummary summary = result.getTestCaseResults().get(i);

                if (stoppedEarly) {
                    summary.setStatus(TestCaseExecutionSummaryStatus.NOT_RUN);
                    notRun++;
                    continue;
                }

                // Update live progress
                result.setCurrentTestCaseIndex(i + 1);
                result.setCurrentTestCaseId(link.getTestCaseId());
                result.setCurrentTestCaseName(summary.getTestCaseName());
                summary.setStatus(TestCaseExecutionSummaryStatus.RUNNING);
                historyService.recordExecutionState(result);

                Instant tcStart = Instant.now();
                ExecutionRequest tcExecReq = new ExecutionRequest();
                tcExecReq.setHeadless(request.getHeadless());
                tcExecReq.setSlowMoMs(request.getSlowMoMs());
                tcExecReq.setTimeoutMs(request.getTimeoutMs());
                tcExecReq.setScreenshotOnFailure(request.getScreenshotOnFailure());
                tcExecReq.setScreenshotBeforeStep(request.getScreenshotBeforeStep());
                tcExecReq.setScreenshotAfterStep(request.getScreenshotAfterStep());
                tcExecReq.setFullPageScreenshot(request.getFullPageScreenshot());
                tcExecReq.setTraceMode(request.getTraceMode());
                tcExecReq.setGitRevision(result.getGitCommitSha());

                try {
                    // Execute test case synchronously on this worker thread (shared session or isolated)
                    ExecutionResponse tcResponse = (sharedSession != null)
                            ? executionService.executeWithSession(result.getProjectId(), link.getTestCaseId(), tcExecReq, sharedSession)
                            : executionService.startExecution(result.getProjectId(), link.getTestCaseId(), tcExecReq, true);

                summary.setExecutionId(tcResponse.getExecutionId());
                summary.setDurationMs(tcResponse.getDurationMs());
                summary.setTraceArtifact(tcResponse.getTraceArtifact());

                if (tcResponse.getStatus() == ExecutionStatus.PASSED) {
                    summary.setStatus(TestCaseExecutionSummaryStatus.PASSED);
                    passed++;
                    log.info("Suite {} - Test case {}/{} '{}' PASSED",
                            result.getSuiteExecutionId(), (i + 1), links.size(), summary.getTestCaseName());
                } else {
                    summary.setStatus(tcResponse.getStatus() == ExecutionStatus.ERROR
                            ? TestCaseExecutionSummaryStatus.ERROR
                            : TestCaseExecutionSummaryStatus.FAILED);
                    summary.setErrorMessage(tcResponse.getErrorMessage());
                    failed++;
                    log.warn("Suite {} - Test case {}/{} '{}' {} (Error: {})",
                            result.getSuiteExecutionId(), (i + 1), links.size(), summary.getTestCaseName(),
                            summary.getStatus(), tcResponse.getErrorMessage());

                    if (result.getFailurePolicy() == FailurePolicy.STOP_ON_FAILURE) {
                        stoppedEarly = true;
                        stopReason = String.format("Execution stopped at test case #%d ('%s') due to STOP_ON_FAILURE policy: %s",
                                (i + 1), summary.getTestCaseName(), tcResponse.getErrorMessage());
                        log.info("Suite {} - STOP_ON_FAILURE triggered; remaining {} test cases will be NOT_RUN",
                                result.getSuiteExecutionId(), (links.size() - (i + 1)));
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
            }

            // Update running counts
            result.setPassedCount(passed);
            result.setFailedCount(failed);
            result.setNotRunCount(notRun);
            historyService.recordExecutionState(result);
        }
    } finally {
        if (sharedSession != null) {
            try {
                if (sharedSession.getContext() != null) {
                    try {
                        sharedSession.getContext().tracing().stop();
                    } catch (Exception ignored) {}
                }
                sharedSession.close();
            } catch (Exception ex) {
                log.error("Error closing shared browser session for suite {}: {}", result.getSuiteExecutionId(), ex.getMessage());
            }
        }
        }

        // Finalize suite execution
        result.setEndTime(Instant.now());
        result.setDurationMs(Duration.between(result.getStartTime(), result.getEndTime()).toMillis());
        result.setPassedCount(passed);
        result.setFailedCount(failed);
        result.setNotRunCount(notRun);
        result.setCurrentTestCaseIndex(0);
        result.setCurrentTestCaseId(null);
        result.setCurrentTestCaseName(null);

        if (failed > 0) {
            result.setStatus(SuiteExecutionStatus.FAILED);
            result.setFailureSummary(stoppedEarly && stopReason != null
                    ? stopReason
                    : String.format("%d of %d test cases failed.", failed, links.size()));
            result.setStopReason(stopReason);
        } else {
            result.setStatus(SuiteExecutionStatus.PASSED);
        }

        log.info("Completed suite execution {} - Status: {}, Passed: {}, Failed: {}, NotRun: {}, Duration: {}ms",
                result.getSuiteExecutionId(), result.getStatus(), passed, failed, notRun, result.getDurationMs());

        // Atomically persist report to disk
        historyService.saveExecutionReport(projectPath, result);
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
        if (!java.nio.file.Files.exists(reportPath)) {
            SuiteExecutionResult result = historyService.getExecution(projectPath, projectId, executionId);
            if ("html".equals(extension)) {
                String html = historyService.getReportExporter().exportSuiteToHtml(result);
                try {
                    java.nio.file.Files.writeString(reportPath, html, java.nio.charset.StandardCharsets.UTF_8);
                } catch (java.io.IOException e) {
                    log.error("Failed to generate suite html report: {}", e.getMessage());
                }
            } else if ("json".equals(extension)) {
                String json = historyService.getReportExporter().exportSuiteToJson(result);
                try {
                    java.nio.file.Files.writeString(reportPath, json, java.nio.charset.StandardCharsets.UTF_8);
                } catch (java.io.IOException e) {
                    log.error("Failed to generate suite json report: {}", e.getMessage());
                }
            }
        }

        if (!java.nio.file.Files.exists(reportPath)) {
            throw new com.openautomate.exception.SuiteExecutionNotFoundException(projectId, executionId);
        }
        return new org.springframework.core.io.FileSystemResource(reportPath);
    }

    @PreDestroy
    public void shutdown() {
        log.info("Shutting down SuiteExecutionService thread pool...");
        suiteExecutor.shutdown();
    }
}
