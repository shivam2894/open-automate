package com.openautomate.controller;

import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.spy.*;
import com.openautomate.service.spy.WebSpySessionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * REST controller for Web Spy / Object Spy interactive browser inspection sessions,
 * live element selection, candidate locator generation, and Object Repository persistence.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/spy")
public class WebSpyController {

    private final WebSpySessionService spySessionService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    public WebSpyController(WebSpySessionService spySessionService) {
        this(spySessionService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WebSpyController(WebSpySessionService spySessionService,
                             @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.spySessionService = spySessionService;
        this.securityService = securityService;
    }

    @PostMapping("/sessions")
    public ResponseEntity<WebSpySessionResponse> startSession(
            @PathVariable String projectId,
            @Valid @RequestBody StartWebSpySessionRequest request) {
        if (securityService != null) {
            securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        }
        WebSpySessionResponse response = spySessionService.startSession(projectId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<WebSpySessionResponse> getSession(
            @PathVariable String projectId,
            @PathVariable String sessionId) {
        if (securityService != null) {
            securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        }
        WebSpySessionResponse response = spySessionService.getSession(projectId, sessionId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/navigate")
    public ResponseEntity<WebSpySessionResponse> navigate(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @Valid @RequestBody NavigateSessionRequest request) {
        if (securityService != null) {
            securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        }
        WebSpySessionResponse response = spySessionService.navigate(projectId, sessionId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/inspect-mode")
    public ResponseEntity<WebSpySessionResponse> toggleInspectMode(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @RequestBody ToggleInspectModeRequest request) {
        if (securityService != null) {
            securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        }
        WebSpySessionResponse response = spySessionService.toggleInspectMode(projectId, sessionId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/select-element")
    public ResponseEntity<WebSpySessionResponse> selectElement(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @RequestBody SelectElementRequest request) {
        if (securityService != null) {
            securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        }
        WebSpySessionResponse response = spySessionService.selectElement(projectId, sessionId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/validate-locator")
    public ResponseEntity<ValidateLocatorResponse> validateLocator(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @Valid @RequestBody ValidateLocatorRequest request) {
        if (securityService != null) {
            securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        }
        ValidateLocatorResponse response = spySessionService.validateCustomLocator(projectId, sessionId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/sessions/{sessionId}/save-object")
    public ResponseEntity<TestObjectResponse> saveObject(
            @PathVariable String projectId,
            @PathVariable String sessionId,
            @Valid @RequestBody SaveInspectedObjectRequest request) {
        if (securityService != null) {
            securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        }
        TestObjectResponse response = spySessionService.saveInspectedObject(projectId, sessionId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/sessions/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void closeSession(
            @PathVariable String projectId,
            @PathVariable String sessionId) {
        if (securityService != null) {
            securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.SPY_USE);
        }
        spySessionService.closeSession(projectId, sessionId);
    }
}
