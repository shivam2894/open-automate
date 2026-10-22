package com.openautomate.repository.entity;

import com.openautomate.model.auth.PlatformRole;
import jakarta.persistence.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "user_platform_roles")
@IdClass(UserPlatformRoleEntity.UserPlatformRoleId.class)
public class UserPlatformRoleEntity {

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Id
    @Enumerated(EnumType.STRING)
    @Column(name = "role", length = 32, nullable = false)
    private PlatformRole role;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private UserEntity user;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt = Instant.now();

    public UserPlatformRoleEntity() {
    }

    public UserPlatformRoleEntity(UUID userId, PlatformRole role) {
        this.userId = userId;
        this.role = role;
        this.assignedAt = Instant.now();
    }

    public UserPlatformRoleEntity(UserEntity user, PlatformRole role) {
        this.user = user;
        this.userId = user != null ? user.getId() : null;
        this.role = role;
        this.assignedAt = Instant.now();
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public PlatformRole getRole() {
        return role;
    }

    public void setRole(PlatformRole role) {
        this.role = role;
    }

    public UserEntity getUser() {
        return user;
    }

    public void setUser(UserEntity user) {
        this.user = user;
        if (user != null) {
            this.userId = user.getId();
        }
    }

    public Instant getAssignedAt() {
        return assignedAt;
    }

    public void setAssignedAt(Instant assignedAt) {
        this.assignedAt = assignedAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        UserPlatformRoleEntity that = (UserPlatformRoleEntity) o;
        return Objects.equals(userId, that.userId) && role == that.role;
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, role);
    }

    public static class UserPlatformRoleId implements Serializable {
        private UUID userId;
        private PlatformRole role;

        public UserPlatformRoleId() {
        }

        public UserPlatformRoleId(UUID userId, PlatformRole role) {
            this.userId = userId;
            this.role = role;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            UserPlatformRoleId that = (UserPlatformRoleId) o;
            return Objects.equals(userId, that.userId) && role == that.role;
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, role);
        }
    }
}
