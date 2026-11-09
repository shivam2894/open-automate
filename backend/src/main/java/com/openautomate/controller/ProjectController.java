package com.openautomate.controller;

import com.openautomate.dto.*;
import com.openautomate.service.ProjectImportService;
import com.openautomate.service.ProjectService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectService projectService;
    private final ProjectImportService projectImportService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private final com.openautomate.security.ratelimit.DistributedRateLimiterService rateLimiterService;

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectController(ProjectService projectService,
                             ProjectImportService projectImportService,
                             com.openautomate.service.auth.ProjectSecurityService securityService,
                             @org.springframework.beans.factory.annotation.Autowired(required = false)
                             com.openautomate.security.ratelimit.DistributedRateLimiterService rateLimiterService) {
        this.projectService = java.util.Objects.requireNonNull(projectService, "ProjectService must not be null");
        this.projectImportService = java.util.Objects.requireNonNull(projectImportService, "ProjectImportService must not be null");
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
        this.rateLimiterService = rateLimiterService;
    }

    @PostMapping
    public ResponseEntity<ProjectSummaryResponse> createProject(@Valid @RequestBody CreateProjectRequest request) {
        ProjectSummaryResponse created = projectService.createProject(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/import/git")
    public ResponseEntity<ProjectSummaryResponse> importFromGit(@Valid @RequestBody GitImportRequest request) {
        ProjectSummaryResponse imported = projectImportService.importFromGit(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(imported);
    }

    @PostMapping("/import/inspect-destination")
    public ResponseEntity<InspectDestinationResponse> inspectDestination(@Valid @RequestBody InspectDestinationRequest request) {
        InspectDestinationResponse response = projectImportService.inspectDestination(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/register-existing")
    public ResponseEntity<ProjectSummaryResponse> registerExisting(@Valid @RequestBody RegisterExistingProjectRequest request) {
        ProjectSummaryResponse response = projectImportService.registerExistingProject(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping(value = "/import/zip", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProjectSummaryResponse> importFromZip(
            @RequestParam("file") MultipartFile file,
            @RequestParam("name") String name,
            @RequestParam(value = "location", required = false) String location) {
        ProjectSummaryResponse imported = projectImportService.importFromZip(file, name, location);
        return ResponseEntity.status(HttpStatus.CREATED).body(imported);
    }

    @GetMapping
    public ResponseEntity<List<ProjectSummaryResponse>> listProjects() {
        List<ProjectSummaryResponse> list = projectService.listProjects();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProjectDetailsResponse> getProject(@PathVariable String id) {
        securityService.requirePermission(id, com.openautomate.model.auth.ProjectPermission.PROJECT_READ);
        ProjectDetailsResponse details = projectService.getProjectDetails(id);
        return ResponseEntity.ok(details);
    }

    @GetMapping("/{id}/deletion-check")
    public ResponseEntity<ProjectDeletionCheckResponse> checkDeletion(@PathVariable String id) {
        securityService.requirePermission(id, com.openautomate.model.auth.ProjectPermission.PROJECT_DELETE);
        ProjectDeletionCheckResponse check = projectService.checkDeletion(id);
        return ResponseEntity.ok(check);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteProject(
            @PathVariable String id,
            @RequestParam(value = "deleteFromDisk", defaultValue = "false") boolean deleteFromDisk,
            @RequestBody(required = false) DeleteProjectRequest request) {
        securityService.requirePermission(id, com.openautomate.model.auth.ProjectPermission.PROJECT_DELETE);
        if (rateLimiterService != null) {
            var rl = rateLimiterService.checkProjectMutationRateLimit(id);
            if (!rl.allowed()) {
                throw new com.openautomate.exception.CapacityExceededException("Project mutation rate limit exceeded for " + id + ". Retry after " + rl.retryAfterSeconds() + "s");
            }
        }
        DeleteProjectRequest effRequest = request != null ? request : new DeleteProjectRequest(deleteFromDisk);
        if (deleteFromDisk && !effRequest.isDeleteFromDisk()) {
            effRequest.setDeleteFromDisk(true);
        }
        projectService.deleteProject(id, effRequest);
        return ResponseEntity.noContent().build();
    }
}
