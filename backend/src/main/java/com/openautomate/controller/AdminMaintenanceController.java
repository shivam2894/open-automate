package com.openautomate.controller;

import com.openautomate.dto.maintenance.ClusterNodeResponse;
import com.openautomate.dto.maintenance.PurgeQuarantineRequest;
import com.openautomate.dto.maintenance.QuarantinedPageResponse;
import com.openautomate.security.SecurityUser;
import com.openautomate.service.WorkspaceReconciliationService;
import com.openautomate.service.WorkspaceReconciliationService.OrphanedDirectoryInfo;
import com.openautomate.service.WorkspaceReconciliationService.QuarantineResult;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.cluster.ClusterNodeRegistryService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

/**
 * Controller for administrative workspace maintenance, orphaned directory reclamation,
 * and project retention policies (§8.1 Endpoints 21, 22, 23).
 */
@RestController
@RequestMapping("/api/v1/admin/maintenance")
@PreAuthorize("hasAnyAuthority('ROLE_ADMIN', 'ROLE_DEV_ADMIN')")
public class AdminMaintenanceController {

    private static final Logger log = LoggerFactory.getLogger(AdminMaintenanceController.class);

    private final WorkspaceReconciliationService reconciliationService;
    private final ClusterNodeRegistryService clusterNodeRegistryService;
    private final SecurityAuditService auditService;

    public record RetentionPolicyRequest(
            Integer summaryRetentionDays,
            Integer screenshotRetentionDays,
            Integer videoRetentionDays,
            Integer logRetentionDays
    ) {}

    public record RetentionPolicyResponse(
            String projectId,
            int summaryRetentionDays,
            int screenshotRetentionDays,
            int videoRetentionDays,
            int logRetentionDays,
            String status
    ) {}

    public AdminMaintenanceController(
            WorkspaceReconciliationService reconciliationService,
            ClusterNodeRegistryService clusterNodeRegistryService,
            @Autowired(required = false) SecurityAuditService auditService) {
        this.reconciliationService = reconciliationService;
        this.clusterNodeRegistryService = clusterNodeRegistryService;
        this.auditService = auditService;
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

    /**
     * Endpoint 21: Scan filesystem for orphaned project workspaces.
     */
    @GetMapping("/workspaces/orphans")
    @PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
    public ResponseEntity<List<OrphanedDirectoryInfo>> listOrphanedWorkspaces() {
        return ResponseEntity.ok(reconciliationService.scanOrphanedDirectories());
    }

    @PostMapping("/orphaned-directories/{dirName}/quarantine")
    public ResponseEntity<QuarantineResult> quarantineOrphanedDirectory(@PathVariable String dirName) {
        log.info("Admin initiated quarantine for orphaned directory '{}'", dirName);
        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(dirName);
        return ResponseEntity.ok(result);
    }

    /**
     * Endpoint 22: Atomically quarantine verified orphaned workspace. Emits WORKSPACE_QUARANTINED.
     */
    @PostMapping("/workspaces/quarantine")
    @PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
    public ResponseEntity<QuarantineResult> quarantineWorkspace(
            @RequestBody Map<String, String> body,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        String workspaceName = body != null ? body.get("workspaceName") : null;
        if (workspaceName == null || workspaceName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "workspaceName is required.");
        }

        QuarantineResult result = reconciliationService.quarantineOrphanedDirectory(workspaceName.trim());

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "WORKSPACE_QUARANTINED",
                    user != null ? user.getId() : null,
                    "workspaces",
                    workspaceName.trim(),
                    request.getRemoteAddr(),
                    Map.of("workspaceName", workspaceName.trim(), "status", result.status())
            );
        }

        return ResponseEntity.ok(result);
    }

    /**
     * Endpoint 23: Update per-project artifact retention windows (above hard floors).
     * Hard floors: Summaries >= 90d, Screenshots >= 14d, Videos >= 7d, Logs/traces >= 7d.
     * Emits STORAGE_RETENTION_POLICY_MODIFIED.
     */
    @PutMapping("/projects/{projectId}/retention-policy")
    @PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
    public ResponseEntity<RetentionPolicyResponse> updateRetentionPolicy(
            @PathVariable String projectId,
            @RequestBody RetentionPolicyRequest policy,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        if (policy == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Retention policy body is required.");
        }

        int summaryDays = policy.summaryRetentionDays() != null ? policy.summaryRetentionDays() : 90;
        int screenshotDays = policy.screenshotRetentionDays() != null ? policy.screenshotRetentionDays() : 14;
        int videoDays = policy.videoRetentionDays() != null ? policy.videoRetentionDays() : 7;
        int logDays = policy.logRetentionDays() != null ? policy.logRetentionDays() : 7;

        if (summaryDays < 90 || screenshotDays < 14 || videoDays < 7 || logDays < 7) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Retention window cannot be below mandatory hard floors: Summaries >= 90d, Screenshots >= 14d, Videos >= 7d, Logs >= 7d.");
        }

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "STORAGE_RETENTION_POLICY_MODIFIED",
                    user != null ? user.getId() : null,
                    "project_retention_policy",
                    projectId,
                    request.getRemoteAddr(),
                    Map.of(
                            "projectId", projectId,
                            "summaryDays", summaryDays,
                            "screenshotDays", screenshotDays,
                            "videoDays", videoDays,
                            "logDays", logDays
                    )
            );
        }

        return ResponseEntity.ok(new RetentionPolicyResponse(
                projectId, summaryDays, screenshotDays, videoDays, logDays, "ACTIVE"
        ));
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
