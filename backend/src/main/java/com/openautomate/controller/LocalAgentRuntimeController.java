package com.openautomate.controller;

import com.openautomate.dto.grid.*;
import com.openautomate.dto.localagent.*;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.security.LocalAgentPrincipal;
import com.openautomate.service.ProjectFilesystemService;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.ResourceSecurityException;
import com.openautomate.service.grid.CanonicalExecutionCoordinationService;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.grid.GridArtifactService;
import com.openautomate.service.localagent.LocalAgentAuthService;
import com.openautomate.service.localagent.PersonalAgentLifecycleService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Control Plane runtime API for Personal Local Agents (Phase 3).
 * Strictly isolated from /api/v1/grid/** and requires ROLE_PERSONAL_AGENT.
 */
@RestController
@RequestMapping("/api/v1/local-agents/runtime/{workerId}")
public class LocalAgentRuntimeController {

    private final PersonalAgentLifecycleService lifecycleService;
    private final ExecutionDispatchService dispatchService;
    private final CanonicalExecutionCoordinationService coordinationService;
    private final GridArtifactService artifactService;
    private final ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    private final ExecutionJpaRepository executionRepository;
    private final ProjectJpaRepository projectRepository;
    private final ProjectFilesystemService projectFilesystemService;
    private final ProjectResourcePathValidator pathValidator;
    private final LocalAgentAuthService localAgentAuthService;
    @Autowired(required = false)
    private com.openautomate.service.healing.HealingProposalService healingProposalService;

    public void setHealingProposalService(com.openautomate.service.healing.HealingProposalService healingProposalService) {
        this.healingProposalService = healingProposalService;
    }

    public LocalAgentRuntimeController(
            PersonalAgentLifecycleService lifecycleService,
            ExecutionDispatchService dispatchService,
            CanonicalExecutionCoordinationService coordinationService,
            GridArtifactService artifactService,
            ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            ExecutionJpaRepository executionRepository,
            ProjectJpaRepository projectRepository,
            ProjectFilesystemService projectFilesystemService,
            ProjectResourcePathValidator pathValidator) {
        this(lifecycleService, dispatchService, coordinationService, artifactService,
                assignmentRepository, executionRepository, projectRepository,
                projectFilesystemService, pathValidator, null);
    }

    @Autowired
    public LocalAgentRuntimeController(
            PersonalAgentLifecycleService lifecycleService,
            ExecutionDispatchService dispatchService,
            @Autowired(required = false) CanonicalExecutionCoordinationService coordinationService,
            @Autowired(required = false) GridArtifactService artifactService,
            @Autowired(required = false) ExecutionWorkerAssignmentJpaRepository assignmentRepository,
            @Autowired(required = false) ExecutionJpaRepository executionRepository,
            @Autowired(required = false) ProjectJpaRepository projectRepository,
            @Autowired(required = false) ProjectFilesystemService projectFilesystemService,
            @Autowired(required = false) ProjectResourcePathValidator pathValidator,
            @Autowired(required = false) LocalAgentAuthService localAgentAuthService) {
        this.lifecycleService = lifecycleService;
        this.dispatchService = dispatchService;
        this.coordinationService = coordinationService;
        this.artifactService = artifactService;
        this.assignmentRepository = assignmentRepository;
        this.executionRepository = executionRepository;
        this.projectRepository = projectRepository;
        this.projectFilesystemService = projectFilesystemService;
        this.pathValidator = pathValidator;
        this.localAgentAuthService = localAgentAuthService;
    }

