package com.openautomate.controller;

import com.openautomate.dto.grid.GridWorkerSummaryDto;
import com.openautomate.service.grid.WorkerRegistryService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Administrative endpoints for monitoring and managing the Distributed
 * Execution Grid.
 * Requires ROLE_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/admin/grid/workers")
public class GridWorkerAdminController {

    private final WorkerRegistryService workerRegistryService;

    public GridWorkerAdminController(WorkerRegistryService workerRegistryService) {
        this.workerRegistryService = workerRegistryService;
    }

    /**
     * Lists active Distributed Grid Workers, optionally including terminated
     * workers.
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<GridWorkerSummaryDto>> getWorkers(
            @RequestParam(name = "includeTerminated", defaultValue = "false") boolean includeTerminated) {
        return ResponseEntity.ok(includeTerminated
                ? workerRegistryService.getWorkers(true)
                : workerRegistryService.getActiveWorkers());
    }

    /**
     * Retrieves detail information for a specific grid worker.
     */
    @GetMapping("/{workerId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GridWorkerSummaryDto> getWorker(@PathVariable String workerId) {
        return ResponseEntity.ok(workerRegistryService.getWorker(workerId));
    }

    /**
     * Administratively requests a worker to drain active tasks and stop accepting
     * new ones.
     */
    @PostMapping("/{workerId}/drain")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GridWorkerSummaryDto> drainWorker(
            @PathVariable String workerId,
            @RequestBody(required = false) java.util.Map<String, String> body) {
        String incarnationId = (body != null) ? body.get("workerIncarnationId") : null;
        if (incarnationId != null && !incarnationId.isBlank()) {
            return ResponseEntity.ok(workerRegistryService.drainWorker(workerId, incarnationId));
        }
        return ResponseEntity.ok(workerRegistryService.drainWorker(workerId));
    }

    /**
     * Administratively resumes a worker from DRAINING status back to active duty.
     */
    @PostMapping("/{workerId}/resume")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GridWorkerSummaryDto> resumeWorker(
            @PathVariable String workerId,
            @RequestBody(required = false) java.util.Map<String, String> body) {
        String incarnationId = (body != null) ? body.get("workerIncarnationId") : null;
        if (incarnationId != null && !incarnationId.isBlank()) {
            return ResponseEntity.ok(workerRegistryService.resumeWorker(workerId, incarnationId));
        }
        return ResponseEntity.ok(workerRegistryService.resumeWorker(workerId));
    }

    /**
     * Administratively terminates a worker process incarnation.
     */
    @PostMapping("/{workerId}/terminate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<GridWorkerSummaryDto> terminateWorker(@PathVariable String workerId) {
        return ResponseEntity.ok(workerRegistryService.terminateWorker(workerId));
    }
}
