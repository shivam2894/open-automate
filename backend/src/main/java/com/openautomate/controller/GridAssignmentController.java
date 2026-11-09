package com.openautomate.controller;

import com.openautomate.dto.grid.*;
import com.openautomate.security.GridWorkerPrincipal;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.grid.GridArtifactService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Controller handling worker assignment polling, acknowledgment, lease extension (heartbeat),
 * and rejection.
 * Requires ROLE_GRID_WORKER authenticated via Session Token (owk_sess_...).
 */
@RestController
@RequestMapping("/api/v1/grid/workers/{workerId}/assignments")
public class GridAssignmentController {

    private static final Logger log = LoggerFactory.getLogger(GridAssignmentController.class);

    private final ExecutionDispatchService dispatchService;
    private final GridArtifactService artifactService;
    private final com.openautomate.service.grid.CanonicalExecutionCoordinationService coordinationService;

    public GridAssignmentController(ExecutionDispatchService dispatchService,
                                  GridArtifactService artifactService,
                                  @org.springframework.beans.factory.annotation.Autowired(required = false)
                                  com.openautomate.service.grid.CanonicalExecutionCoordinationService coordinationService) {
        this.dispatchService = dispatchService;
        this.artifactService = artifactService;
        this.coordinationService = coordinationService;
    }

    /**
     * Polls the dispatch queue and atomically claims the highest-priority eligible execution task
     * using PostgreSQL SELECT ... FOR UPDATE SKIP LOCKED.
     */
    @PostMapping("/poll")
    public ResponseEntity<WorkerAssignmentPollResponseDto> pollAssignments(
            @PathVariable String workerId,
            @Valid @RequestBody(required = false) WorkerAssignmentPollRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null && request != null) {
            incarnationId = request.getWorkerIncarnationId();
        }

        if (incarnationId == null || incarnationId.isBlank()) {
            throw new IllegalArgumentException("workerIncarnationId must be provided");
        }

        if (request != null && request.getWorkerIncarnationId() != null
                && !request.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }

        WorkerAssignmentPollResponseDto response = dispatchService.pollAndClaimAssignment(
                workerId,
                incarnationId,
                request
        );

