package com.openautomate.controller;

import com.openautomate.dto.*;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.git.GitRepositoryService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.List;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/objects")
public class ObjectRepositoryController {

    private final ObjectRepositoryService objectRepositoryService;
    private final ProjectRegistryService projectRegistryService;
    private final GitRepositoryService gitRepositoryService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    @Autowired
    public ObjectRepositoryController(ObjectRepositoryService objectRepositoryService,
            ProjectRegistryService projectRegistryService,
            GitRepositoryService gitRepositoryService,
            com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.objectRepositoryService = java.util.Objects.requireNonNull(objectRepositoryService,
                "ObjectRepositoryService must not be null");
        this.projectRegistryService = projectRegistryService;
        this.gitRepositoryService = gitRepositoryService;
        this.securityService = java.util.Objects.requireNonNull(securityService,
                "ProjectSecurityService must not be null");
    }

    private String resolveHeadSha(String projectId) {
        if (gitRepositoryService == null || projectRegistryService == null)
            return null;
        return projectRegistryService.findById(projectId)
                .map(p -> gitRepositoryService.getCurrentRevision(Path.of(p.getPath())))
                .orElse(null);
    }

    @PostMapping
    public ResponseEntity<TestObjectResponse> createObject(
            @PathVariable String projectId,
            @Valid @RequestBody CreateTestObjectRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        TestObjectResponse response = objectRepositoryService.createObject(projectId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.status(HttpStatus.CREATED);
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(response);
    }

    @GetMapping
    public ResponseEntity<List<TestObjectSummaryResponse>> listObjects(
            @PathVariable String projectId,
            @RequestParam(required = false) String category) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_READ);
        List<TestObjectSummaryResponse> response = objectRepositoryService.listObjects(projectId, category);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(response);
    }

    @GetMapping("/{objectId}")
    public ResponseEntity<TestObjectResponse> getObject(
            @PathVariable String projectId,
            @PathVariable String objectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_READ);
        TestObjectResponse response = objectRepositoryService.getObject(projectId, objectId);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(response);
    }

    @PutMapping("/{objectId}")
    public ResponseEntity<TestObjectResponse> updateObject(
            @PathVariable String projectId,
            @PathVariable String objectId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch,
            @Valid @RequestBody UpdateTestObjectRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        TestObjectResponse response = (ifMatch != null)
                ? objectRepositoryService.updateObject(projectId, objectId, request, ifMatch)
                : objectRepositoryService.updateObject(projectId, objectId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(response);
    }

    @PostMapping("/{objectId}/apply-healed-locator")
    public ResponseEntity<TestObjectResponse> applyHealedLocator(
            @PathVariable String projectId,
            @PathVariable String objectId,
            @Valid @RequestBody ApplyHealedLocatorRequest request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        TestObjectResponse response = objectRepositoryService.applyHealedLocator(projectId, objectId, request);
        String sha = resolveHeadSha(projectId);
        var resp = ResponseEntity.ok();
        if (sha != null) {
            resp.eTag(sha);
        }
        return resp.body(response);
    }

    @DeleteMapping("/{objectId}")
    public ResponseEntity<Void> deleteObject(
            @PathVariable String projectId,
            @PathVariable String objectId,
            @RequestHeader(value = "If-Match", required = false) String ifMatch) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.OBJECT_WRITE);
        if (ifMatch != null) {
            objectRepositoryService.deleteObject(projectId, objectId, ifMatch);
        } else {
            objectRepositoryService.deleteObject(projectId, objectId);
        }
        return ResponseEntity.noContent().build();
    }
}
