package com.openautomate.controller;

import com.openautomate.dto.suite.*;
import com.openautomate.model.suite.SuiteValidationResult;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.List;

/**
 * REST controller for managing test suites and sequential suite executions
 * within OpenAutomate projects.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class TestSuiteController {

    private final TestSuiteService testSuiteService;
    private final SuiteExecutionService suiteExecutionService;
    private final ProjectRegistryService projectRegistryService;
    private final GitRepositoryService gitRepositoryService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private final com.openautomate.repository.SuiteExecutionJpaRepository suiteExecutionRepository;

    public TestSuiteController(TestSuiteService testSuiteService,
                               SuiteExecutionService suiteExecutionService,
                               ProjectRegistryService projectRegistryService,
                               GitRepositoryService gitRepositoryService,
                               com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(testSuiteService, suiteExecutionService, projectRegistryService, gitRepositoryService, securityService, null);
    }

    @Autowired
    public TestSuiteController(TestSuiteService testSuiteService,
                               SuiteExecutionService suiteExecutionService,
                               ProjectRegistryService projectRegistryService,
                               GitRepositoryService gitRepositoryService,
                               com.openautomate.service.auth.ProjectSecurityService securityService,
                               @Autowired(required = false) com.openautomate.repository.SuiteExecutionJpaRepository suiteExecutionRepository) {
        this.testSuiteService = java.util.Objects.requireNonNull(testSuiteService, "TestSuiteService must not be null");
        this.suiteExecutionService = java.util.Objects.requireNonNull(suiteExecutionService, "SuiteExecutionService must not be null");
        this.projectRegistryService = projectRegistryService;
        this.gitRepositoryService = gitRepositoryService;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
        this.suiteExecutionRepository = suiteExecutionRepository;
    }

    private void verifySuiteExecutionBelongsToProject(String projectId, String executionId) {
        if (suiteExecutionRepository != null) {
            suiteExecutionRepository.findById(executionId).ifPresent(entity -> {
                if (entity.getProject() != null && !entity.getProject().getId().equals(projectId)) {
                    securityService.verifyResourceBelongsToProject(entity.getProject().getId(), projectId, "SuiteExecution", executionId);
                }
            });
        }
    }

    private String resolveHeadSha(String projectId) {
        if (gitRepositoryService == null || projectRegistryService == null) return null;
        return projectRegistryService.findById(projectId)
                .map(p -> gitRepositoryService.getCurrentRevision(Path.of(p.getPath())))
                .orElse(null);
    }

    /**
     * Creates a new test suite inside a project.
     */
    @PostMapping("/suites")
    public ResponseEntity<TestSuiteResponse> createTestSuite(
            @PathVariable String projectId,
            @Valid @RequestBody CreateTestSuiteRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        TestSuiteResponse created = testSuiteService.createTestSuite(projectId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.status(HttpStatus.CREATED);
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(created);
    }

    /**
     * Lists all test suites belonging to a project.
     */
    @GetMapping("/suites")
    public ResponseEntity<List<TestSuiteResponse>> listTestSuites(
            @PathVariable String projectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_READ);
        List<TestSuiteResponse> suites = testSuiteService.listTestSuites(projectId);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(suites);
    }

    /**
     * Retrieves full details for a test suite.
     */
    @GetMapping("/suites/{suiteId}")
    public ResponseEntity<TestSuiteResponse> getTestSuite(
            @PathVariable String projectId,
            @PathVariable String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_READ);
        TestSuiteResponse suite = testSuiteService.getTestSuite(projectId, suiteId);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(suite);
    }

    /**
     * Updates an existing test suite.
     */
    @PutMapping("/suites/{suiteId}")
    public ResponseEntity<TestSuiteResponse> updateTestSuite(
            @PathVariable String projectId,
            @PathVariable String suiteId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @Valid @RequestBody UpdateTestSuiteRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        TestSuiteResponse updated = (ifMatch != null)
                ? testSuiteService.updateTestSuite(projectId, suiteId, request, ifMatch)
                : testSuiteService.updateTestSuite(projectId, suiteId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(updated);
    }

    /**
     * Deletes a test suite safely without deleting referenced test cases.
     */
    @DeleteMapping("/suites/{suiteId}")
    public ResponseEntity<Void> deleteTestSuite(
            @PathVariable String projectId,
            @PathVariable String suiteId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        if (ifMatch != null) {
            testSuiteService.deleteTestSuite(projectId, suiteId, ifMatch);
        } else {
            testSuiteService.deleteTestSuite(projectId, suiteId);
        }
        return ResponseEntity.noContent().build();
    }

    /**
     * Duplicates an existing test suite with a new unique ID and name.
     */
    @PostMapping("/suites/{suiteId}/duplicate")
    public ResponseEntity<TestSuiteResponse> duplicateTestSuite(
            @PathVariable String projectId,
            @PathVariable String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        TestSuiteResponse duplicated = testSuiteService.duplicateTestSuite(projectId, suiteId);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.status(HttpStatus.CREATED);
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(duplicated);
    }

    /**
     * Reorders test cases within a suite preserving explicitly ordered link IDs.
     */
    @PutMapping("/suites/{suiteId}/reorder")
    public ResponseEntity<TestSuiteResponse> reorderTestCases(
            @PathVariable String projectId,
            @PathVariable String suiteId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @Valid @RequestBody ReorderTestCasesRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        TestSuiteResponse reordered = (ifMatch != null)
                ? testSuiteService.reorderTestCases(projectId, suiteId, request, ifMatch)
                : testSuiteService.reorderTestCases(projectId, suiteId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(reordered);
    }

    /**
     * Validates a suite structurally, ensuring all referenced test cases and objects exist
     * and that test steps are valid.
     */
    @PostMapping("/suites/{suiteId}/validate")
    public ResponseEntity<SuiteValidationResult> validateSuite(
            @PathVariable String projectId,
            @PathVariable String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_SUITE_WRITE);
        SuiteValidationResult result = testSuiteService.validateSuite(projectId, suiteId);
        return ResponseEntity.ok(result);
    }

    /**
     * Starts sequential execution of the test suite.
     */
    @PostMapping("/suites/{suiteId}/execute")
    public ResponseEntity<SuiteExecutionResponse> startSuiteExecution(
            @PathVariable String projectId,
            @PathVariable String suiteId,
            @RequestBody(required = false) StartSuiteExecutionRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        SuiteExecutionResponse response = suiteExecutionService.startSuiteExecution(projectId, suiteId, request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    /**
     * Retrieves status and live progress for a specific suite execution.
     */
    @GetMapping(value = {"/suites/{suiteId}/executions/{executionId}", "/suite-executions/{executionId}"})
    public ResponseEntity<SuiteExecutionResponse> getSuiteExecution(
            @PathVariable String projectId,
            @PathVariable(required = false) String suiteId,
            @PathVariable String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        verifySuiteExecutionBelongsToProject(projectId, executionId);
        SuiteExecutionResponse response = suiteExecutionService.getExecution(projectId, executionId);
        return ResponseEntity.ok(response);
    }

    /**
     * Requests cancellation of an in-flight or queued suite execution.
     */
    @PostMapping(value = {"/suites/{suiteId}/executions/{executionId}/cancel", "/suite-executions/{executionId}/cancel"})
    public ResponseEntity<SuiteExecutionResponse> cancelSuiteExecution(
            @PathVariable String projectId,
            @PathVariable(required = false) String suiteId,
            @PathVariable String executionId,
            @RequestBody(required = false) com.openautomate.dto.execution.CancelExecutionRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        verifySuiteExecutionBelongsToProject(projectId, executionId);

        String reason = request != null ? request.getReason() : null;
        SuiteExecutionResponse response = suiteExecutionService.cancelSuiteExecution(projectId, suiteId, executionId, reason);

        if (response.getStatus() == com.openautomate.model.suite.SuiteExecutionStatus.CANCEL_PENDING) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        }
        return ResponseEntity.ok(response);
    }

    /**
     * Lists suite execution history for a specific suite.
     */
    @GetMapping("/suites/{suiteId}/executions")
    public ResponseEntity<List<SuiteExecutionResponse>> listSuiteExecutions(
            @PathVariable String projectId,
            @PathVariable String suiteId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        List<SuiteExecutionResponse> executions = suiteExecutionService.listExecutions(projectId, suiteId);
        return ResponseEntity.ok(executions);
    }

    /**
     * Lists all suite execution history for the project.
     */
    @GetMapping("/suite-executions")
    public ResponseEntity<List<SuiteExecutionResponse>> listAllProjectSuiteExecutions(
            @PathVariable String projectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        List<SuiteExecutionResponse> executions = suiteExecutionService.listExecutions(projectId, null);
        return ResponseEntity.ok(executions);
    }

    /**
     * Downloads or views the structured JSON suite execution report.
     */
    @GetMapping(value = {
            "/suites/{suiteId}/executions/{executionId}/report.json",
            "/suite-executions/{executionId}/report.json",
            "/suites/{suiteId}/executions/{executionId}/report/json",
            "/suite-executions/{executionId}/report/json"
    }, produces = org.springframework.http.MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<org.springframework.core.io.Resource> getSuiteJsonReport(
            @PathVariable String projectId,
            @PathVariable(required = false) String suiteId,
            @PathVariable String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        verifySuiteExecutionBelongsToProject(projectId, executionId);
        org.springframework.core.io.Resource resource = suiteExecutionService.getSuiteReportResource(projectId, executionId, "json");
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"suite-execution-" + executionId + ".json\"")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(resource);
    }

    /**
     * Downloads or views the standalone HTML suite execution report.
     */
    @GetMapping(value = {
            "/suites/{suiteId}/executions/{executionId}/report.html",
            "/suite-executions/{executionId}/report.html",
            "/suites/{suiteId}/executions/{executionId}/report/html",
            "/suite-executions/{executionId}/report/html"
    }, produces = org.springframework.http.MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<org.springframework.core.io.Resource> getSuiteHtmlReport(
            @PathVariable String projectId,
            @PathVariable(required = false) String suiteId,
            @PathVariable String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        verifySuiteExecutionBelongsToProject(projectId, executionId);
        org.springframework.core.io.Resource resource = suiteExecutionService.getSuiteReportResource(projectId, executionId, "html");
        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"suite-execution-" + executionId + ".html\"")
                .contentType(org.springframework.http.MediaType.TEXT_HTML)
                .body(resource);
    }
}
