package com.openautomate.controller;

import com.openautomate.dto.admin.AdminProjectMemberResponse;
import com.openautomate.dto.admin.AdminProjectPageResponse;
import com.openautomate.dto.admin.AdminProjectSummaryResponse;
import com.openautomate.dto.admin.AdminTransferProjectOwnershipRequest;
import com.openautomate.dto.admin.AdminTransferProjectOwnershipResponse;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.service.admin.AdminProjectService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/projects")
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class AdminProjectController {

    private final AdminProjectService adminProjectService;

    public AdminProjectController(AdminProjectService adminProjectService) {
        this.adminProjectService = adminProjectService;
    }

    @GetMapping
    public ResponseEntity<AdminProjectPageResponse> listProjects(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UserStatus ownerStatus,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "15") int size) {
        AdminProjectPageResponse response = adminProjectService.listProjects(search, ownerStatus, page, size);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{projectId}")
    public ResponseEntity<AdminProjectSummaryResponse> getProjectGovernance(@PathVariable String projectId) {
        AdminProjectSummaryResponse response = adminProjectService.getProjectGovernance(projectId);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{projectId}/members")
    public ResponseEntity<List<AdminProjectMemberResponse>> getProjectMembers(@PathVariable String projectId) {
        List<AdminProjectMemberResponse> members = adminProjectService.getProjectMembers(projectId);
        return ResponseEntity.ok(members);
    }

    @PostMapping("/{projectId}/transfer-ownership")
    public ResponseEntity<AdminTransferProjectOwnershipResponse> transferOwnership(
            @PathVariable String projectId,
            @Valid @RequestBody AdminTransferProjectOwnershipRequest request) {
        AdminTransferProjectOwnershipResponse response = adminProjectService.transferOwnership(projectId, request);
        return ResponseEntity.ok(response);
    }
}
