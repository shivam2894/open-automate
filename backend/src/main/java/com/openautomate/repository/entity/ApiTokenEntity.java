package com.openautomate.repository.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "api_tokens")
public class ApiTokenEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "prefix", length = 16, nullable = false)
    private String keyId;

    @Column(name = "token_hash", length = 64, nullable = false, unique = true)
    private String tokenHash;

    @Column(name = "name", length = 128, nullable = false)
    private String name;

    @Column(name = "token_type", length = 32, nullable = false)
    private String tokenType = "PERSONAL_ACCESS"; // 'SERVICE_ACCOUNT' or 'PERSONAL_ACCESS'

    @Column(name = "service_account_id")
    private UUID serviceAccountId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "scopes", length = 512)
    private String scopes;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "rotation_successor_id")
    private UUID rotationSuccessorId;

    @Column(name = "created_by_user_id")
    private UUID createdByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public ApiTokenEntity() {
    }

    public ApiTokenEntity(String keyId, String tokenHash, String name, String tokenType,
                          UUID serviceAccountId, UUID userId, String scopes, Instant expiresAt,
                          UUID createdByUserId) {
        this.id = UUID.randomUUID();
        this.keyId = keyId;
        this.tokenHash = tokenHash;
        this.name = name;
        this.tokenType = tokenType;
        this.serviceAccountId = serviceAccountId;
        this.userId = userId;
        this.scopes = scopes;
        this.expiresAt = expiresAt;
        this.createdByUserId = createdByUserId;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getKeyId() {
        return keyId;
    }

    public void setKeyId(String keyId) {
        this.keyId = keyId;
    }

    public String getPrefix() {
        return keyId;
    }

    public void setPrefix(String prefix) {
        this.keyId = prefix;
    }

    public String getTokenHash() {
        return tokenHash;
    }

    public void setTokenHash(String tokenHash) {
        this.tokenHash = tokenHash;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTokenType() {
        return tokenType;
    }

    public void setTokenType(String tokenType) {
        this.tokenType = tokenType;
    }

    public UUID getServiceAccountId() {
        return serviceAccountId;
    }

    public void setServiceAccountId(UUID serviceAccountId) {
        this.serviceAccountId = serviceAccountId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getScopes() {
        return scopes;
    }

    public void setScopes(String scopes) {
        this.scopes = scopes;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    public void setLastUsedAt(Instant lastUsedAt) {
        this.lastUsedAt = lastUsedAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public UUID getRotationSuccessorId() {
        return rotationSuccessorId;
    }

    public void setRotationSuccessorId(UUID rotationSuccessorId) {
        this.rotationSuccessorId = rotationSuccessorId;
    }

    public UUID getCreatedByUserId() {
        return createdByUserId;
    }

    public void setCreatedByUserId(UUID createdByUserId) {
        this.createdByUserId = createdByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired() {
        return expiresAt != null && Instant.now().isAfter(expiresAt);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ApiTokenEntity that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
