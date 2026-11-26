package com.openautomate.controller;

import com.openautomate.dto.execution.ExecutionArtifactResponse;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Controller providing authenticated access to query and download execution artifacts
 * (traces, screenshots, console logs) directly via execution ID.
 */
@RestController
@RequestMapping("/api/v1/executions/{executionId}/artifacts")
@Transactional(readOnly = true)
public class ExecutionArtifactQueryController {

    private static final Logger log = LoggerFactory.getLogger(ExecutionArtifactQueryController.class);

    private final ExecutionJpaRepository executionRepository;
    private final ExecutionArtifactJpaRepository artifactRepository;
    private final ArtifactStorageService storageService;
    private final ProjectSecurityService securityService;

    public ExecutionArtifactQueryController(ExecutionJpaRepository executionRepository,
                                           ExecutionArtifactJpaRepository artifactRepository,
                                           ArtifactStorageService storageService,
                                           ProjectSecurityService securityService) {
        this.executionRepository = executionRepository;
        this.artifactRepository = artifactRepository;
        this.storageService = storageService;
        this.securityService = securityService;
    }

    /**
     * Lists all artifacts for an execution with checksums, MIME types, and disk verification.
     */
    @GetMapping
    public ResponseEntity<List<ExecutionArtifactResponse>> listArtifacts(@PathVariable String executionId) {
        ExecutionEntity execution = executionRepository.findById(executionId)
                .orElseThrow(() -> new ExecutionNotFoundException(executionId));

        String projectId = execution.getProject() != null ? execution.getProject().getId() : null;
        if (projectId != null) {
            securityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        }

        Path projectPath = execution.getProject() != null && execution.getProject().getFilesystemPath() != null
                ? Paths.get(execution.getProject().getFilesystemPath())
                : null;

        List<ExecutionArtifactResponse> responses = new ArrayList<>();
        List<ExecutionArtifactEntity> entities = artifactRepository.findByExecutionId(executionId);
        for (ExecutionArtifactEntity entity : entities) {
            boolean existsOnDisk = storageService.executionArtifactExists(projectPath, projectId, executionId, entity.getStorageKey());
            Boolean integrityValid = null;
            if (existsOnDisk && entity.getSha256Hash() != null) {
                integrityValid = storageService.verifyArtifactIntegrity(projectPath, projectId, executionId, entity.getStorageKey(), entity.getSha256Hash());
            }

            ExecutionArtifactResponse artResp = new ExecutionArtifactResponse(
                    entity.getId(),
                    executionId,
                    entity.getArtifactType(),
                    entity.getFilename(),
                    entity.getStorageKey(),
                    entity.getContentType(),
                    entity.getFileSizeBytes(),
                    entity.getSha256Hash(),
                    entity.getStepIndex(),
                    entity.getScreenshotPhase() != null ? entity.getScreenshotPhase().name() : null,
                    entity.getTraceCaptureStatus() != null ? entity.getTraceCaptureStatus().name() : null,
                    entity.getCapturedAt(),
                    existsOnDisk,
                    integrityValid
            );
            artResp.setInvocationId(entity.getInvocationId());
            responses.add(artResp);
        }

        return ResponseEntity.ok(responses);
    }

    /**
     * Downloads an execution artifact as a streaming resource with safe content-disposition headers.
     */
    @GetMapping("/{artifactId}/download")
    public ResponseEntity<Resource> downloadArtifact(@PathVariable String executionId,
                                                     @PathVariable String artifactId) {
        ExecutionEntity execution = executionRepository.findById(executionId)
                .orElseThrow(() -> new ExecutionNotFoundException(executionId));

        String projectId = execution.getProject() != null ? execution.getProject().getId() : null;
        if (projectId != null) {
            securityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        }

        ExecutionArtifactEntity entity = artifactRepository.findById(artifactId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Artifact not found: " + artifactId));

        if (!entity.getExecution().getId().equals(executionId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Artifact does not belong to execution: " + executionId);
        }

        Path projectPath = execution.getProject() != null && execution.getProject().getFilesystemPath() != null
                ? Paths.get(execution.getProject().getFilesystemPath())
                : null;

        Resource resource = storageService.loadExecutionArtifact(projectPath, projectId, executionId, entity.getStorageKey());
        if (resource == null || !resource.exists()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Artifact file does not exist on storage.");
        }

        String mediaType = entity.getContentType() != null && !entity.getContentType().isBlank()
                ? entity.getContentType()
                : "application/octet-stream";

        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(entity.getFilename())
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType(mediaType))
                .body(resource);
    }
}
