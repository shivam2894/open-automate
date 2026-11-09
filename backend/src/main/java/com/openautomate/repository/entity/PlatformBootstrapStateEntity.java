package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "platform_bootstrap_state")
public class PlatformBootstrapStateEntity {

    public static final String SINGLETON_ID = "GLOBAL_PLATFORM_STATE";

    @Id
    @Column(name = "id", length = 32, nullable = false)
    private String id = SINGLETON_ID;

    @Column(name = "is_bootstrapped", nullable = false)
    private boolean bootstrapped = false;

    @Column(name = "dev_admin_user_id")
    private UUID devAdminUserId;

    @Column(name = "bootstrap_token_hash", length = 255)
    private String bootstrapTokenHash;

    @Column(name = "token_status", length = 32, nullable = false)
    private String tokenStatus = "UNPROVISIONED";

    @Column(name = "token_issued_at")
    private Instant tokenIssuedAt;

    @Column(name = "bootstrapped_at")
    private Instant bootstrappedAt;

    @Column(name = "client_ip", length = 45)
    private String clientIp;

    @Column(name = "user_agent", length = 512)
    private String userAgent;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public PlatformBootstrapStateEntity() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public boolean isBootstrapped() {
        return bootstrapped;
    }

    public void setBootstrapped(boolean bootstrapped) {
        this.bootstrapped = bootstrapped;
    }

    public UUID getDevAdminUserId() {
        return devAdminUserId;
    }

    public void setDevAdminUserId(UUID devAdminUserId) {
        this.devAdminUserId = devAdminUserId;
    }

    public String getBootstrapTokenHash() {
        return bootstrapTokenHash;
    }

    public void setBootstrapTokenHash(String bootstrapTokenHash) {
        this.bootstrapTokenHash = bootstrapTokenHash;
    }

    public String getTokenStatus() {
        return tokenStatus;
    }

    public void setTokenStatus(String tokenStatus) {
        this.tokenStatus = tokenStatus;
    }

    public Instant getTokenIssuedAt() {
        return tokenIssuedAt;
    }

    public void setTokenIssuedAt(Instant tokenIssuedAt) {
        this.tokenIssuedAt = tokenIssuedAt;
    }

    public Instant getBootstrappedAt() {
        return bootstrappedAt;
    }

    public void setBootstrappedAt(Instant bootstrappedAt) {
        this.bootstrappedAt = bootstrappedAt;
    }

    public String getClientIp() {
        return clientIp;
    }

    public void setClientIp(String clientIp) {
        this.clientIp = clientIp;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public void setUserAgent(String userAgent) {
        this.userAgent = userAgent;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}

