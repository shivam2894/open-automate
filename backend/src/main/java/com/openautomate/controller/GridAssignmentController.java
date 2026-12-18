package com.openautomate.controller;

import com.openautomate.dto.grid.*;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.security.GridWorkerPrincipal;
import com.openautomate.service.ProjectFilesystemService;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.ResourceSecurityException;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.grid.GridArtifactService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Controller handling worker assignment polling, acknowledgment, lease
 * extension (heartbeat),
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
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionJpaRepository executionRepository;
    private final ExecutionDispatchQueueJpaRepository queueRepository;
    private final ProjectJpaRepository projectRepository;
    private final ProjectResourcePathValidator pathValidator;
    private final ProjectFilesystemService projectFilesystemService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.healing.HealingProposalService healingProposalService;

    public void setHealingProposalService(com.openautomate.service.healing.HealingProposalService healingProposalService) {
        this.healingProposalService = healingProposalService;
    }

    public GridAssignmentController(ExecutionDispatchService dispatchService,
            GridArtifactService artifactService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.grid.CanonicalExecutionCoordinationService coordinationService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ExecutionJpaRepository executionRepository,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ExecutionDispatchQueueJpaRepository queueRepository,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ProjectJpaRepository projectRepository,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ProjectResourcePathValidator pathValidator,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ProjectFilesystemService projectFilesystemService) {
        this.dispatchService = dispatchService;
        this.artifactService = artifactService;
        this.coordinationService = coordinationService;
        this.assignmentRepository = assignmentRepository;
        this.executionRepository = executionRepository;
        this.queueRepository = queueRepository;
        this.projectRepository = projectRepository;
        this.pathValidator = pathValidator != null ? pathValidator : new ProjectResourcePathValidator();
        this.projectFilesystemService = projectFilesystemService;
    }

    /**
     * Polls the dispatch queue and atomically claims the highest-priority eligible
     * execution task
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
                request);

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
                request);

        return ResponseEntity.ok(response);
    }

    /**
     * Confirms the start of execution after the worker has initialized its browser
     * and context,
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
                    request.getClaimGeneration());
        }

        AssignmentStartResponseDto response = new AssignmentStartResponseDto();
        response.setConfirmed(confirmed);
        response.setCorrelationId(correlationId);
        response.setExecutionId(request.getExecutionId());
        response.setAssignmentId(assignmentId);
        response.setStartedAt(java.time.Instant.now());
        response.setMessage(confirmed ? "Execution start confirmed"
                : "Start confirmation rejected (stale worker or invalid assignment)");

        if (!confirmed) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
        return ResponseEntity.ok(response);
    }

    /**
     * Extends the claim lease of an actively executing assignment (claim
     * heartbeat).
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
                request);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/{assignmentId}/pause")
    public ResponseEntity<AssignmentHeartbeatResponseDto> pauseAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentPauseRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null) {
            incarnationId = request.getWorkerIncarnationId();
        }
        if (!incarnationId.equals(request.getWorkerIncarnationId())) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }

        AssignmentHeartbeatResponseDto response = dispatchService.pauseAssignment(
                workerId,
                incarnationId,
                assignmentId,
                request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{assignmentId}/resume-file")
    public ResponseEntity<org.springframework.core.io.Resource> downloadResumeFile(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        validateWorkerIdentity(principal, workerId);
        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null || incarnationId.isBlank()) {
            throw new AccessDeniedException("Token incarnationId is required to fetch resume file");
        }

        ExecutionDispatchService.ResumeFilePayload payload = dispatchService.loadResumeFileForAssignment(
                workerId, incarnationId, assignmentId);

        return ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment().filename(payload.filename()).build().toString())
                .contentType(org.springframework.http.MediaType.parseMediaType(payload.contentType()))
                .body(payload.resource());
    }

    /**
     * Rejects an assigned task (e.g., unsupported browser or local resource
     * exhaustion).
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
                request);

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
                request);

        return ResponseEntity.ok(response);
    }

    /**
     * Finalizes execution completion from a worker, enforcing claim generation
     * fencing.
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
                request);

        return ResponseEntity.ok(response);
    }

    /**
     * Streams and persists an execution artifact (trace, screenshot, console log)
     * from a remote execution worker.
     * Enforces token validation, post-completion grace period, claim generation
     * fencing, and upload idempotency.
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
            @RequestParam(value = "invocationId", required = false) String invocationId,
            @AuthenticationPrincipal GridWorkerPrincipal principal) throws IOException {

        validateWorkerIdentity(principal, workerId);

        String uploadToken = (tokenHeader != null && !tokenHeader.isBlank()) ? tokenHeader : tokenParam;
        if (uploadToken == null || uploadToken.isBlank()) {
            throw new AccessDeniedException(
                    "Artifact upload token must be provided via X-Artifact-Upload-Token header or artifactUploadToken parameter");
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
                invocationId,
                file.getInputStream());

        if (response.isIdempotentRetry()) {
            return ResponseEntity.ok(response);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Downloads an authorized project resource for an active assignment.
     * Enforces worker identity, assignment ownership, active assignment lifecycle
     * status,
     * trusted project resolution, and node-local path containment validation.
     */
    @GetMapping("/{assignmentId}/resources")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public ResponseEntity<Resource> downloadAssignmentResource(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @RequestParam("path") String resourcePath,
            @AuthenticationPrincipal GridWorkerPrincipal principal) throws IOException {

        validateWorkerIdentity(principal, workerId);

        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null || incarnationId.isBlank()) {
            throw new AccessDeniedException("Worker incarnation ID is required");
        }

        if (assignmentRepository == null || executionRepository == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Assignment services are not initialized");
        }

        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Assignment not found: " + assignmentId));

        if (!assignment.getWorkerId().equalsIgnoreCase(workerId) ||
                !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            log.warn("Resource access rejected: worker [{}:{}] does not match assignment owner [{}:{}]",
                    workerId, incarnationId, assignment.getWorkerId(), assignment.getWorkerIncarnationId());
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }

        AssignmentStatus status = assignment.getStatus();
        if (status != AssignmentStatus.ASSIGNED && status != AssignmentStatus.RUNNING) {
            log.warn("Resource access rejected: assignment [{}] is not in active state (current: {})", assignmentId,
                    status);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Assignment is not in active state: " + status);
        }

        ExecutionEntity execution = executionRepository.findById(assignment.getExecutionId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Execution not found: " + assignment.getExecutionId()));

        if (execution.getStatus().isTerminal() || execution.getCancellationRequestedAt() != null) {
            log.warn("Resource access rejected: execution [{}] is in terminal or cancelled state ({})",
                    execution.getId(), execution.getStatus());
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Execution is not in an active state: " + execution.getStatus());
        }

        ProjectEntity project = execution.getProject();
        if (project != null && projectRepository != null) {
            project = projectRepository.findById(project.getId()).orElse(project);
        }
        if (project == null || project.getFilesystemPath() == null || project.getFilesystemPath().isBlank()) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Project filesystem path is missing");
        }

        Path resourceRoot = projectFilesystemService != null
                ? projectFilesystemService.resolveProjectResourceRoot(Paths.get(project.getFilesystemPath()))
                : Paths.get(project.getFilesystemPath()).resolve("resources").normalize();

        Path validatedFile;
        try {
            validatedFile = pathValidator.validateAndResolve(resourceRoot, resourcePath);
        } catch (ResourceSecurityException rse) {
            log.warn("Resource security violation on assignment [{}] resource '{}': {}", assignmentId, resourcePath,
                    rse.getMessage());
            if ("FILE_NOT_FOUND".equals(rse.getSecurityReason())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Project resource not found: " + resourcePath);
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have permission to access this resource.", rse);
        }

        Resource resource = new FileSystemResource(validatedFile);
        if (!resource.exists() || !resource.isReadable()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not accessible: " + resourcePath);
        }

        String filename = validatedFile.getFileName().toString();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(Files.size(validatedFile))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(resource);
    }

    @PostMapping("/{assignmentId}/healing-proposals")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<RemoteHealingProposalResponseDto> submitHealingProposal(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody RemoteHealingProposalRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {
        validateWorkerIdentity(principal, workerId);
        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null || incarnationId.isBlank()) {
            throw new AccessDeniedException("Worker incarnation ID is required");
        }
        if (assignmentRepository == null || executionRepository == null || healingProposalService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Healing proposal services are not initialized");
        }
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Assignment not found: " + assignmentId));
        if (!assignment.getWorkerId().equalsIgnoreCase(workerId)
                || !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Authenticated worker identity does not match assignment owner.");
        }
        AssignmentStatus status = assignment.getStatus();
        if (status != AssignmentStatus.ASSIGNED && status != AssignmentStatus.RUNNING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Assignment is not in active state: " + status);
        }
        ExecutionEntity execution = executionRepository.findById(assignment.getExecutionId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Execution not found: " + assignment.getExecutionId()));
        if (execution.getStatus().isTerminal() || execution.getCancellationRequestedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Execution is not in an active state: " + execution.getStatus());
        }
        String trustedProjectId = execution.getProject() != null ? execution.getProject().getId() : null;
        if (trustedProjectId == null || trustedProjectId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Execution project is missing");
        }
        java.util.UUID actingUserId = queueRepository != null
                ? queueRepository.findByExecutionId(execution.getId())
                        .map(ExecutionDispatchQueueEntity::getTargetOwnerUserId)
                        .orElse(null)
                : null;

        com.openautomate.dto.healing.CreateHealingProposalRequest mapped =
                new com.openautomate.dto.healing.CreateHealingProposalRequest();
        mapped.setObjectId(request.getObjectId());
        mapped.setTestCaseId(request.getTestCaseId());
        mapped.setStepId(request.getStepId());
        mapped.setExecutionId(execution.getId());
        mapped.setOriginalStrategy(request.getOriginalStrategy());
        mapped.setOriginalValue(request.getOriginalValue());
        mapped.setProposedStrategy(request.getProposedStrategy());
        mapped.setProposedValue(request.getProposedValue());
        mapped.setReferenceFingerprintId(request.getReferenceFingerprintId());
        mapped.setCandidateFingerprint(request.getCandidateFingerprint());
        mapped.setConfidenceScore(request.getConfidenceScore());
        mapped.setConfidenceEvidence(request.getConfidenceEvidence());
        mapped.setActionRisk(request.getActionRisk());
        String idem = (request.getIdempotencyKey() != null && !request.getIdempotencyKey().isBlank())
                ? request.getIdempotencyKey()
                : idempotencyKey;
        mapped.setIdempotencyKey(idem);
        mapped.setObjectRevision(request.getObjectRevision());

        com.openautomate.dto.healing.HealingProposalResponse saved =
                healingProposalService.createProposalForTrustedExecution(trustedProjectId, actingUserId, mapped);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new RemoteHealingProposalResponseDto(true, saved.id(), saved.status(), null));
    }

    private void validateWorkerIdentity(GridWorkerPrincipal principal, String workerId) {
        if (principal == null || !principal.getWorkerId().equalsIgnoreCase(workerId)) {
            log.warn("Access denied: authenticated principal '{}' attempted assignment operation for workerId '{}'",
                    principal != null ? principal.getWorkerId() : "null", workerId);
            throw new AccessDeniedException("Authenticated worker identity does not match requested workerId");
        }
    }
}
