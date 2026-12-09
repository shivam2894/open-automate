package com.openautomate.service.grid;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.grid.ArtifactUploadResponseDto;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.exception.PayloadTooLargeException;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.exception.UnprocessableEntityException;
import com.openautomate.exception.UploadTokenExpiredException;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.ScreenshotPhase;
import com.openautomate.model.execution.TraceCaptureStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.storage.StoredArtifactMetadata;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.StepExecutionResultJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.service.storage.ArtifactStorageService;
import com.openautomate.util.BoundedInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Service orchestrating secure streaming artifact uploads from distributed Grid Workers.
 * Enforces assignment-bound token validation, 5-minute post-completion grace period,
 * claim-generation fencing, bounded memory streaming, and database-level idempotency.
 */
@Service
public class GridArtifactService {

    private static final Logger log = LoggerFactory.getLogger(GridArtifactService.class);
    private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]{1,255}$");

    private final ExecutionJpaRepository executionRepository;
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionArtifactJpaRepository artifactRepository;
    private final ArtifactStorageService storageService;
    private final OpenAutomateProperties properties;
    private final StepExecutionResultJpaRepository stepResultRepository;

    public GridArtifactService(ExecutionJpaRepository executionRepository,
                               ExecutionWorkerAssignmentJpaRepository assignmentRepository,
                               ExecutionArtifactJpaRepository artifactRepository,
                               ArtifactStorageService storageService,
                               OpenAutomateProperties properties) {
        this(executionRepository, assignmentRepository, artifactRepository, storageService, properties, null);
    }

    @Autowired
    public GridArtifactService(ExecutionJpaRepository executionRepository,
                               ExecutionWorkerAssignmentJpaRepository assignmentRepository,
                               ExecutionArtifactJpaRepository artifactRepository,
                               ArtifactStorageService storageService,
                               OpenAutomateProperties properties,
                               StepExecutionResultJpaRepository stepResultRepository) {
        this.executionRepository = executionRepository;
        this.assignmentRepository = assignmentRepository;
        this.artifactRepository = artifactRepository;
        this.storageService = storageService;
        this.properties = properties;
        this.stepResultRepository = stepResultRepository;
    }

    /**
     * Streams and persists an execution artifact uploaded by a remote execution worker.
     */
    @Transactional
    public ArtifactUploadResponseDto uploadArtifact(String workerId,
                                                    String workerIncarnationId,
                                                    String assignmentId,
                                                    String artifactUploadToken,
                                                    String artifactType,
                                                    String idempotencyKey,
                                                    String originalFilename,
                                                    String expectedSha256,
                                                    Integer stepIndex,
                                                    Integer dataIterationIndex,
                                                    String phase,
                                                    InputStream stream) {
        return uploadArtifact(workerId, workerIncarnationId, assignmentId, artifactUploadToken,
                artifactType, idempotencyKey, originalFilename, expectedSha256,
                stepIndex, dataIterationIndex, phase, null, stream);
    }

    /**
     * Streams and persists an execution artifact uploaded by a remote execution worker,
     * preserving optional invocationId correlation.
     */
    @Transactional
    public ArtifactUploadResponseDto uploadArtifact(String workerId,
                                                    String workerIncarnationId,
                                                    String assignmentId,
                                                    String artifactUploadToken,
                                                    String artifactType,
                                                    String idempotencyKey,
                                                    String originalFilename,
                                                    String expectedSha256,
                                                    Integer stepIndex,
                                                    Integer dataIterationIndex,
                                                    String phase,
                                                    String invocationId,
                                                    InputStream stream) {
        if (artifactUploadToken == null || artifactUploadToken.isBlank()) {
            throw new AccessDeniedException("Artifact upload token is required.");
        }

        // 1. Validate Assignment Existence and Worker Ownership
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Assignment not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(workerIncarnationId)) {
            log.warn("Artifact upload rejected: worker [{}:{}] does not match assignment owner [{}:{}]",
                    workerId, workerIncarnationId, assignment.getWorkerId(), assignment.getWorkerIncarnationId());
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        if (assignment.isUploadTokenRevoked()) {
            log.warn("Artifact upload rejected: upload token for assignment [{}] is revoked.", assignmentId);
            throw new AccessDeniedException("Artifact upload token has been revoked.");
        }

        // 2. Validate Token Hash (Constant-Time)
        String presentedHash = computeSha256Hex(artifactUploadToken);
        if (assignment.getUploadTokenHash() == null ||
                !MessageDigest.isEqual(presentedHash.getBytes(StandardCharsets.UTF_8),
                        assignment.getUploadTokenHash().getBytes(StandardCharsets.UTF_8))) {
            log.warn("Artifact upload rejected: token hash mismatch for assignment [{}]", assignmentId);
            throw new AccessDeniedException("Invalid artifact upload token.");
        }

        // 3. Validate Token Expiry (including 5-minute post-completion grace period)
        Instant now = Instant.now();
        if (assignment.getUploadTokenExpiresAt() != null && now.isAfter(assignment.getUploadTokenExpiresAt())) {
            log.warn("Artifact upload rejected: upload token for assignment [{}] expired at {} (now: {})",
                    assignmentId, assignment.getUploadTokenExpiresAt(), now);
            throw new UploadTokenExpiredException("Artifact upload token expired at " + assignment.getUploadTokenExpiresAt());
        }

        // 4. Validate Assignment Lifecycle State
        AssignmentStatus status = assignment.getStatus();
        if (status != AssignmentStatus.ASSIGNED && status != AssignmentStatus.RUNNING &&
                status != AssignmentStatus.COMPLETED && status != AssignmentStatus.FAILED &&
                status != AssignmentStatus.CANCELLED) {
            log.warn("Artifact upload rejected: assignment [{}] is in disallowed state {}", assignmentId, status);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Assignment is not in an upload-eligible state: " + status);
        }

        // 5. Pessimistic Row Lock on Execution & Claim Generation Fencing
        ExecutionEntity execution = executionRepository.findByIdForUpdate(assignment.getExecutionId())
                .orElseThrow(() -> new ExecutionNotFoundException(assignment.getExecutionId()));

        if (execution.getClaimGeneration() != assignment.getClaimGeneration()) {
            log.warn("Artifact upload fenced: assignment generation {} is stale vs current generation {}.",
                    assignment.getClaimGeneration(), execution.getClaimGeneration());
            throw new StaleWorkerFencedException("Worker claim generation " + assignment.getClaimGeneration() +
                    " is fenced by current generation " + execution.getClaimGeneration());
        }

        // 6. Normalize Artifact Type and Idempotency Key
        String normType = (artifactType != null && !artifactType.isBlank())
                ? artifactType.trim().toUpperCase()
                : "OTHER";

        int iteration = (dataIterationIndex != null && dataIterationIndex > 0)
                ? dataIterationIndex
                : (execution.getDataIterationIndex() != null ? execution.getDataIterationIndex() : 1);

        String effectiveIdempotencyKey = resolveIdempotencyKey(normType, idempotencyKey, stepIndex, iteration, phase, originalFilename);

        // 7. Check Idempotency before streaming
        Optional<ExecutionArtifactEntity> existingOpt = artifactRepository.findByExecutionIdAndClaimGenerationAndIdempotencyKey(
                execution.getId(), assignment.getClaimGeneration(), effectiveIdempotencyKey);

        if (existingOpt.isPresent()) {
            ExecutionArtifactEntity existing = existingOpt.get();
            if (expectedSha256 != null && !expectedSha256.isBlank()) {
                if (!expectedSha256.equalsIgnoreCase(existing.getSha256Hash())) {
                    log.warn("Conflicting duplicate artifact for execution [{}] key [{}]: existing SHA {} vs incoming SHA {}",
                            execution.getId(), effectiveIdempotencyKey, existing.getSha256Hash(), expectedSha256);
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Conflicting duplicate artifact for idempotency key: " + effectiveIdempotencyKey);
                }
            } else if (stream != null) {
                // Verify incoming stream hash against existing artifact hash
                try {
                    MessageDigest digest = MessageDigest.getInstance("SHA-256");
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = stream.read(buffer)) != -1) {
                        digest.update(buffer, 0, read);
                    }
                    StringBuilder hex = new StringBuilder();
                    for (byte b : digest.digest()) {
                        hex.append(String.format("%02x", b));
                    }
                    String incomingSha = hex.toString();
                    if (!incomingSha.equalsIgnoreCase(existing.getSha256Hash())) {
                        log.warn("Conflicting duplicate artifact for execution [{}] key [{}]: existing SHA {} vs stream SHA {}",
                                execution.getId(), effectiveIdempotencyKey, existing.getSha256Hash(), incomingSha);
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "Conflicting duplicate artifact for idempotency key: " + effectiveIdempotencyKey);
                    }
                } catch (ResponseStatusException rse) {
                    throw rse;
                } catch (Exception ex) {
                    log.warn("Error verifying incoming stream digest against existing artifact: {}", ex.getMessage());
                }
            }
            log.info("Idempotent artifact upload retry accepted for execution [{}] key [{}]", execution.getId(), effectiveIdempotencyKey);
            return new ArtifactUploadResponseDto(
                    existing.getId(),
                    execution.getId(),
                    assignmentId,
                    existing.getArtifactType(),
                    existing.getFilename(),
                    existing.getFileSizeBytes(),
                    existing.getSha256Hash(),
                    existing.getUploadStatus(),
                    true
            );
        }

        // 8. Determine Size Limits and Storage Key
        long maxSizeBytes = resolveMaxSizeBytes(normType);
        String safeStorageKey = resolveStorageKey(normType, stepIndex, iteration, phase, originalFilename);

        Path projectPath = execution.getProject() != null && execution.getProject().getFilesystemPath() != null
                ? Paths.get(execution.getProject().getFilesystemPath())
                : null;
        String projectId = execution.getProject() != null ? execution.getProject().getId() : null;

        // 9. Stream Bounded Input to Storage
        BoundedInputStream boundedStream = new BoundedInputStream(stream, maxSizeBytes);
        StoredArtifactMetadata storedMeta;
        try {
            storedMeta = storageService.storeArtifact(projectPath, projectId, execution.getId(), safeStorageKey, boundedStream);
        } catch (PayloadTooLargeException ptle) {
            log.warn("Artifact upload exceeded size limit for execution [{}] type [{}]: {}", execution.getId(), normType, ptle.getMessage());
            throw ptle;
        } catch (Exception ex) {
            log.error("Failed to store artifact for execution [{}] key [{}]: {}", execution.getId(), safeStorageKey, ex.getMessage(), ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Storage write failure: " + ex.getMessage());
        }

        // 10. Verify SHA-256 Checksum if provided by worker
        if (expectedSha256 != null && !expectedSha256.isBlank()) {
            if (!expectedSha256.equalsIgnoreCase(storedMeta.getSha256Hash())) {
                log.warn("Checksum mismatch for artifact [{}] in execution [{}]: expected {} but computed {}",
                        safeStorageKey, execution.getId(), expectedSha256, storedMeta.getSha256Hash());
                storageService.deleteExecutionArtifact(projectPath, projectId, execution.getId(), safeStorageKey);
                throw new UnprocessableEntityException("SHA-256 checksum mismatch: expected " + expectedSha256 + " but computed " + storedMeta.getSha256Hash());
            }
        }

        // 11. Persist Artifact Metadata Entity in PostgreSQL
        String safeFilename = sanitizeFilename(originalFilename, storedMeta.getFilename());
        ExecutionArtifactEntity entity = new ExecutionArtifactEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setExecution(execution);
        entity.setAssignmentId(assignmentId);
        entity.setWorkerId(workerId);
        entity.setWorkerIncarnationId(workerIncarnationId);
        entity.setClaimGeneration(assignment.getClaimGeneration());
        entity.setDataIterationIndex(iteration);
        entity.setStepIndex(stepIndex);
        if (invocationId != null && !invocationId.isBlank()) {
            entity.setInvocationId(invocationId.trim());
        } else if (stepIndex != null && stepResultRepository != null) {
            stepResultRepository.findByExecutionIdAndClaimGenerationAndDataIterationIndexAndStepIndex(
                    execution.getId(), assignment.getClaimGeneration(), iteration, stepIndex)
                    .ifPresent(stepResult -> entity.setInvocationId(stepResult.getInvocationId()));
        }
        entity.setArtifactType(normType);
        entity.setFilename(safeFilename);
        entity.setStorageKey(safeStorageKey);
        entity.setContentType(storedMeta.getContentType());
        entity.setFileSizeBytes(storedMeta.getFileSizeBytes());
        entity.setSha256Hash(storedMeta.getSha256Hash());
        entity.setIdempotencyKey(effectiveIdempotencyKey);
        entity.setUploadStatus("COMPLETED");
        entity.setUploadedAt(Instant.now());
        entity.setCapturedAt(Instant.now());

        if ("TRACE".equalsIgnoreCase(normType)) {
            entity.setTraceCaptureStatus(TraceCaptureStatus.RECORDED);
        } else if ("STEP_FAILURE".equalsIgnoreCase(normType)) {
            entity.setScreenshotPhase(ScreenshotPhase.FAILURE);
        } else if ("STEP_BEFORE".equalsIgnoreCase(normType)) {
            entity.setScreenshotPhase(ScreenshotPhase.BEFORE_STEP);
        } else if ("STEP_AFTER".equalsIgnoreCase(normType)) {
            entity.setScreenshotPhase(ScreenshotPhase.AFTER_STEP);
        } else if (phase != null && !phase.isBlank()) {
            String normPhase = phase.trim().toUpperCase();
            if ("BEFORE".equals(normPhase) || "BEFORE_STEP".equals(normPhase)) {
                entity.setScreenshotPhase(ScreenshotPhase.BEFORE_STEP);
            } else if ("AFTER".equals(normPhase) || "AFTER_STEP".equals(normPhase)) {
                entity.setScreenshotPhase(ScreenshotPhase.AFTER_STEP);
            } else {
                try {
                    entity.setScreenshotPhase(ScreenshotPhase.valueOf(normPhase));
                } catch (Exception ignored) {}
            }
        }

        try {
            artifactRepository.save(entity);
        } catch (Exception ex) {
            log.error("Failed to persist artifact metadata in database; rolling back stored artifact at [{}]: {}",
                    safeStorageKey, ex.getMessage());
            try {
                storageService.deleteExecutionArtifact(projectPath, projectId, execution.getId(), safeStorageKey);
            } catch (Exception cleanupEx) {
                log.warn("Failed to delete stored artifact during rollback: {}", cleanupEx.getMessage());
            }
            throw ex;
        }

        log.info("Successfully persisted artifact [{}] (type: {}, size: {} bytes, sha256: {}) for execution [{}] (gen {})",
                entity.getId(), normType, storedMeta.getFileSizeBytes(), storedMeta.getSha256Hash(), execution.getId(), assignment.getClaimGeneration());

        return new ArtifactUploadResponseDto(
                entity.getId(),
                execution.getId(),
                assignmentId,
                normType,
                safeFilename,
                storedMeta.getFileSizeBytes(),
                storedMeta.getSha256Hash(),
                "COMPLETED",
                false
        );
    }

    private String resolveIdempotencyKey(String artifactType, String customKey, Integer stepIndex,
                                         int iteration, String phase, String originalFilename) {
        if (customKey != null && !customKey.isBlank()) {
            return customKey.trim();
        }
        return switch (artifactType) {
            case "TRACE" -> "trace";
            case "CONSOLE_LOG" -> "console-log";
            case "VIDEO" -> "video-" + (originalFilename != null ? sanitizeFilename(originalFilename, "video.webm") : "default");
            case "SCREENSHOT", "STEP_BEFORE", "STEP_AFTER", "STEP_FAILURE", "STEP_SCREENSHOT", "FULL_PAGE" ->
                    "screenshot-iter-" + iteration + "-step-" + (stepIndex != null ? stepIndex : 0) +
                    (phase != null && !phase.isBlank() ? "-" + phase.trim().toLowerCase() : "-" + artifactType.toLowerCase());
            case "DOWNLOAD" -> "download-iter-" + iteration + "-step-" + (stepIndex != null ? stepIndex : 0) + "-" +
                    (originalFilename != null ? sanitizeFilename(originalFilename, "file") : "default");
            default -> artifactType.toLowerCase() + "-" + (originalFilename != null ? sanitizeFilename(originalFilename, "artifact") : "default");
        };
    }

    private long resolveMaxSizeBytes(String artifactType) {
        if (properties.getGrid() == null) {
            return 100 * 1024 * 1024L;
        }
        return switch (artifactType) {
            case "TRACE", "VIDEO" -> properties.getGrid().getMaxTraceSizeBytes();
            case "SCREENSHOT", "STEP_BEFORE", "STEP_AFTER", "STEP_FAILURE", "STEP_SCREENSHOT", "FULL_PAGE" ->
                    properties.getGrid().getMaxScreenshotSizeBytes();
            case "CONSOLE_LOG" -> properties.getGrid().getMaxConsoleLogSizeBytes();
            default -> properties.getGrid().getMaxTraceSizeBytes();
        };
    }

    private String resolveStorageKey(String artifactType, Integer stepIndex, int iteration, String phase, String originalFilename) {
        String uuidSuffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        return switch (artifactType) {
            case "TRACE" -> "traces/trace.zip";
            case "CONSOLE_LOG" -> (originalFilename != null && originalFilename.endsWith(".json"))
                    ? "logs/" + sanitizeFilename(originalFilename, "console-logs.json")
                    : "logs/console.log";
            case "VIDEO" -> "videos/" + sanitizeFilename(originalFilename, "video.webm");
            case "SCREENSHOT", "STEP_BEFORE", "STEP_AFTER", "STEP_FAILURE", "STEP_SCREENSHOT", "FULL_PAGE" -> {
                String safePhase = (phase != null && !phase.isBlank()) ? phase.trim().toLowerCase() :
                        ("STEP_FAILURE".equalsIgnoreCase(artifactType) ? "failure"
                                : "STEP_BEFORE".equalsIgnoreCase(artifactType) ? "before"
                                : "STEP_AFTER".equalsIgnoreCase(artifactType) ? "after" : "step");
                yield "screenshots/iter_" + iteration + "_step_" + (stepIndex != null ? stepIndex : 0) + "_" + safePhase + "_" + uuidSuffix + ".png";
            }
            case "DOWNLOAD" -> "downloads/iter_" + iteration + "_step_" + (stepIndex != null ? stepIndex : 0) + "_" + uuidSuffix + "/" + sanitizeFilename(originalFilename, "download.bin");
            default -> "artifacts/" + uuidSuffix + "_" + sanitizeFilename(originalFilename, "artifact.bin");
        };
    }

    private String sanitizeFilename(String filename, String fallback) {
        if (filename == null || filename.isBlank()) {
            return fallback;
        }
        String cleaned = filename.replace("\\", "/");
        if (cleaned.contains("/")) {
            cleaned = cleaned.substring(cleaned.lastIndexOf('/') + 1);
        }
        cleaned = cleaned.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (cleaned.isBlank() || cleaned.equals(".") || cleaned.equals("..")) {
            return fallback;
        }
        return cleaned.length() > 255 ? cleaned.substring(0, 255) : cleaned;
    }

    private String computeSha256Hex(String input) {
        if (input == null) return "";
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
}
