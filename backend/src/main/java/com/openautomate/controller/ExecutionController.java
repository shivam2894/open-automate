package com.openautomate.controller;

import com.openautomate.dto.execution.ExecutionArtifactResponse;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.execution.ExecutionSummaryResponse;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.Project;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.execution.ExecutionReportExporter;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * REST controller for executing test cases, inspecting execution results,
 * downloading JSON/HTML reports, and safely retrieving execution artifacts (screenshots, traces).
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class ExecutionController {

    private static final Logger log = LoggerFactory.getLogger(ExecutionController.class);
    private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_.-]{1,128}$");
    private static final Pattern SAFE_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private final ExecutionService executionService;
    private final ProjectRegistryService projectRegistryService;
    private final ArtifactStorageService storageService;
    private final ExecutionReportFilesystemService reportFilesystemService;
    private final ExecutionReportExporter reportExporter;
    private final ExecutionArtifactJpaRepository artifactRepository;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private final com.openautomate.repository.ExecutionJpaRepository executionRepository;

    @Autowired
    public ExecutionController(ExecutionService executionService,
                               ProjectRegistryService projectRegistryService,
                               ArtifactStorageService storageService,
                               ExecutionReportFilesystemService reportFilesystemService,
                               ExecutionReportExporter reportExporter,
                               @Autowired(required = false) ExecutionArtifactJpaRepository artifactRepository,
                               com.openautomate.service.auth.ProjectSecurityService securityService,
                               @Autowired(required = false) com.openautomate.repository.ExecutionJpaRepository executionRepository) {
        this.executionService = java.util.Objects.requireNonNull(executionService, "ExecutionService must not be null");
        this.projectRegistryService = java.util.Objects.requireNonNull(projectRegistryService, "ProjectRegistryService must not be null");
        this.storageService = java.util.Objects.requireNonNull(storageService, "ArtifactStorageService must not be null");
        this.reportFilesystemService = java.util.Objects.requireNonNull(reportFilesystemService, "ExecutionReportFilesystemService must not be null");
        this.reportExporter = java.util.Objects.requireNonNull(reportExporter, "ExecutionReportExporter must not be null");
        this.artifactRepository = artifactRepository;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
        this.executionRepository = executionRepository;
    }

    /**
     * Starts an execution for the specified test case.
     */
    @PostMapping("/test-cases/{testCaseId}/executions")
    public ResponseEntity<ExecutionResponse> startExecution(
            @PathVariable String projectId,
            @PathVariable String testCaseId,
            @RequestBody(required = false) ExecutionRequest request,
            @RequestParam(defaultValue = "false") boolean sync) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        ExecutionResponse response = executionService.startExecution(projectId, testCaseId, request, sync);
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    /**
     * Retrieves status and per-step results for a specific execution.
     */
    @GetMapping("/executions/{executionId}")
    public ResponseEntity<ExecutionResponse> getExecution(
            @PathVariable String projectId,
            @PathVariable String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        verifyExecutionBelongsToProject(projectId, executionId);
        ExecutionResponse response = executionService.getExecution(projectId, executionId);
        return ResponseEntity.ok(response);
    }

    /**
     * Retrieves child iterations belonging to a parent execution.
     */
    @GetMapping("/executions/{executionId}/iterations")
    public ResponseEntity<List<ExecutionResponse>> getExecutionIterations(
            @PathVariable String projectId,
            @PathVariable String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        verifyExecutionBelongsToProject(projectId, executionId);
        List<ExecutionResponse> response = executionService.getExecutionIterations(projectId, executionId);
        return ResponseEntity.ok(response);
    }

    /**
     * Bounded step revalidation and gap reconciliation endpoint (Phase 05 Domain 3 §3).
     * Enforces page_size between 1 and 200 (default 100).
     */
    @GetMapping({
            "/executions/{executionId}/sync",
            "/executions/{executionId}/steps"
    })
    public ResponseEntity<com.openautomate.dto.execution.ExecutionStepSyncResponseDto> syncExecutionSteps(
            @PathVariable String projectId,
            @PathVariable String executionId,
            @RequestParam(name = "since_sequence", defaultValue = "0") long sinceSequence,
            @RequestParam(name = "page_size", defaultValue = "100") int pageSize) {
        validateId(executionId, "execution ID");
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        verifyExecutionBelongsToProject(projectId, executionId);

        com.openautomate.dto.execution.ExecutionStepSyncResponseDto response =
                executionService.syncExecutionSteps(projectId, executionId, sinceSequence, pageSize);
        return ResponseEntity.ok(response);
    }

    /**
     * Resumes a paused execution (WAITING_FOR_USER), optionally attaching a modified file uploaded by the user.
     */
    @PostMapping("/executions/{executionId}/resume")
    public ResponseEntity<ExecutionResponse> resumeExecution(
            @PathVariable String projectId,
            @PathVariable String executionId,
            @RequestParam(value = "file", required = false) org.springframework.web.multipart.MultipartFile file) {
        validateId(executionId, "execution ID");
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        verifyExecutionBelongsToProject(projectId, executionId);
        ExecutionResponse response = executionService.resumeExecution(projectId, executionId, file);
        return ResponseEntity.ok(response);
    }

    /**
     * Cancels an in-flight or queued execution, or safely returns terminal status if already completed.
     */
    @PostMapping("/executions/{executionId}/cancel")
    public ResponseEntity<ExecutionResponse> cancelExecution(
            @PathVariable String projectId,
            @PathVariable String executionId,
            @RequestBody(required = false) com.openautomate.dto.execution.CancelExecutionRequest request) {
        validateId(executionId, "execution ID");
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        verifyExecutionBelongsToProject(projectId, executionId);

        String reason = request != null ? request.getReason() : null;
        ExecutionResponse response = executionService.cancelExecution(projectId, executionId, reason);

        if (response.getStatus() == com.openautomate.model.execution.ExecutionStatus.CANCEL_PENDING) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        }
        return ResponseEntity.ok(response);
    }

    /**
     * Lists execution history for the project, newest first.
     */
    @GetMapping("/executions")
    public ResponseEntity<List<ExecutionSummaryResponse>> listExecutions(
            @PathVariable String projectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        List<ExecutionSummaryResponse> response = executionService.listExecutions(projectId);
        return ResponseEntity.ok(response);
    }

    /**
     * Downloads or views the structured JSON execution report.
     */
    @GetMapping(value = "/executions/{executionId}/report.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Resource> getExecutionJsonReport(
            @PathVariable String projectId,
            @PathVariable String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        verifyExecutionBelongsToProject(projectId, executionId);
        Project project = getProjectOrThrow(projectId);
        Path projectPath = Paths.get(project.getPath());

        var execution = reportFilesystemService.getExecution(projectPath, projectId, executionId);
        boolean isTerminal = execution != null && execution.getStatus() != null &&
                (execution.getStatus() == ExecutionStatus.PASSED ||
                 execution.getStatus() == ExecutionStatus.FAILED ||
                 execution.getStatus() == ExecutionStatus.ERROR ||
                 execution.getStatus() == ExecutionStatus.CANCELLED);

        Resource resource = isTerminal ? null : storageService.loadExecutionArtifact(projectPath, projectId, executionId, "report.json");
        if (resource == null || !resource.exists()) {
            String json = reportExporter.exportExecutionToJson(execution);
            storageService.storeExecutionArtifact(projectPath, projectId, executionId, "report.json", json.getBytes(StandardCharsets.UTF_8));
            resource = new ByteArrayResource(json.getBytes(StandardCharsets.UTF_8));
        }

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"execution-" + executionId + ".json\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(resource);
    }

    /**
     * Downloads or views the standalone HTML execution report.
     */
    @GetMapping(value = "/executions/{executionId}/report.html", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<Resource> getExecutionHtmlReport(
            @PathVariable String projectId,
            @PathVariable String executionId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.EXECUTION_READ);
        verifyExecutionBelongsToProject(projectId, executionId);
        Project project = getProjectOrThrow(projectId);
        Path projectPath = Paths.get(project.getPath());

        var execution = reportFilesystemService.getExecution(projectPath, projectId, executionId);
        boolean isTerminal = execution != null && execution.getStatus() != null &&
                (execution.getStatus() == ExecutionStatus.PASSED ||
                 execution.getStatus() == ExecutionStatus.FAILED ||
                 execution.getStatus() == ExecutionStatus.ERROR ||
                 execution.getStatus() == ExecutionStatus.CANCELLED);

        Resource resource = isTerminal ? null : storageService.loadExecutionArtifact(projectPath, projectId, executionId, "report.html");
        if (resource == null || !resource.exists()) {
            String html = reportExporter.exportExecutionToHtml(execution);
            storageService.storeExecutionArtifact(projectPath, projectId, executionId, "report.html", html.getBytes(StandardCharsets.UTF_8));
            resource = new ByteArrayResource(html.getBytes(StandardCharsets.UTF_8));
        }

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"execution-" + executionId + ".html\"")
                .contentType(MediaType.TEXT_HTML)
                .body(resource);
    }

    /**
     * Retrieves an execution screenshot image artifact.
     * Supports both /artifacts/screenshots/{filename} and direct /screenshots/{filename}.
     */
    @GetMapping({
            "/executions/{executionId}/artifacts/screenshots/{filename:.+}",
            "/executions/{executionId}/screenshots/{filename:.+}",
            "/executions/{executionId}/artifacts/videos/{filename:.+}",
            "/executions/{executionId}/videos/{filename:.+}",
            "/executions/{executionId}/artifacts/logs/{filename:.+}",
            "/executions/{executionId}/logs/{filename:.+}",
            "/executions/{executionId}/artifacts/{filename:.+}"
    })
    public ResponseEntity<Resource> getScreenshotArtifact(
            @PathVariable String projectId,
            @PathVariable String executionId,
            @PathVariable String filename) {
        validateId(executionId, "execution ID");
        String cleanFilename = filename;
        if (cleanFilename != null) {
            if (cleanFilename.startsWith("screenshots/")) {
                cleanFilename = cleanFilename.substring("screenshots/".length());
            } else if (cleanFilename.startsWith("artifacts/")) {
                cleanFilename = cleanFilename.substring("artifacts/".length());
            } else if (cleanFilename.startsWith("videos/")) {
                cleanFilename = cleanFilename.substring("videos/".length());
            } else if (cleanFilename.startsWith("logs/")) {
                cleanFilename = cleanFilename.substring("logs/".length());
            }
        }
        validateFilename(cleanFilename);

        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.ARTIFACT_READ);
        verifyExecutionBelongsToProject(projectId, executionId);

        Project project = getProjectOrThrow(projectId);
        Path projectPath = Paths.get(project.getPath());

        Resource resource = null;
        // 1. Try finding by artifactRepository to resolve exact storageKey
        if (artifactRepository != null) {
            List<ExecutionArtifactEntity> entities = artifactRepository.findByExecutionId(executionId);
            for (ExecutionArtifactEntity a : entities) {
                if (cleanFilename.equalsIgnoreCase(a.getFilename())
                        || cleanFilename.equalsIgnoreCase(a.getStorageKey())
                        || (a.getStorageKey() != null && a.getStorageKey().endsWith("/" + cleanFilename))
                        || cleanFilename.equalsIgnoreCase(a.getId())) {
                    if (a.getStorageKey() != null) {
                        resource = storageService.loadExecutionArtifact(projectPath, projectId, executionId, a.getStorageKey());
                        if (resource != null && resource.exists()) {
                            break;
                        }
                    }
                }
            }
        }

        // 2. Fallbacks
        if (resource == null || !resource.exists()) {
            resource = storageService.loadExecutionArtifact(projectPath, projectId, executionId, "screenshots/" + cleanFilename);
        }
        if (resource == null || !resource.exists()) {
            resource = storageService.loadExecutionArtifact(projectPath, projectId, executionId, "videos/" + cleanFilename);
        }
        if (resource == null || !resource.exists()) {
            resource = storageService.loadExecutionArtifact(projectPath, projectId, executionId, "logs/" + cleanFilename);
        }
        if (resource == null || !resource.exists()) {
            resource = storageService.loadExecutionArtifact(projectPath, projectId, executionId, "artifacts/" + cleanFilename);
        }
        if (resource == null || !resource.exists()) {
            resource = storageService.loadExecutionArtifact(projectPath, projectId, executionId, cleanFilename);
        }

        if (resource == null || !resource.exists()) {
            // Verify if execution itself exists to return appropriate ExecutionNotFoundException
            reportFilesystemService.getExecution(projectPath, projectId, executionId);
            log.warn("Screenshot artifact not found on filesystem: project={}, execution={}, file={}", projectId, executionId, cleanFilename);
            return ResponseEntity.notFound().build();
        }

        log.debug("Serving execution screenshot: project={}, execution={}, file={}", projectId, executionId, cleanFilename);
        MediaType mediaType = MediaType.IMAGE_PNG;
        if (cleanFilename.toLowerCase().endsWith(".jpg") || cleanFilename.toLowerCase().endsWith(".jpeg")) {
            mediaType = MediaType.IMAGE_JPEG;
        } else if (cleanFilename.toLowerCase().endsWith(".webp")) {
            mediaType = MediaType.parseMediaType("image/webp");
        } else if (cleanFilename.toLowerCase().endsWith(".webm")) {
            mediaType = MediaType.parseMediaType("video/webm");
        } else if (cleanFilename.toLowerCase().endsWith(".mp4")) {
            mediaType = MediaType.parseMediaType("video/mp4");
        } else if (cleanFilename.toLowerCase().endsWith(".log") || cleanFilename.toLowerCase().endsWith(".txt")) {
            mediaType = MediaType.TEXT_PLAIN;
        } else if (cleanFilename.toLowerCase().endsWith(".json")) {
            mediaType = MediaType.APPLICATION_JSON;
        }

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + cleanFilename + "\"")
                .contentType(mediaType)
                .body(resource);
    }

    /**
     * Downloads a Playwright trace archive artifact.
     * Supports /artifacts/traces/{filename}, /traces/{filename},
     * as well as default /artifacts/traces and /traces (defaulting filename to trace.zip).
     */
    @GetMapping({
            "/executions/{executionId}/artifacts/traces",
            "/executions/{executionId}/traces",
            "/executions/{executionId}/artifacts/traces/{filename:.+}",
            "/executions/{executionId}/traces/{filename:.+}"
    })
    public ResponseEntity<Resource> getTraceArtifact(
            @PathVariable String projectId,
            @PathVariable String executionId,
            @PathVariable(required = false) String filename) {
        validateId(executionId, "execution ID");
        String targetFilename = (filename == null || filename.isBlank()) ? "trace.zip" : filename;
        String cleanFilename = targetFilename.startsWith("traces/")
                ? targetFilename.substring("traces/".length())
                : targetFilename;
        validateFilename(cleanFilename);

        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.ARTIFACT_READ);
        verifyExecutionBelongsToProject(projectId, executionId);

        Project project = getProjectOrThrow(projectId);
        Path projectPath = Paths.get(project.getPath());

        Resource resource = storageService.loadExecutionArtifact(projectPath, projectId, executionId, "traces/" + cleanFilename);
        if (resource == null || !resource.exists()) {
            // Verify if execution itself exists to return appropriate ExecutionNotFoundException
            reportFilesystemService.getExecution(projectPath, projectId, executionId);
            log.warn("Trace artifact not found on filesystem: project={}, execution={}, file=traces/{}", projectId, executionId, cleanFilename);
            return ResponseEntity.notFound().build();
        }

        String downloadFilename = cleanFilename.endsWith(".zip") ? cleanFilename : cleanFilename + ".zip";
        ContentDisposition contentDisposition = ContentDisposition.attachment()
                .filename(downloadFilename)
                .build();

        log.debug("Serving execution trace: project={}, execution={}, file={}", projectId, executionId, cleanFilename);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition.toString())
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(resource);
    }

    /**
     * Lists all registered persistent execution artifacts for an execution with checksums, MIME types, and verification status.
     */
    @GetMapping("/executions/{executionId}/artifacts")
    public ResponseEntity<List<ExecutionArtifactResponse>> listExecutionArtifacts(
            @PathVariable String projectId,
            @PathVariable String executionId) {
        validateId(executionId, "execution ID");
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.ARTIFACT_READ);
        verifyExecutionBelongsToProject(projectId, executionId);

        Project project = getProjectOrThrow(projectId);
        Path projectPath = Paths.get(project.getPath());

        // Verify execution exists
        reportFilesystemService.getExecution(projectPath, projectId, executionId);

        List<ExecutionArtifactResponse> responses = new ArrayList<>();
        if (artifactRepository != null) {
            List<ExecutionArtifactEntity> entities = artifactRepository.findByExecutionId(executionId);
            for (ExecutionArtifactEntity entity : entities) {
                responses.add(toArtifactResponse(entity, projectPath, projectId, executionId));
            }
        }
        return ResponseEntity.ok(responses);
    }

    public record VideoLocalReferenceRequest(
            @jakarta.validation.constraints.Size(max = 1024, message = "Local reference path must not exceed 1024 characters")
            String localReferencePath
    ) {}

    /**
     * Deletes a recorded video file from server storage to conserve disk space,
     * while preserving the artifact metadata record and any saved local reference path.
     */
    @DeleteMapping("/executions/{executionId}/artifacts/videos/{filename:.+}")
    public ResponseEntity<ExecutionArtifactResponse> deleteExecutionVideo(
            @PathVariable String projectId,
            @PathVariable String executionId,
            @PathVariable String filename) {
        validateId(executionId, "execution ID");
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        verifyExecutionBelongsToProject(projectId, executionId);

        String cleanFilename = sanitizeVideoFilename(filename);
        Project project = getProjectOrThrow(projectId);
        Path projectPath = Paths.get(project.getPath());
        reportFilesystemService.getExecution(projectPath, projectId, executionId);

        ExecutionArtifactEntity entity = findOrCreateVideoArtifactEntity(executionId, cleanFilename);
        String storageKey = entity.getStorageKey() != null && !entity.getStorageKey().isBlank()
                ? entity.getStorageKey()
                : "videos/" + cleanFilename;
        storageService.deleteExecutionArtifact(projectPath, projectId, executionId, storageKey);
        if (!("videos/" + cleanFilename).equals(storageKey)) {
            storageService.deleteExecutionArtifact(projectPath, projectId, executionId, "videos/" + cleanFilename);
        }

        entity.setDeletedAt(java.time.Instant.now());
        entity.setDeletionReason("USER_DELETED");
        entity.setUploadStatus("DELETED");
        if (artifactRepository != null) {
            entity = artifactRepository.save(entity);
        }
        return ResponseEntity.ok(toArtifactResponse(entity, projectPath, projectId, executionId));
    }

    /**
     * Stores or updates the user's local storage reference path for a recorded execution video.
     */
    @PutMapping("/executions/{executionId}/artifacts/videos/{filename:.+}/local-reference")
    public ResponseEntity<ExecutionArtifactResponse> updateVideoLocalReference(
            @PathVariable String projectId,
            @PathVariable String executionId,
            @PathVariable String filename,
            @jakarta.validation.Valid @RequestBody VideoLocalReferenceRequest request) {
        validateId(executionId, "execution ID");
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_EXECUTE);
        verifyExecutionBelongsToProject(projectId, executionId);

        String cleanFilename = sanitizeVideoFilename(filename);
        Project project = getProjectOrThrow(projectId);
        Path projectPath = Paths.get(project.getPath());
        reportFilesystemService.getExecution(projectPath, projectId, executionId);

        ExecutionArtifactEntity entity = findOrCreateVideoArtifactEntity(executionId, cleanFilename);
        String trimmed = request != null && request.localReferencePath() != null
                ? request.localReferencePath().trim()
                : "";
        entity.setLocalReferencePath(trimmed.isEmpty() ? null : trimmed);
        if (artifactRepository != null) {
            entity = artifactRepository.save(entity);
        }
        return ResponseEntity.ok(toArtifactResponse(entity, projectPath, projectId, executionId));
    }

    private String sanitizeVideoFilename(String filename) {
        String clean = filename != null ? filename.replace('\\', '/') : "video.webm";
        if (clean.startsWith("videos/")) {
            clean = clean.substring("videos/".length());
        }
        if (clean.isBlank() || clean.contains("..") || clean.contains("/")) {
            throw new IllegalArgumentException("Invalid video filename");
        }
        return clean;
    }

    private ExecutionArtifactEntity findOrCreateVideoArtifactEntity(String executionId, String cleanFilename) {
        if (artifactRepository != null) {
            Optional<ExecutionArtifactEntity> existing = artifactRepository.findByExecutionIdAndFilename(executionId, cleanFilename);
            if (existing.isPresent()) {
                return existing.get();
            }
        }
        ExecutionArtifactEntity entity = new ExecutionArtifactEntity();
        entity.setId("vid-" + java.util.UUID.randomUUID());
        if (executionRepository != null) {
            executionRepository.findById(executionId).ifPresent(entity::setExecution);
        }
        entity.setArtifactType("VIDEO");
        entity.setFilename(cleanFilename);
        entity.setStorageKey("videos/" + cleanFilename);
        entity.setContentType("video/webm");
        entity.setFileSizeBytes(0L);
        entity.setCapturedAt(java.time.Instant.now());
        entity.setUploadedAt(java.time.Instant.now());
        return entity;
    }

    private ExecutionArtifactResponse toArtifactResponse(
            ExecutionArtifactEntity entity, Path projectPath, String projectId, String executionId) {
        boolean existsOnDisk = entity.getDeletedAt() == null
                && storageService.executionArtifactExists(projectPath, projectId, executionId, entity.getStorageKey());
        Boolean integrityValid = null;
        if (existsOnDisk && entity.getSha256Hash() != null) {
            integrityValid = storageService.verifyArtifactIntegrity(
                    projectPath, projectId, executionId, entity.getStorageKey(), entity.getSha256Hash());
        }
        ExecutionArtifactResponse resp = new ExecutionArtifactResponse(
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
        resp.setInvocationId(entity.getInvocationId());
        resp.setLocalReferencePath(entity.getLocalReferencePath());
        resp.setDeletedAt(entity.getDeletedAt());
        resp.setDeletionReason(entity.getDeletionReason());
        if ("VIDEO".equalsIgnoreCase(entity.getArtifactType()) && entity.getCapturedAt() != null) {
            resp.setRetentionExpiresAt(entity.getCapturedAt().plus(
                    com.openautomate.service.storage.VideoRetentionCleanupTask.DEFAULT_VIDEO_RETENTION_DAYS,
                    java.time.temporal.ChronoUnit.DAYS));
        }
        return resp;
    }

    private void verifyExecutionBelongsToProject(String projectId, String executionId) {
        if (executionRepository != null) {
            executionRepository.findById(executionId).ifPresent(entity -> {
                if (entity.getProject() != null && !entity.getProject().getId().equals(projectId)) {
                    securityService.verifyResourceBelongsToProject(entity.getProject().getId(), projectId, "Execution", executionId);
                }
            });
        }
    }

    private Project getProjectOrThrow(String projectId) {
        return projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
    }

    private void validateId(String id, String fieldName) {
        if (id == null || !SAFE_ID_PATTERN.matcher(id).matches()) {
            throw new IllegalArgumentException("Invalid " + fieldName + ": " + id);
        }
    }

    private void validateFilename(String filename) {
        if (filename == null || !SAFE_FILENAME_PATTERN.matcher(filename).matches() || filename.contains("..")) {
            throw new IllegalArgumentException("Invalid artifact filename: " + filename);
        }
    }
}
