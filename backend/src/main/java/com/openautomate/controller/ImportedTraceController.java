package com.openautomate.controller;

import com.openautomate.dto.trace.ImportedTraceDto;
import com.openautomate.dto.trace.RenameTraceRequest;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.trace.ImportedTraceService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Controller handling external Playwright trace archive uploads, library browsing,
 * metadata retrieval, renaming, content streaming, and deletion.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/traces/imported")
public class ImportedTraceController {

    private final ImportedTraceService traceService;
    private final ProjectSecurityService projectSecurityService;

    public ImportedTraceController(ImportedTraceService traceService,
                                   ProjectSecurityService projectSecurityService) {
        this.traceService = traceService;
        this.projectSecurityService = projectSecurityService;
    }

    /**
     * Ingests and validates an external Playwright trace ZIP.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImportedTraceDto> importTrace(
            @PathVariable String projectId,
            @RequestParam("file") MultipartFile file) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        ImportedTraceDto result = traceService.importTrace(projectId, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    /**
     * Lists all imported traces in the project.
     */
    @GetMapping
    public ResponseEntity<List<ImportedTraceDto>> listTraces(@PathVariable String projectId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        List<ImportedTraceDto> traces = traceService.listTraces(projectId);
        return ResponseEntity.ok(traces);
    }

    /**
     * Retrieves metadata for a specific imported trace.
     */
    @GetMapping("/{traceId}")
    public ResponseEntity<ImportedTraceDto> getTrace(
            @PathVariable String projectId,
            @PathVariable String traceId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        ImportedTraceDto trace = traceService.getTrace(projectId, traceId);
        return ResponseEntity.ok(trace);
    }

    /**
     * Renames an imported trace.
     */
    @PutMapping("/{traceId}/rename")
    public ResponseEntity<ImportedTraceDto> renameTrace(
            @PathVariable String projectId,
            @PathVariable String traceId,
            @Valid @RequestBody RenameTraceRequest request) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        ImportedTraceDto updated = traceService.renameTrace(projectId, traceId, request);
        return ResponseEntity.ok(updated);
    }

    /**
     * Streams or downloads the trace ZIP archive.
     */
    @GetMapping("/{traceId}/content")
    public ResponseEntity<Resource> getTraceContent(
            @PathVariable String projectId,
            @PathVariable String traceId,
            @RequestParam(value = "download", defaultValue = "false") boolean download) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);

        ImportedTraceDto metadata = traceService.getTrace(projectId, traceId);
        Resource resource = traceService.loadTraceResource(projectId, traceId);

        String filename = metadata.getOriginalFilename();
        if (!filename.toLowerCase().endsWith(".zip")) {
            filename = filename + ".zip";
        }

        ContentDisposition.Builder dispositionBuilder = download
                ? ContentDisposition.attachment()
                : ContentDisposition.inline();

        ContentDisposition disposition = dispositionBuilder
                .filename(filename, StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(resource);
    }

    /**
     * Deletes an imported trace archive and its persistent metadata.
     */
    @DeleteMapping("/{traceId}")
    public ResponseEntity<Void> deleteTrace(
            @PathVariable String projectId,
            @PathVariable String traceId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        traceService.deleteTrace(projectId, traceId);
        return ResponseEntity.noContent().build();
    }
}
