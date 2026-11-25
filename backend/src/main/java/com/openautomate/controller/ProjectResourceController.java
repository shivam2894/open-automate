package com.openautomate.controller;

import com.openautomate.dto.ProjectResourceDto;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.ProjectResourceService;
import com.openautomate.service.auth.ProjectSecurityService;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Paths;
import java.util.List;

/**
 * REST controller for managing project dummy test files and test assets in resources/.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/resources")
public class ProjectResourceController {

    private final ProjectSecurityService projectSecurityService;
    private final ProjectResourceService projectResourceService;

    public ProjectResourceController(ProjectSecurityService projectSecurityService,
                                     ProjectResourceService projectResourceService) {
        this.projectSecurityService = projectSecurityService;
        this.projectResourceService = projectResourceService;
    }

    /**
     * Lists all test resource files available in the project's resources directory.
     */
    @GetMapping
    public ResponseEntity<List<ProjectResourceDto>> listResources(@PathVariable String projectId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.PROJECT_READ);
        List<ProjectResourceDto> resources = projectResourceService.listResources(projectId);
        return ResponseEntity.ok(resources);
    }

    /**
     * Uploads a dummy test asset file into the project's resources folder.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ProjectResourceDto> uploadResource(
            @PathVariable String projectId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "subpath", required = false) String subpath) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.PROJECT_UPDATE);
        ProjectResourceDto dto = projectResourceService.uploadResource(projectId, file, subpath);
        return ResponseEntity.status(HttpStatus.CREATED).body(dto);
    }

    /**
     * Deletes a resource file from the project's resources directory.
     */
    @DeleteMapping
    public ResponseEntity<Void> deleteResource(
            @PathVariable String projectId,
            @RequestParam("path") String path) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.PROJECT_UPDATE);
        projectResourceService.deleteResource(projectId, path);
        return ResponseEntity.noContent().build();
    }

    /**
     * Downloads or previews a resource file.
     */
    @GetMapping("/download")
    public ResponseEntity<Resource> downloadResource(
            @PathVariable String projectId,
            @RequestParam("path") String path) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.PROJECT_READ);
        Resource file = projectResourceService.getResourceFile(projectId, path);
        String filename = Paths.get(path).getFileName().toString();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(file);
    }
}
