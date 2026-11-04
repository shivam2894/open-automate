package com.openautomate.controller;

import com.openautomate.dto.grid.WorkerDeregisterResponseDto;
import com.openautomate.dto.grid.WorkerHeartbeatRequestDto;
import com.openautomate.dto.grid.WorkerHeartbeatResponseDto;
import com.openautomate.dto.grid.WorkerRegistrationRequestDto;
import com.openautomate.dto.grid.WorkerRegistrationResponseDto;
import com.openautomate.security.GridWorkerPrincipal;
import com.openautomate.service.grid.WorkerRegistryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints for Distributed Grid Workers: Registration, Heartbeats, and Deregistration.
 * Protected by Spring Security and requires ROLE_GRID_WORKER.
 */
@RestController
@RequestMapping("/api/v1/grid/workers")
public class GridWorkerController {

    private static final Logger log = LoggerFactory.getLogger(GridWorkerController.class);

    private final WorkerRegistryService workerRegistryService;

    public GridWorkerController(WorkerRegistryService workerRegistryService) {
        this.workerRegistryService = workerRegistryService;
    }

    /**
     * Registers a new worker process incarnation and issues an ephemeral session token.
     * Authenticated via Bootstrap Token (owk_boot_...).
     */
    @PostMapping("/register")
    public ResponseEntity<WorkerRegistrationResponseDto> register(
            @Valid @RequestBody WorkerRegistrationRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal,
            HttpServletRequest httpRequest) {

        if (principal != null && !"grid-worker".equals(principal.getWorkerId())
                && !principal.getWorkerId().equalsIgnoreCase(request.getWorkerId())) {
            log.warn("Registration rejected: X-Worker-Id header '{}' does not match payload workerId '{}'",
                    principal.getWorkerId(), request.getWorkerId());
            throw new AccessDeniedException("Header workerId does not match registration payload workerId");
        }

        WorkerRegistrationResponseDto response = workerRegistryService.registerWorker(
                request,
                httpRequest.getRemoteAddr()
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Records a periodic heartbeat from an active worker incarnation.
     * Authenticated via Session Token (owk_sess_...).
     */
    @PostMapping("/{workerId}/heartbeat")
    public ResponseEntity<WorkerHeartbeatResponseDto> heartbeat(
            @PathVariable String workerId,
            @Valid @RequestBody(required = false) WorkerHeartbeatRequestDto request,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        if (principal == null || !principal.getWorkerId().equalsIgnoreCase(workerId)) {
            log.warn("Heartbeat access denied: authenticated principal '{}' attempted heartbeat for workerId '{}'",
                    principal != null ? principal.getWorkerId() : "null", workerId);
            throw new AccessDeniedException("Authenticated worker identity does not match requested workerId");
        }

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

        WorkerHeartbeatResponseDto response = workerRegistryService.recordHeartbeat(
                workerId,
                incarnationId,
                request
        );

        return ResponseEntity.ok(response);
    }

    /**
     * Gracefully terminates a worker process incarnation on shutdown.
     * Authenticated via Session Token (owk_sess_...).
     */
    @PostMapping("/{workerId}/deregister")
    public ResponseEntity<WorkerDeregisterResponseDto> deregister(
            @PathVariable String workerId,
            @AuthenticationPrincipal GridWorkerPrincipal principal) {

        if (principal == null || !principal.getWorkerId().equalsIgnoreCase(workerId)) {
            log.warn("Deregistration access denied: authenticated principal '{}' attempted deregistration for workerId '{}'",
                    principal != null ? principal.getWorkerId() : "null", workerId);
            throw new AccessDeniedException("Authenticated worker identity does not match requested workerId");
        }

        String incarnationId = principal.getWorkerIncarnationId();
        WorkerDeregisterResponseDto response = workerRegistryService.deregisterWorker(
                workerId,
                incarnationId
        );

        return ResponseEntity.ok(response);
    }
}

