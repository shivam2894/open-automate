package com.openautomate.controller;

import com.openautomate.dto.maintenance.ClusterNodeResponse;
import com.openautomate.dto.maintenance.PurgeQuarantineRequest;
import com.openautomate.dto.maintenance.QuarantinedPageResponse;
import com.openautomate.service.WorkspaceReconciliationService;
import com.openautomate.service.WorkspaceReconciliationService.OrphanedDirectoryInfo;
import com.openautomate.service.WorkspaceReconciliationService.QuarantineResult;
import com.openautomate.service.cluster.ClusterNodeRegistryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controller for administrative workspace maintenance and orphaned directory reclamation.
 * Strictly restricted to platform administrators with ROLE_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/admin/maintenance")
@PreAuthorize("hasRole('ADMIN')")
public class AdminMaintenanceController {

    private static final Logger log = LoggerFactory.getLogger(AdminMaintenanceController.class);

    private final WorkspaceReconciliationService reconciliationService;
    private final ClusterNodeRegistryService clusterNodeRegistryService;

    public AdminMaintenanceController(WorkspaceReconciliationService reconciliationService,
                                      ClusterNodeRegistryService clusterNodeRegistryService) {
        this.reconciliationService = reconciliationService;
        this.clusterNodeRegistryService = clusterNodeRegistryService;
    }

    @GetMapping("/cluster-nodes")
    public ResponseEntity<List<ClusterNodeResponse>> listClusterNodes() {
        List<ClusterNodeResponse> nodes = clusterNodeRegistryService.getAllNodes().stream()
                .map(ClusterNodeResponse::fromEntity)
                .toList();
        return ResponseEntity.ok(nodes);
    }

    @GetMapping("/orphaned-directories")
    public ResponseEntity<List<OrphanedDirectoryInfo>> listOrphanedDirectories() {
        List<OrphanedDirectoryInfo> orphans = reconciliationService.scanOrphanedDirectories();
        return ResponseEntity.ok(orphans);
    }

    @PostMapping("/orphaned-directories/{dirName}/quarantine")
    public ResponseEntity<QuarantineResult> quarantineOrphanedDirectory(@PathVariable String dirName) {
        log.info("Admin initiated quarantine for orphaned directory '{}'", dirName);
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/quarantined-directories")
    public ResponseEntity<QuarantinedPageResponse> listQuarantinedDirectories(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        QuarantinedPageResponse response = reconciliationService.listQuarantinedDirectories(page, size);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/quarantined-directories/{quarantineId}")
    public ResponseEntity<Void> purgeQuarantinedDirectory(
            @PathVariable String quarantineId,
            @RequestBody(required = false) PurgeQuarantineRequest request) {

        if (request == null || request.confirmation() == null || request.confirmation().isBlank()) {
            throw new IllegalArgumentException("Confirmation is required in request body to purge quarantined directory.");
        }

        log.info("Admin confirmed permanent purge of quarantined directory '{}'", quarantineId);
        reconciliationService.purgeQuarantinedDirectory(quarantineId, request.confirmation());
        return ResponseEntity.noContent().build();
    }
}
