package com.openautomate.controller;

import com.openautomate.dto.admin.*;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.service.admin.AdminUserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @PostMapping
    public ResponseEntity<CreateUserResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        CreateUserResponse response = adminUserService.createUser(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<AdminUserPageResponse> listUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        AdminUserPageResponse response = adminUserService.listUsers(search, status, page, size);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{userId}")
    public ResponseEntity<AdminUserResponse> getUser(@PathVariable UUID userId) {
        AdminUserResponse response = adminUserService.getUser(userId);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{userId}")
    public ResponseEntity<AdminUserResponse> updateUserProfile(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserProfileRequest request) {
        AdminUserResponse response = adminUserService.updateUserProfile(userId, request);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{userId}")
    public ResponseEntity<Void> deleteUser(@PathVariable UUID userId) {
        adminUserService.deleteDeactivatedUser(userId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{userId}/status")
    public ResponseEntity<AdminUserResponse> updateUserStatus(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        AdminUserResponse response = adminUserService.updateUserStatus(userId, request);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{userId}/roles")
    public ResponseEntity<AdminUserResponse> updateUserRoles(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserRolesRequest request) {
        AdminUserResponse response = adminUserService.updateUserRoles(userId, request);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{userId}/roles")
    public ResponseEntity<AdminUserResponse> patchUserRoles(
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserRolesRequest request) {
        AdminUserResponse response = adminUserService.updateUserRoles(userId, request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{userId}/reset-password")
    public ResponseEntity<ResetPasswordResponse> resetPassword(@PathVariable UUID userId) {
        ResetPasswordResponse response = adminUserService.resetPassword(userId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{userId}/unlock")
    public ResponseEntity<AdminUserResponse> unlockAccount(@PathVariable UUID userId) {
        AdminUserResponse response = adminUserService.unlockAccount(userId);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{userId}/transfer-dev-admin")
    @PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
    public ResponseEntity<TransferDevAdminResponse> transferDevAdminOwnership(
            @PathVariable UUID userId,
            @Valid @RequestBody TransferDevAdminRequest request,
            jakarta.servlet.http.HttpServletRequest servletRequest) {
        TransferDevAdminResponse response = adminUserService.transferDevAdminOwnership(userId, request, servletRequest.getRemoteAddr());
        return ResponseEntity.ok(response);
    }
}
