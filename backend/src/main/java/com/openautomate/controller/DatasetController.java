package com.openautomate.controller;

import com.openautomate.dto.data.DatasetPreviewResponse;
import com.openautomate.dto.data.ValidateDatasetRequest;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.data.DataProviderType;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.data.DatasetParseResult;
import com.openautomate.service.data.ProjectDataFileReader;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/datasets")
public class DatasetController {

    private static final Logger log = LoggerFactory.getLogger(DatasetController.class);

    private final ProjectRegistryService projectRegistryService;
    private final ProjectSecurityService projectSecurityService;
    private final ProjectDataFileReader dataFileReader;

    @Autowired
    public DatasetController(ProjectRegistryService projectRegistryService,
                             ProjectSecurityService projectSecurityService,
                             ProjectDataFileReader dataFileReader) {
        this.projectRegistryService = projectRegistryService;
        this.projectSecurityService = projectSecurityService;
        this.dataFileReader = dataFileReader;
    }

    /**
     * Validates and previews a dataset file located within the project workspace.
     */
    @PostMapping("/validate")
    public ResponseEntity<DatasetPreviewResponse> validateDataset(
            @PathVariable String projectId,
            @Valid @RequestBody ValidateDatasetRequest request) {

        projectSecurityService.requirePermission(projectId, ProjectPermission.TEST_SUITE_READ);

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new com.openautomate.exception.ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        DataProviderType typeHint = null;
        if (request.getType() != null && !request.getType().isBlank()) {
            try {
                typeHint = DataProviderType.fromString(request.getType());
            } catch (Exception ignored) {
            }
        }

        try {
            DatasetParseResult result = dataFileReader.readDataset(projectPath, request.getFile(), typeHint);

            // Cap preview rows to at most 10 rows
            List<Map<String, String>> preview = new ArrayList<>();
            for (int i = 0; i < Math.min(10, result.getRows().size()); i++) {
                preview.add(result.getRows().get(i));
            }

            DatasetPreviewResponse response = DatasetPreviewResponse.success(
                    result.getFormat(),
                    result.getFilePath(),
                    result.getSha256(),
                    result.getTotalRows(),
                    result.getColumns(),
                    preview
            );
            return ResponseEntity.ok(response);

        } catch (SecurityException se) {
            log.warn("Security violation during dataset validation: {}", se.getMessage());
            return ResponseEntity.badRequest().body(
                    DatasetPreviewResponse.failure(request.getType() != null ? request.getType() : "csv", request.getFile(), "Security Error: " + se.getMessage())
            );
        } catch (Exception ex) {
            log.warn("Dataset validation failed for file '{}': {}", request.getFile(), ex.getMessage());
            return ResponseEntity.badRequest().body(
                    DatasetPreviewResponse.failure(request.getType() != null ? request.getType() : "csv", request.getFile(), ex.getMessage())
            );
        }
    }

    /**
     * Preview dataset via GET.
     */
    @GetMapping("/preview")
    public ResponseEntity<DatasetPreviewResponse> previewDataset(
            @PathVariable String projectId,
            @RequestParam String file,
            @RequestParam(required = false) String type) {

        ValidateDatasetRequest req = new ValidateDatasetRequest(file, type);
        return validateDataset(projectId, req);
    }
}
