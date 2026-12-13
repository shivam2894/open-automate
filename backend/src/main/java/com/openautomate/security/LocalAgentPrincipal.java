package com.openautomate.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.io.Serializable;
import java.security.Principal;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Security Principal representing an authenticated Personal Local Agent.
 * Strictly isolated from ROLE_GRID_WORKER and normal user principals.
 */
public class LocalAgentPrincipal implements Principal, Serializable {

    private static final long serialVersionUID = 1L;
    public static final String ROLE_PERSONAL_AGENT = "ROLE_PERSONAL_AGENT";

    private final String workerId;
    private final String workerIncarnationId;
    private final UUID ownerUserId;
    private final String tokenType; // "AGENT_CREDENTIAL" or "SESSION"
    private final Set<GrantedAuthority> authorities;

    public LocalAgentPrincipal(String workerId, String workerIncarnationId, UUID ownerUserId, String tokenType) {
        this.workerId = workerId != null ? workerId.trim() : "";
        this.workerIncarnationId = (workerIncarnationId != null && !workerIncarnationId.isBlank())
                ? workerIncarnationId.trim() : null;
        this.ownerUserId = ownerUserId;
        this.tokenType = tokenType != null ? tokenType : "SESSION";
        this.authorities = Collections.singleton(new SimpleGrantedAuthority(ROLE_PERSONAL_AGENT));
    }

    @Override
    public String getName() {
        return workerId;
    }

    public String getWorkerId() {
        return workerId;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getTokenType() {
        return tokenType;
    }

    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof LocalAgentPrincipal that)) return false;
        return Objects.equals(workerId, that.workerId)
                && Objects.equals(workerIncarnationId, that.workerIncarnationId)
                && Objects.equals(ownerUserId, that.ownerUserId)
                && Objects.equals(tokenType, that.tokenType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(workerId, workerIncarnationId, ownerUserId, tokenType);
    }
}
