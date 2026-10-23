package com.openautomate.controller;

import com.openautomate.service.WorkspaceReconciliationService;
import com.openautomate.service.WorkspaceReconciliationService.OrphanedDirectoryInfo;
import com.openautomate.service.WorkspaceReconciliationService.QuarantineResult;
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

    private final WorkspaceReconciliationService reconciliationService;

    public AdminMaintenanceController(WorkspaceReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @GetMapping("/orphaned-directories")
    public ResponseEntity<List<OrphanedDirectoryInfo>> listOrphanedDirectories() {
        List<OrphanedDirectoryInfo> orphans = reconciliationService.scanOrphanedDirectories();
        return ResponseEntity.ok(orphans);
    }

    @PostMapping("/orphaned-directories/{dirName}/quarantine")
    public ResponseEntity<QuarantineResult> quarantineOrphanedDirectory(@PathVariable String dirName) {
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        return ResponseEntity.ok(result);
    }

    @DeleteMapping("/quarantined-directories/{quarantineId}")
    public ResponseEntity<Void> purgeQuarantinedDirectory(@PathVariable String quarantineId) {
        reconciliationService.purgeQuarantinedDirectory(quarantineId);
        return ResponseEntity.noContent().build();
    }
}
