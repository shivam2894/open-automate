package com.openautomate.controller;

import com.openautomate.dto.grid.GridQueueItemDto;
import com.openautomate.service.grid.ExecutionDispatchService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Administrative endpoints for monitoring and managing the Distributed Execution Dispatch Queue.
 * Requires ROLE_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/admin/grid/queue")
public class GridQueueAdminController {

    private final ExecutionDispatchService executionDispatchService;

    public GridQueueAdminController(ExecutionDispatchService executionDispatchService) {
        this.executionDispatchService = executionDispatchService;
    }

    /**
     * Lists all items currently in the execution dispatch queue.
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<GridQueueItemDto>> getQueueItems() {
        return ResponseEntity.ok(executionDispatchService.getQueueItems());
    }

    /**
     * Administratively cancels and dequeues an execution task from the dispatch queue.
     */
    @DeleteMapping("/{executionId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> cancelQueuedExecution(@PathVariable String executionId) {
        executionDispatchService.cancelQueuedExecution(executionId);
        return ResponseEntity.noContent().build();
    }
}

