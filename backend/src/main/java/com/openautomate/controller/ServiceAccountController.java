package com.openautomate.controller;

import com.openautomate.dto.token.*;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.service.ApiTokenService;
import com.openautomate.service.ServiceAccountService;
import com.openautomate.service.auth.ProjectSecurityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Controller for managing Service Accounts and Service Account API Tokens within a project.
 * Implements strict RBAC according to Stage 8E12 specification:
 * - Read endpoints require PROJECT_READ (OWNER, MAINTAINER)
 * - Mutation and token endpoints require MEMBER_MANAGE and OWNER role
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/service-accounts")
public class ServiceAccountController {

    private final ServiceAccountService serviceAccountService;
    private final ApiTokenService apiTokenService;
    private final ProjectSecurityService securityService;

    public ServiceAccountController(
            ServiceAccountService serviceAccountService,
            ApiTokenService apiTokenService,
            ProjectSecurityService securityService) {
        this.serviceAccountService = serviceAccountService;
        this.apiTokenService = apiTokenService;
        this.securityService = securityService;
    }

    private void enforceOwnerRole(String projectId) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        ProjectRole role = securityService.getCurrentUserProjectRole(projectId)
                .orElseThrow(() -> new AccessDeniedException("You are not a member of project: " + projectId));
        if (role != ProjectRole.OWNER) {
            throw new AccessDeniedException("Service account management requires OWNER role on project: " + projectId);
        }
    }

    @GetMapping
    public ResponseEntity<List<ServiceAccountResponse>> listServiceAccounts(@PathVariable String projectId) {
        securityService.requirePermission(projectId, ProjectPermission.PROJECT_READ);
        List<ServiceAccountResponse> response = serviceAccountService.listServiceAccounts(projectId);
        return ResponseEntity.ok(response);
    }

    @PostMapping
    public ResponseEntity<ServiceAccountResponse> createServiceAccount(
            @PathVariable String projectId,
            @Valid @RequestBody CreateServiceAccountRequest request) {
        enforceOwnerRole(projectId);
        ServiceAccountResponse response = serviceAccountService.createServiceAccount(projectId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{saId}")
    public ResponseEntity<ServiceAccountResponse> getServiceAccount(
            @PathVariable String projectId,
            @PathVariable UUID saId) {
        securityService.requirePermission(projectId, ProjectPermission.PROJECT_READ);
        ServiceAccountResponse response = serviceAccountService.getServiceAccount(projectId, saId);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{saId}")
    public ResponseEntity<ServiceAccountResponse> updateServiceAccount(
            @PathVariable String projectId,
            @PathVariable UUID saId,
            @Valid @RequestBody UpdateServiceAccountRequest request) {
        enforceOwnerRole(projectId);
        ServiceAccountResponse response = serviceAccountService.updateServiceAccount(projectId, saId, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{saId}")
    public ResponseEntity<Void> deleteServiceAccount(
            @PathVariable String projectId,
            @PathVariable UUID saId) {
        enforceOwnerRole(projectId);
        serviceAccountService.deleteServiceAccount(projectId, saId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{saId}/tokens")
    public ResponseEntity<List<ApiTokenSummaryResponse>> listTokens(
            @PathVariable String projectId,
            @PathVariable UUID saId) {
        enforceOwnerRole(projectId);
        List<ApiTokenSummaryResponse> tokens = apiTokenService.listServiceAccountTokens(projectId, saId);
        return ResponseEntity.ok(tokens);
    }

    @PostMapping("/{saId}/tokens")
    public ResponseEntity<CreateApiTokenResponse> createToken(
            @PathVariable String projectId,
            @PathVariable UUID saId,
            @Valid @RequestBody CreateApiTokenRequest request) {
        enforceOwnerRole(projectId);
        CreateApiTokenResponse response = apiTokenService.createServiceAccountToken(projectId, saId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{saId}/tokens/{tokenId}/rotate")
    public ResponseEntity<CreateApiTokenResponse> rotateToken(
            @PathVariable String projectId,
            @PathVariable UUID saId,
            @PathVariable UUID tokenId,
            @Valid @RequestBody RotateApiTokenRequest request) {
        enforceOwnerRole(projectId);
        CreateApiTokenResponse response = apiTokenService.rotateServiceAccountToken(projectId, saId, tokenId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @DeleteMapping("/{saId}/tokens/{tokenId}")
    public ResponseEntity<Void> revokeToken(
            @PathVariable String projectId,
            @PathVariable UUID saId,
            @PathVariable UUID tokenId) {
        enforceOwnerRole(projectId);
        apiTokenService.revokeServiceAccountToken(projectId, saId, tokenId);
        return ResponseEntity.noContent().build();
    }
}
