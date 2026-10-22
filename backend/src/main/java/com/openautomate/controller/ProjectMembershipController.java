package com.openautomate.controller;

import com.openautomate.dto.auth.AddProjectMemberRequest;
import com.openautomate.dto.auth.ProjectMemberResponse;
import com.openautomate.dto.auth.TransferProjectOwnershipRequest;
import com.openautomate.dto.auth.UpdateProjectMemberRoleRequest;
import com.openautomate.service.ProjectMembershipService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class ProjectMembershipController {

    private final ProjectMembershipService membershipService;

    public ProjectMembershipController(ProjectMembershipService membershipService) {
        this.membershipService = membershipService;
    }

    @GetMapping("/members")
    public ResponseEntity<List<ProjectMemberResponse>> listMembers(@PathVariable String projectId) {
        List<ProjectMemberResponse> members = membershipService.listMembers(projectId);
        return ResponseEntity.ok(members);
    }

    @PostMapping("/members")
    public ResponseEntity<ProjectMemberResponse> addMember(
            @PathVariable String projectId,
            @Valid @RequestBody AddProjectMemberRequest request) {
        ProjectMemberResponse response = membershipService.addMember(projectId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PatchMapping("/members/{membershipId}")
    public ResponseEntity<ProjectMemberResponse> updateMemberRole(
            @PathVariable String projectId,
            @PathVariable UUID membershipId,
            @Valid @RequestBody UpdateProjectMemberRoleRequest request) {
        ProjectMemberResponse response = membershipService.updateMemberRole(projectId, membershipId, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/members/{membershipId}")
    public ResponseEntity<Void> removeMember(
            @PathVariable String projectId,
            @PathVariable UUID membershipId) {
        membershipService.removeMember(projectId, membershipId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/transfer-ownership")
    public ResponseEntity<ProjectMemberResponse> transferOwnership(
            @PathVariable String projectId,
            @Valid @RequestBody TransferProjectOwnershipRequest request) {
        ProjectMemberResponse response = membershipService.transferOwnership(projectId, request);
        return ResponseEntity.ok(response);
    }
}