    @PostMapping("/heartbeat")
    public ResponseEntity<PersonalAgentHeartbeatResponseDto> heartbeat(
            @PathVariable String workerId,
            @RequestBody(required = false) PersonalAgentHeartbeatRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal,
                request != null ? request.getWorkerIncarnationId() : null);
        return ResponseEntity.ok(lifecycleService.heartbeat(
                workerId, incarnationId, principal.getOwnerUserId(), request));
    }

    @PostMapping("/deregister")
    public ResponseEntity<Map<String, Object>> deregister(
            @PathVariable String workerId,
            @RequestBody(required = false) PersonalAgentHeartbeatRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal,
                request != null ? request.getWorkerIncarnationId() : null);
        lifecycleService.deregister(workerId, incarnationId, principal.getOwnerUserId());
        return ResponseEntity.ok(Map.of("deregistered", true, "workerId", workerId));
    }

    @PostMapping("/unpair")
    public ResponseEntity<Map<String, Object>> unpair(
            @PathVariable String workerId,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        if (localAgentAuthService != null) {
            localAgentAuthService.revokeAgent(principal.getOwnerUserId(), null, workerId);
        } else {
            lifecycleService.deregister(workerId, principal.getWorkerIncarnationId(), principal.getOwnerUserId());
        }
        return ResponseEntity.ok(Map.of("unpaired", true, "workerId", workerId));
    }

    @PostMapping("/assignments/poll")
    public ResponseEntity<WorkerAssignmentPollResponseDto> pollAssignments(
            @PathVariable String workerId,
            @Valid @RequestBody(required = false) WorkerAssignmentPollRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal,
                request != null ? request.getWorkerIncarnationId() : null);
        return ResponseEntity.ok(dispatchService.pollAndClaimPersonalAgentAssignment(
                workerId, incarnationId, principal.getOwnerUserId(), request));
    }

    @PostMapping("/assignments/{assignmentId}/ack")
    public ResponseEntity<AssignmentAckResponseDto> acknowledgeAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentAckRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, request.getWorkerIncarnationId());
        return ResponseEntity.ok(dispatchService.acknowledgeAssignment(
                workerId, incarnationId, assignmentId, request));
    }

    @PostMapping("/assignments/{assignmentId}/start")
    public ResponseEntity<AssignmentStartResponseDto> startAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentStartRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, request.getWorkerIncarnationId());
        String correlationId = (request.getCorrelationId() != null && !request.getCorrelationId().isBlank())
                ? request.getCorrelationId()
                : UUID.randomUUID().toString();

        boolean confirmed = coordinationService != null && coordinationService.confirmExecutionStart(
                correlationId,
                request.getExecutionId(),
                assignmentId,
                workerId,
                incarnationId,
                request.getClaimGeneration());

        AssignmentStartResponseDto response = new AssignmentStartResponseDto();
        response.setConfirmed(confirmed);
        response.setCorrelationId(correlationId);
        response.setExecutionId(request.getExecutionId());
        response.setAssignmentId(assignmentId);
        response.setStartedAt(Instant.now());
        response.setMessage(confirmed ? "Execution start confirmed"
                : "Start confirmation rejected (stale worker, cancelled, or invalid assignment)");

        if (!confirmed) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
        }
        return ResponseEntity.ok(response);
    }

    @PostMapping("/assignments/{assignmentId}/heartbeat")
    public ResponseEntity<AssignmentHeartbeatResponseDto> heartbeatAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentHeartbeatRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, request.getWorkerIncarnationId());
        return ResponseEntity.ok(dispatchService.renewAssignmentLease(
                workerId, incarnationId, assignmentId, request));
    }

    @PostMapping("/assignments/{assignmentId}/progress")
    public ResponseEntity<AssignmentProgressResponseDto> reportProgress(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentProgressRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, request.getWorkerIncarnationId());
        return ResponseEntity.ok(dispatchService.recordAssignmentProgress(
                workerId, incarnationId, assignmentId, request));
    }

    @PostMapping("/assignments/{assignmentId}/complete")
    public ResponseEntity<AssignmentCompleteResponseDto> completeAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentCompleteRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, request.getWorkerIncarnationId());
        return ResponseEntity.ok(dispatchService.completeAssignment(
                workerId, incarnationId, assignmentId, request));
    }

    @PostMapping("/assignments/{assignmentId}/cancel-ack")
    public ResponseEntity<PersonalAgentCancelAckResponseDto> cancelAck(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @RequestHeader(value = "X-Cancel-Ack-Token", required = false) String cancelAckTokenHeader,
            @Valid @RequestBody PersonalAgentCancelAckRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateCancelAckPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, request.getWorkerIncarnationId());
        return ResponseEntity.ok(lifecycleService.acknowledgeCancellation(
                workerId, incarnationId, assignmentId, cancelAckTokenHeader, request));
    }

    @PostMapping("/assignments/{assignmentId}/reject")
    public ResponseEntity<AssignmentRejectResponseDto> rejectAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentRejectRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, request.getWorkerIncarnationId());
        return ResponseEntity.ok(dispatchService.rejectAssignment(
                workerId, incarnationId, assignmentId, request));
    }

    @PostMapping("/assignments/{assignmentId}/pause")
    public ResponseEntity<AssignmentHeartbeatResponseDto> pauseAssignment(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @Valid @RequestBody AssignmentPauseRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, request.getWorkerIncarnationId());
        return ResponseEntity.ok(dispatchService.pauseAssignment(
                workerId, incarnationId, assignmentId, request));
    }

    @PostMapping(value = "/assignments/{assignmentId}/artifacts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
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
            @AuthenticationPrincipal LocalAgentPrincipal principal) throws IOException {
        validateSessionPrincipal(principal, workerId);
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

    @GetMapping("/assignments/{assignmentId}/resources")
    @Transactional(readOnly = true)
    public ResponseEntity<Resource> downloadAssignmentResource(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @RequestParam("path") String resourcePath,
            @AuthenticationPrincipal LocalAgentPrincipal principal) throws IOException {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null || incarnationId.isBlank()) {
            throw new AccessDeniedException("Worker incarnation ID is required");
        }
        if (assignmentRepository == null || executionRepository == null || pathValidator == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Resource services unavailable");
        }

        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Assignment not found: " + assignmentId));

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

    @GetMapping("/assignments/{assignmentId}/resume-file")
    @Transactional(readOnly = true)
    public ResponseEntity<Resource> downloadResumeFile(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @AuthenticationPrincipal LocalAgentPrincipal principal) throws IOException {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null || incarnationId.isBlank()) {
            throw new AccessDeniedException("Worker incarnation ID is required");
        }
        ExecutionDispatchService.ResumeFilePayload payload =
                dispatchService.loadResumeFileForAssignment(workerId, incarnationId, assignmentId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .contentLength(payload.resource().contentLength())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + payload.filename() + "\"")
                .body(payload.resource());
    }

    @PostMapping("/assignments/{assignmentId}/healing-proposals")
    @Transactional
    public ResponseEntity<RemoteHealingProposalResponseDto> submitHealingProposal(
            @PathVariable String workerId,
            @PathVariable String assignmentId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody RemoteHealingProposalRequestDto request,
            @AuthenticationPrincipal LocalAgentPrincipal principal) {
        validateSessionPrincipal(principal, workerId);
        String incarnationId = resolveIncarnationId(principal, null);
        if (assignmentRepository == null || executionRepository == null || healingProposalService == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Healing proposal services are not initialized");
        }
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findByAssignmentId(assignmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Assignment not found: " + assignmentId));
        if (!assignment.getWorkerId().equals(workerId)
                || !assignment.getWorkerIncarnationId().equals(incarnationId)) {
            throw new AccessDeniedException("Authenticated Personal Agent does not match assignment owner");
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
                healingProposalService.createProposalForTrustedExecution(trustedProjectId, principal.getOwnerUserId(), mapped);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new RemoteHealingProposalResponseDto(true, saved.id(), saved.status(), null));
    }

    private void validateSessionPrincipal(LocalAgentPrincipal principal, String pathWorkerId) {
        if (principal == null || !principal.getWorkerId().equals(pathWorkerId)) {
            throw new AccessDeniedException("Authenticated Personal Agent does not match path workerId");
        }
        if (!"SESSION".equals(principal.getTokenType())) {
            throw new AccessDeniedException("Runtime session token (owk_sess_) required for this endpoint");
        }
    }

    private void validateCancelAckPrincipal(LocalAgentPrincipal principal, String pathWorkerId) {
        if (principal == null || !principal.getWorkerId().equals(pathWorkerId)) {
            throw new AccessDeniedException("Authenticated Personal Agent does not match path workerId");
        }
        if (!"SESSION".equals(principal.getTokenType()) && !"CANCEL_ACK_TOKEN".equals(principal.getTokenType())) {
            throw new AccessDeniedException("Runtime session or cancel-ack token required");
        }
    }

    private String resolveIncarnationId(LocalAgentPrincipal principal, String bodyIncarnationId) {
        String incarnationId = principal.getWorkerIncarnationId();
        if (incarnationId == null || incarnationId.isBlank()) {
            incarnationId = bodyIncarnationId;
        }
        if (incarnationId == null || incarnationId.isBlank()) {
            throw new IllegalArgumentException("workerIncarnationId must be provided");
        }
        if (bodyIncarnationId != null && !bodyIncarnationId.isBlank()
                && !bodyIncarnationId.equals(incarnationId)) {
            throw new AccessDeniedException("Token incarnationId does not match request body incarnationId");
        }
        return incarnationId;
    }
}
