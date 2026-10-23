package com.openautomate.dto.admin;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.entity.UserEntity;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public class AdminUserResponse {

    private UUID id;
    private String email;
    private String fullName;
    private UserStatus status;
    private Set<String> roles;
    private boolean mustChangePassword;
    private int failedLoginAttempts;
    private Instant lockedUntil;
    private boolean locked;
    private Instant lastLoginAt;
    private Instant createdAt;
    private Instant updatedAt;
    private long ownedProjectCount;

    public AdminUserResponse() {}

    public AdminUserResponse(UUID id, String email, String fullName, UserStatus status,
                             Set<String> roles, boolean mustChangePassword,
                             int failedLoginAttempts, Instant lockedUntil, boolean locked,
                             Instant lastLoginAt, Instant createdAt, Instant updatedAt,
                             long ownedProjectCount) {
        this.id = id;
        this.email = email;
        this.fullName = fullName;
        this.status = status;
        this.roles = roles;
        this.mustChangePassword = mustChangePassword;
        this.failedLoginAttempts = failedLoginAttempts;
        this.lockedUntil = lockedUntil;
        this.locked = locked;
        this.lastLoginAt = lastLoginAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.ownedProjectCount = ownedProjectCount;
    }

    public static AdminUserResponse fromEntity(UserEntity entity, long ownedProjectCount) {
        if (entity == null) return null;
        Set<String> roleNames = entity.getRoles().stream()
                .map(PlatformRole::name)
                .collect(Collectors.toSet());
        boolean isLocked = entity.getLockedUntil() != null && entity.getLockedUntil().isAfter(Instant.now());
        return new AdminUserResponse(
                entity.getId(),
                entity.getEmail(),
                entity.getFullName(),
                entity.getStatus(),
                roleNames,
                entity.isMustChangePassword(),
                entity.getFailedLoginAttempts(),
                entity.getLockedUntil(),
                isLocked,
                entity.getLastLoginAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                ownedProjectCount
        );
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }

    public Set<String> getRoles() {
        return roles;
    }

    public void setRoles(Set<String> roles) {
        this.roles = roles;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public int getFailedLoginAttempts() {
        return failedLoginAttempts;
    }

    public void setFailedLoginAttempts(int failedLoginAttempts) {
        this.failedLoginAttempts = failedLoginAttempts;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public void setLockedUntil(Instant lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

    public boolean isLocked() {
        return locked;
    }

    public void setLocked(boolean locked) {
        this.locked = locked;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(Instant lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public long getOwnedProjectCount() {
        return ownedProjectCount;
    }

    public void setOwnedProjectCount(long ownedProjectCount) {
        this.ownedProjectCount = ownedProjectCount;
    }
}
