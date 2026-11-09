package com.openautomate.repository.entity;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "email", length = 255, nullable = false)
    private String email;

    @Column(name = "password_hash", length = 255, nullable = false)
    private String passwordHash;

    @Column(name = "full_name", length = 128, nullable = false)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "session_revocation_epoch", nullable = false)
    private long sessionRevocationEpoch = 1L;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts = 0;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword = false;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "last_failed_login_at")
    private Instant lastFailedLoginAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    private Set<UserPlatformRoleEntity> platformRoles = new HashSet<>();

    public UserEntity() {
    }

    public UserEntity(String email, String passwordHash, String fullName) {
        this.id = UUID.randomUUID();
        this.email = email != null ? email.trim().toLowerCase() : null;
        this.passwordHash = passwordHash;
        this.fullName = fullName != null ? fullName.trim() : null;
        this.status = UserStatus.ACTIVE;
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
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
        this.email = email != null ? email.trim().toLowerCase() : null;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName != null ? fullName.trim() : null;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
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

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public void setMustChangePassword(boolean mustChangePassword) {
        this.mustChangePassword = mustChangePassword;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(Instant lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public Instant getLastFailedLoginAt() {
        return lastFailedLoginAt;
    }

    public void setLastFailedLoginAt(Instant lastFailedLoginAt) {
        this.lastFailedLoginAt = lastFailedLoginAt;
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

    public Set<UserPlatformRoleEntity> getPlatformRoles() {
        return platformRoles;
    }

    public void setPlatformRoles(Set<UserPlatformRoleEntity> platformRoles) {
        this.platformRoles = platformRoles;
    }

    public void addRole(PlatformRole role) {
        if (!hasRole(role)) {
            UserPlatformRoleEntity roleEntity = new UserPlatformRoleEntity(this, role);
            this.platformRoles.add(roleEntity);
        }
    }

    public void removeRole(PlatformRole role) {
        if (this.platformRoles != null) {
            this.platformRoles.removeIf(r -> r.getRole() == role);
        }
    }

    public void setRoles(Set<PlatformRole> newRoles) {
        if (this.platformRoles == null) {
            this.platformRoles = new HashSet<>();
        }
        Set<PlatformRole> effective = new HashSet<>();
        if (newRoles != null) {
            effective.addAll(newRoles);
        }
        // Always enforce base user role
        effective.add(PlatformRole.ROLE_USER);

        // Remove unassigned roles
        this.platformRoles.removeIf(r -> !effective.contains(r.getRole()));

        // Add newly assigned roles
        Set<PlatformRole> current = getRoles();
        for (PlatformRole r : effective) {
            if (!current.contains(r)) {
                this.platformRoles.add(new UserPlatformRoleEntity(this, r));
            }
        }
    }

    public Set<PlatformRole> getRoles() {
        if (this.platformRoles == null) return Set.of();
        Set<PlatformRole> roles = new HashSet<>();
        for (UserPlatformRoleEntity r : this.platformRoles) {
            roles.add(r.getRole());
        }
        return roles;
    }

    public boolean hasRole(PlatformRole role) {
        return this.platformRoles != null && this.platformRoles.stream().anyMatch(r -> r.getRole() == role);
    }

    public long getSessionRevocationEpoch() {
        return sessionRevocationEpoch;
    }

    public void setSessionRevocationEpoch(long sessionRevocationEpoch) {
        this.sessionRevocationEpoch = sessionRevocationEpoch;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        UserEntity that = (UserEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
