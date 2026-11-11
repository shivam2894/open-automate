package com.openautomate.controller;

import com.openautomate.dto.grid.GridWorkerSummaryDto;
import com.openautomate.service.grid.WorkerRegistryService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Authoritative Administrative REST controller for Distributed Execution Grid workers (§8.1 Endpoints 1, 2, 3).
 * Strictly requires ROLE_DEV_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/admin/workers")
@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
public class AdminWorkerController {

    private final WorkerRegistryService workerRegistryService;

    public AdminWorkerController(WorkerRegistryService workerRegistryService) {
        this.workerRegistryService = workerRegistryService;
    }

    /**
     * Endpoint 1: List all workers, statuses, concurrency, and lease health.
     */
    @GetMapping
    public ResponseEntity<List<GridWorkerSummaryDto>> getWorkers(
            @RequestParam(name = "includeTerminated", defaultValue = "false") boolean includeTerminated) {
        return ResponseEntity.ok(includeTerminated
                ? workerRegistryService.getWorkers(true)
                : workerRegistryService.getActiveWorkers());
    }

    /**
     * Endpoint 2: Retrieve detailed telemetry and active tasks for a worker.
     */
    @GetMapping("/{workerId}")
    public ResponseEntity<GridWorkerSummaryDto> getWorker(@PathVariable String workerId) {
        return ResponseEntity.ok(workerRegistryService.getWorker(workerId));
    }

    /**
     * Endpoint 3: Initiate graceful draining of a worker node. Emits WORKER_DRAIN_INITIATED.
     */
    @PostMapping("/{workerId}/drain")
    public ResponseEntity<GridWorkerSummaryDto> drainWorker(
            @PathVariable String workerId,
            @RequestBody(required = false) Map<String, String> body) {
        String incarnationId = (body != null) ? body.get("workerIncarnationId") : null;
        if (incarnationId != null && !incarnationId.isBlank()) {
            return ResponseEntity.accepted().body(workerRegistryService.drainWorker(workerId, incarnationId));
        }
        return ResponseEntity.accepted().body(workerRegistryService.drainWorker(workerId));
    }

    /**
     * Endpoint 4: Administratively resume a worker from DRAINING status back to active duty. Emits GRID_WORKER_RESUMED.
     */
    @PostMapping("/{workerId}/resume")
    public ResponseEntity<GridWorkerSummaryDto> resumeWorker(
            @PathVariable String workerId,
            @RequestBody(required = false) Map<String, String> body) {
        String incarnationId = (body != null) ? body.get("workerIncarnationId") : null;
        if (incarnationId != null && !incarnationId.isBlank()) {
            return ResponseEntity.ok(workerRegistryService.resumeWorker(workerId, incarnationId));
        }
        return ResponseEntity.ok(workerRegistryService.resumeWorker(workerId));
    }
}