        return ResponseEntity.ok(response);
    }

    /**
     * Acknowledges an assigned execution task from an active worker incarnation.
     */
    @PostMapping("/{assignmentId}/ack")
    public ResponseEntity<AssignmentAckResponseDto> acknowledgeAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentAckRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null) {
            incarnationId = request.getWorkerIncarnationId();
        }

        if (!incarnationId.equals(request.getWorkerIncarnationId())) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }

        AssignmentAckResponseDto response = dispatchService.acknowledgeAssignment(
                workerId,
                incarnationId,
                assignmentId,
                request
        );

        return ResponseEntity.ok(response);
    }

    /**
     * Confirms the start of execution after the worker has initialized its browser and context,
     * immediately before commencing external browser interactions (Step 1).
     * Strictly conforms to Phase 06 Revision 06M (§4.2, §4.3).
     */
    @PostMapping("/{assignmentId}/start")
    public ResponseEntity<AssignmentStartResponseDto> startAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentStartRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null) {
            incarnationId = request.getWorkerIncarnationId();
        }

        if (!incarnationId.equals(request.getWorkerIncarnationId())) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }

        String correlationId = request.getCorrelationId() != null && !request.getCorrelationId().isBlank()
                ? request.getCorrelationId()
                : java.util.UUID.randomUUID().toString();

        boolean confirmed = false;
        if (coordinationService != null) {
            confirmed = coordinationService.confirmExecutionStart(
                    correlationId,
                    request.getExecutionId(),
                    assignmentId,
                    workerId,
                    incarnationId,
                    request.getClaimGeneration()
            );
        }

        AssignmentStartResponseDto response = new AssignmentStartResponseDto();
        response.setConfirmed(confirmed);
        response.setCorrelationId(correlationId);
        response.setExecutionId(request.getExecutionId());
        response.setAssignmentId(assignmentId);
        response.setStartedAt(java.time.Instant.now());
        response.setMessage(confirmed ? "Execution start confirmed" : "Start confirmation rejected (stale worker or invalid assignment)");

        if (!confirmed) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
        return ResponseEntity.ok(response);
    }

    /**
     * Extends the claim lease of an actively executing assignment (claim heartbeat).
     */
    @PostMapping("/{assignmentId}/heartbeat")
    public ResponseEntity<AssignmentHeartbeatResponseDto> heartbeatAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentHeartbeatRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null) {
            incarnationId = request.getWorkerIncarnationId();
        }

        if (!incarnationId.equals(request.getWorkerIncarnationId())) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }

        AssignmentHeartbeatResponseDto response = dispatchService.renewAssignmentLease(
                workerId,
                incarnationId,
                assignmentId,
                request
        );

        return ResponseEntity.ok(response);
    }

    /**
     * Rejects an assigned task (e.g., unsupported browser or local resource exhaustion).
     */
    @PostMapping("/{assignmentId}/reject")
    public ResponseEntity<AssignmentRejectResponseDto> rejectAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentRejectRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null) {
            incarnationId = request.getWorkerIncarnationId();
        }

        if (!incarnationId.equals(request.getWorkerIncarnationId())) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }

        AssignmentRejectResponseDto response = dispatchService.rejectAssignment(
                workerId,
                incarnationId,
                assignmentId,
                request
        );

        return ResponseEntity.ok(response);
    }

    /**
     * Reports step execution progress from an executing worker.
     */
    @PostMapping("/{assignmentId}/progress")
    public ResponseEntity<AssignmentProgressResponseDto> reportProgress(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentProgressRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null) {
            incarnationId = request.getWorkerIncarnationId();
        }

        if (!incarnationId.equals(request.getWorkerIncarnationId())) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }

        AssignmentProgressResponseDto response = dispatchService.recordAssignmentProgress(
                workerId,
                incarnationId,
                assignmentId,
                request
        );

        return ResponseEntity.ok(response);
    }

    /**
     * Finalizes execution completion from a worker, enforcing claim generation fencing.
     */
    @PostMapping("/{assignmentId}/complete")
    public ResponseEntity<AssignmentCompleteResponseDto> completeAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentCompleteRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null) {
            incarnationId = request.getWorkerIncarnationId();
        }

        if (!incarnationId.equals(request.getWorkerIncarnationId())) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }

        AssignmentCompleteResponseDto response = dispatchService.completeAssignment(
                workerId,
                incarnationId,
                assignmentId,
                request
        );

        return ResponseEntity.ok(response);
    }

    /**
     * Streams and persists an execution artifact (trace, screenshot, console log) from a remote execution worker.
     * Enforces token validation, post-completion grace period, claim generation fencing, and upload idempotency.
     */
    @PostMapping(value = "/{assignmentId}/artifacts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ArtifactUploadResponseDto> uploadArtifact(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @RequestParam("file") MultipartFile file,
            @RequestHeader(value = "X-Artifact-Upload-Token", required = false) String tokenHeader,
            @RequestParam(value = "artifactUploadToken", required = false) String tokenParam,
            @RequestParam(value = "artifactType", required = false, defaultValue = "OTHER") String artifactType,
            @RequestParam(value = "idempotencyKey", required = false) String idempotencyKey,
            @RequestParam(value = "sha256", required = false) String sha256,
            @RequestParam(value = "stepIndex", required = false) Integer stepIndex,
            @RequestParam(value = "dataIterationIndex", required = false) Integer dataIterationIndex,
            @RequestParam(value = "phase", required = false) String phase,
            @AuthenticationPrincipal GridWorkerPrincipal principal) throws IOException {

        validateWorkerIdentity(principal, workerId);

        String uploadToken = (tokenHeader != null && !tokenHeader.isBlank()) ? tokenHeader : tokenParam;
        if (uploadToken == null || uploadToken.isBlank()) {
            throw new AccessDeniedException("Artifact upload token must be provided via X-Artifact-Upload-Token header or artifactUploadToken parameter");
        }

        if (file.isEmpty()) {
            throw new IllegalArgumentException("Artifact file stream cannot be empty");
        }

        ArtifactUploadResponseDto response = artifactService.uploadArtifact(
                workerId,
                principal.getWorkerIncarnationId(),
                assignmentId,
                uploadToken,
                artifactType,
                idempotencyKey,
                file.getOriginalFilename(),
                sha256,
                stepIndex,
                dataIterationIndex,
                phase,
                file.getInputStream()
        );

        if (response.isIdempotentRetry()) {
            return ResponseEntity.ok(response);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    private void validateWorkerIdentity(GridWorkerPrincipal principal, String workerId) {
        if (principal == null || !principal.getWorkerId().equalsIgnoreCase(workerId)) {
            log.warn("Access denied: authenticated principal '{}' attempted assignment operation for workerId '{}'",
                    principal != null ? principal.getWorkerId() : "null", workerId);
            throw new AccessDeniedException("Authenticated worker identity does not match requested workerId");
        }
    }
}

