package com.openautomate.controller;

import com.openautomate.dto.*;
import com.openautomate.dto.recorder.ImportRecordedTestCaseRequest;
import com.openautomate.dto.recorder.ImportRecordedTestCaseResponse;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.recorder.RecordedTestCaseImportService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.List;

/**
 * REST controller for managing test cases within OpenAutomate projects.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/test-cases")
public class TestCaseController {

    private final TestCaseService testCaseService;
    private final ProjectRegistryService projectRegistryService;
    private final GitRepositoryService gitRepositoryService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private final RecordedTestCaseImportService importService;

    @Autowired
    public TestCaseController(TestCaseService testCaseService,
                              ProjectRegistryService projectRegistryService,
                              GitRepositoryService gitRepositoryService,
                              com.openautomate.service.auth.ProjectSecurityService securityService,
                              RecordedTestCaseImportService importService) {
        this.testCaseService = java.util.Objects.requireNonNull(testCaseService, "TestCaseService must not be null");
        this.projectRegistryService = projectRegistryService;
        this.gitRepositoryService = gitRepositoryService;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
        this.importService = java.util.Objects.requireNonNull(importService, "RecordedTestCaseImportService must not be null");
    }

    private String resolveHeadSha(String projectId) {
        if (gitRepositoryService == null || projectRegistryService == null) return null;
        return projectRegistryService.findById(projectId)
                .map(p -> gitRepositoryService.getCurrentRevision(Path.of(p.getPath())))
                .orElse(null);
    }

    /**
     * Create a new test case.
     */
    @PostMapping
    public ResponseEntity<TestCaseResponse> createTestCase(
            @PathVariable String projectId,
            @Valid @RequestBody CreateTestCaseRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        TestCaseResponse created = testCaseService.createTestCase(projectId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.status(HttpStatus.CREATED);
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(created);
    }

    /**
     * List all test cases in a project, optionally filtered by tag or search term.
     */
    @GetMapping
    public ResponseEntity<List<TestCaseSummaryResponse>> listTestCases(
            @PathVariable String projectId,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String search) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_READ);
        List<TestCaseSummaryResponse> testCases = testCaseService.listTestCases(projectId, tag, search);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(testCases);
    }

    /**
     * Retrieve full details for a test case.
     */
    @GetMapping("/{testCaseId}")
    public ResponseEntity<TestCaseResponse> getTestCase(
            @PathVariable String projectId,
            @PathVariable String testCaseId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_READ);
        TestCaseResponse testCase = testCaseService.getTestCase(projectId, testCaseId);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(testCase);
    }

    /**
     * Update an existing test case.
     */
    @PutMapping("/{testCaseId}")
    public ResponseEntity<TestCaseResponse> updateTestCase(
            @PathVariable String projectId,
            @PathVariable String testCaseId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @Valid @RequestBody UpdateTestCaseRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        TestCaseResponse updated = (ifMatch != null)
                ? testCaseService.updateTestCase(projectId, testCaseId, request, ifMatch)
                : testCaseService.updateTestCase(projectId, testCaseId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(updated);
    }

    /**
     * Delete a test case.
     */
    @DeleteMapping("/{testCaseId}")
    public ResponseEntity<Void> deleteTestCase(
            @PathVariable String projectId,
            @PathVariable String testCaseId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        if (ifMatch != null) {
            testCaseService.deleteTestCase(projectId, testCaseId, ifMatch);
        } else {
            testCaseService.deleteTestCase(projectId, testCaseId);
        }
        return ResponseEntity.noContent().build();
    }

    /**
     * Duplicate an existing test case.
     */
    @PostMapping("/{testCaseId}/duplicate")
    public ResponseEntity<TestCaseResponse> duplicateTestCase(
            @PathVariable String projectId,
            @PathVariable String testCaseId,
            @Valid @RequestBody(required = false) DuplicateTestCaseRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        TestCaseResponse duplicated = testCaseService.duplicateTestCase(projectId, testCaseId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.status(HttpStatus.CREATED);
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(duplicated);
    }

    /**
     * Validate a saved test case against current Object Repository definitions.
     */
    @PostMapping("/{testCaseId}/validate")
    public ResponseEntity<TestCaseValidationResult> validateTestCase(
            @PathVariable String projectId,
            @PathVariable String testCaseId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        TestCaseValidationResult result = testCaseService.validateTestCase(projectId, testCaseId);
        return ResponseEntity.ok(result);
    }

    /**
     * Validate an unsaved draft test case in-flight.
     */
    @PostMapping("/validate-draft")
    public ResponseEntity<TestCaseValidationResult> validateDraft(
            @PathVariable String projectId,
            @Valid @RequestBody UpdateTestCaseRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        TestCaseValidationResult result = testCaseService.validateDraft(projectId, request);
        return ResponseEntity.ok(result);
    }

    /**
     * Import a recorded test case and its associated objects atomically.
     */
    @PostMapping("/import-recording")
    public ResponseEntity<ImportRecordedTestCaseResponse> importRecording(
            @PathVariable String projectId,
            @Valid @RequestBody ImportRecordedTestCaseRequest request) {
        RecordedTestCaseImportService.ImportExecutionOutcome outcome = importService.importRecording(projectId, request);
        String sha = resolveHeadSha(projectId);
        if (outcome.isReplay()) {
            var builder = ResponseEntity.ok().header("X-Idempotent-Replay", "true");
            if (sha != null) {
                builder.eTag(sha);
            }
            return builder.body(outcome.response());
        } else {
            var builder = ResponseEntity.status(HttpStatus.CREATED);
            if (sha != null) {
                builder.eTag(sha);
            }
            return builder.body(outcome.response());
        }
    }
}
