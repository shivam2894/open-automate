package com.openautomate.controller;

import com.openautomate.dto.data.*;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.data.DatasetEditorService;
import com.openautomate.service.data.DatasetMappingService;
import com.openautomate.service.data.ProjectDatasetService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/datasets")
public class DatasetController {

    private final ProjectSecurityService projectSecurityService;
    private final ProjectDatasetService projectDatasetService;
    private final DatasetEditorService datasetEditorService;
    private final DatasetMappingService datasetMappingService;

    public DatasetController(ProjectSecurityService projectSecurityService,
                             ProjectDatasetService projectDatasetService,
                             DatasetEditorService datasetEditorService,
                             DatasetMappingService datasetMappingService) {
        this.projectSecurityService = projectSecurityService;
        this.projectDatasetService = projectDatasetService;
        this.datasetEditorService = datasetEditorService;
        this.datasetMappingService = datasetMappingService;
    }

    /**
     * Uploads / imports a dataset file (CSV, TSV, JSON, XLS, XLSX, XML, YAML, YML) into project catalog.
     */
    @PostMapping(value = {"", "/import"}, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DatasetUploadResponse> importDataset(
            @PathVariable String projectId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "format", required = false) String format,
            @RequestParam(value = "overwrite", defaultValue = "false") boolean overwrite) {

        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        DatasetUploadResponse response = projectDatasetService.uploadDataset(projectId, file, format, overwrite);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Lists all managed datasets in the project catalog.
     */
    @GetMapping
    public ResponseEntity<List<DatasetMetadataDto>> listDatasets(@PathVariable String projectId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        List<DatasetMetadataDto> datasets = projectDatasetService.listDatasets(projectId);
        return ResponseEntity.ok(datasets);
    }

    /**
     * Retrieves metadata for a specific dataset.
     */
    @GetMapping("/{datasetId}")
    public ResponseEntity<DatasetMetadataDto> getDataset(
            @PathVariable String projectId,
            @PathVariable String datasetId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        DatasetMetadataDto dataset = projectDatasetService.getDataset(projectId, datasetId);
        return ResponseEntity.ok(dataset);
    }

    /**
     * Retrieves tabular grid data for spreadsheet inspection and cell-level editing.
     */
    @GetMapping("/{datasetId}/grid")
    public ResponseEntity<DatasetGridResponse> getDatasetGrid(
            @PathVariable String projectId,
            @PathVariable String datasetId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        DatasetGridResponse grid = datasetEditorService.getDatasetGrid(projectId, datasetId);
        return ResponseEntity.ok(grid);
    }

    /**
     * Saves edited dataset rows with optimistic concurrency control.
     * Supports both PUT (standard REST) and POST (forward compatibility).
     */
    @RequestMapping(value = "/{datasetId}/save", method = {RequestMethod.PUT, RequestMethod.POST})
    public ResponseEntity<DatasetMetadataDto> saveDatasetEdits(
            @PathVariable String projectId,
            @PathVariable String datasetId,
            @RequestBody SaveDatasetEditsRequest request) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        UUID userId = projectSecurityService.getCurrentUserId();
        DatasetMetadataDto updated = datasetEditorService.saveDatasetEdits(projectId, datasetId, request, userId);
        return ResponseEntity.ok(updated);
    }

    /**
     * Downloads the original dataset file.
     */
    @GetMapping("/{datasetId}/download")
    public ResponseEntity<Resource> downloadDataset(
            @PathVariable String projectId,
            @PathVariable String datasetId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        Resource file = projectDatasetService.downloadDataset(projectId, datasetId);
        DatasetMetadataDto meta = projectDatasetService.getDataset(projectId, datasetId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + meta.getOriginalFilename() + "\"")
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(file);
    }

    /**
     * Deletes a dataset from the catalog. Blocked with 409 if active executions are running unless forced.
     */
    @DeleteMapping("/{datasetId}")
    public ResponseEntity<Void> deleteDataset(
            @PathVariable String projectId,
            @PathVariable String datasetId,
            @RequestParam(value = "force", defaultValue = "false") boolean force) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_DELETE);
        projectDatasetService.deleteDataset(projectId, datasetId, force);
        return ResponseEntity.noContent().build();
    }

    /**
     * Lists mapping profiles for a dataset.
     */
    @GetMapping("/{datasetId}/mappings")
    public ResponseEntity<List<DatasetVariableMappingDto>> listMappings(
            @PathVariable String projectId,
            @PathVariable String datasetId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        List<DatasetVariableMappingDto> mappings = datasetMappingService.listMappings(projectId, datasetId);
        return ResponseEntity.ok(mappings);
    }

    /**
     * Creates a new mapping profile for a dataset.
     */
    @PostMapping("/{datasetId}/mappings")
    public ResponseEntity<DatasetVariableMappingDto> createMapping(
            @PathVariable String projectId,
            @PathVariable String datasetId,
            @Valid @RequestBody CreateDatasetMappingRequest request) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        UUID userId = projectSecurityService.getCurrentUserId();
        DatasetVariableMappingDto created = datasetMappingService.createMapping(projectId, datasetId, request, userId);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Updates an existing mapping profile.
     */
    @PutMapping("/{datasetId}/mappings/{mappingId}")
    public ResponseEntity<DatasetVariableMappingDto> updateMapping(
            @PathVariable String projectId,
            @PathVariable String datasetId,
            @PathVariable String mappingId,
            @Valid @RequestBody CreateDatasetMappingRequest request) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        UUID userId = projectSecurityService.getCurrentUserId();
        DatasetVariableMappingDto updated = datasetMappingService.updateMapping(projectId, datasetId, mappingId, request, userId);
        return ResponseEntity.ok(updated);
    }

    /**
     * Deletes a mapping profile.
     */
    @DeleteMapping("/{datasetId}/mappings/{mappingId}")
    public ResponseEntity<Void> deleteMapping(
            @PathVariable String projectId,
            @PathVariable String datasetId,
            @PathVariable String mappingId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        datasetMappingService.deleteMapping(projectId, datasetId, mappingId);
        return ResponseEntity.noContent().build();
    }

    /**
     * Auto-matches test case variable names to dataset column headers.
     */
    @PostMapping({ "/{datasetId}/mappings/auto-match", "/{datasetId}/auto-match" })
    public ResponseEntity<Map<String, String>> autoMatch(
            @PathVariable String projectId,
            @PathVariable String datasetId,
            @RequestBody List<String> variables) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        Map<String, String> matches = datasetMappingService.autoMatchColumns(projectId, datasetId, variables);
        return ResponseEntity.ok(matches);
    }
}
