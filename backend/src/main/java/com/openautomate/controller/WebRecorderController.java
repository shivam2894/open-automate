package com.openautomate.controller;

import com.openautomate.dto.TestCaseResponse;
import com.openautomate.dto.recorder.*;
import com.openautomate.service.recorder.WebRecorderSessionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for Web Recorder interactive browser recording sessions,
 * live event capture, step customization, assertions, and test case persistence.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/recorder")
public class WebRecorderController {

    private final WebRecorderSessionService recorderSessionService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    @org.springframework.beans.factory.annotation.Autowired
    public WebRecorderController(WebRecorderSessionService recorderSessionService,
                                 com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.recorderSessionService = java.util.Objects.requireNonNull(recorderSessionService, "WebRecorderSessionService must not be null");
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
    }

    @PostMapping("/sessions")
    public ResponseEntity<WebRecorderSessionResponse> startSession(
            @PathVariable String projectId,
            @Valid @RequestBody StartRecorderSessionRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSessionResponse response = recorderSessionService.startSession(projectId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<WebRecorderSessionResponse> getSession(
            @PathVariable String projectId,
            @PathVariable String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSessionResponse response = recorderSessionService.getSession(projectId, sessionId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/events")
    public ResponseEntity<Void> receiveBrowserEvent(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @RequestBody String payloadJson) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        recorderSessionService.receiveBrowserEvent(projectId, sessionId, payloadJson);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/sessions/{sessionId}/navigate")
    public ResponseEntity<WebRecorderSessionResponse> navigate(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @Valid @RequestBody NavigateRecorderSessionRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSessionResponse response = recorderSessionService.navigate(projectId, sessionId, request.getUrl());
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/pause")
    public ResponseEntity<WebRecorderSessionResponse> pauseRecording(
            @PathVariable String projectId,
            @PathVariable String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSessionResponse response = recorderSessionService.pauseRecording(projectId, sessionId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/resume")
    public ResponseEntity<WebRecorderSessionResponse> resumeRecording(
            @PathVariable String projectId,
            @PathVariable String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSessionResponse response = recorderSessionService.resumeRecording(projectId, sessionId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/stop")
    public ResponseEntity<WebRecorderSessionResponse> stopRecording(
            @PathVariable String projectId,
            @PathVariable String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSessionResponse response = recorderSessionService.stopRecording(projectId, sessionId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/assertions")
    public ResponseEntity<WebRecorderSessionResponse> addAssertion(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @Valid @RequestBody AddRecorderAssertionRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSessionResponse response = recorderSessionService.addAssertion(projectId, sessionId, request);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/sessions/{sessionId}/steps")
    public ResponseEntity<WebRecorderSessionResponse> updateSteps(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @Valid @RequestBody UpdateRecordedStepsRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        WebRecorderSessionResponse response = recorderSessionService.updateRecordedSteps(projectId, sessionId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/save-test-case")
    public ResponseEntity<TestCaseResponse> saveAsTestCase(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @Valid @RequestBody SaveRecordedTestCaseRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        TestCaseResponse response = recorderSessionService.saveAsTestCase(projectId, sessionId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> discardSession(
            @PathVariable String projectId,
            @PathVariable String sessionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.RECORDER_USE);
        recorderSessionService.discardSession(projectId, sessionId);
        return ResponseEntity.noContent().build();
    }
}
