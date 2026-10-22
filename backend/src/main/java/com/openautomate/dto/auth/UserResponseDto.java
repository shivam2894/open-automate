package com.openautomate.dto.auth;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.entity.UserEntity;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public class UserResponseDto {

    private UUID id;
    private String email;
    private String fullName;
    private UserStatus status;
    private Set<String> roles;
    private boolean mustChangePassword;
    private Instant createdAt;
    private Instant lastLoginAt;

    public UserResponseDto() {}

    public UserResponseDto(UUID id, String email, String fullName, UserStatus status,
                           Set<String> roles, boolean mustChangePassword,
                           Instant createdAt, Instant lastLoginAt) {
        this.id = id;
        this.email = email;
        this.fullName = fullName;
        this.status = status;
        this.roles = roles;
        this.mustChangePassword = mustChangePassword;
        this.createdAt = createdAt;
        this.lastLoginAt = lastLoginAt;
    }

    public static UserResponseDto fromEntity(UserEntity entity) {
        if (entity == null) return null;
        Set<String> roleNames = entity.getRoles().stream()
                .map(PlatformRole::name)
                .collect(Collectors.toSet());
        return new UserResponseDto(
                entity.getId(),
                entity.getEmail(),
                entity.getFullName(),
                entity.getStatus(),
                roleNames,
                entity.isMustChangePassword(),
                entity.getCreatedAt(),
                entity.getLastLoginAt()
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(Instant lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }
}
