package com.openautomate.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.io.Serializable;
import java.security.Principal;
import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;

/**
 * Security Principal representing an authenticated Distributed Grid Worker in Spring Security.
 */
public class GridWorkerPrincipal implements Principal, Serializable {

    private static final long serialVersionUID = 1L;
    public static final String ROLE_GRID_WORKER = "ROLE_GRID_WORKER";

    private final String workerId;
    private final String workerIncarnationId;
    private final String tokenType; // "BOOTSTRAP" or "SESSION"
    private final Set<GrantedAuthority> authorities;

    public GridWorkerPrincipal(String workerId, String tokenType) {
        this(workerId, null, tokenType);
    }

    public GridWorkerPrincipal(String workerId, String workerIncarnationId, String tokenType) {
        this.workerId = (workerId != null && !workerId.isBlank()) ? workerId.trim() : "grid-worker";
        this.workerIncarnationId = (workerIncarnationId != null && !workerIncarnationId.isBlank()) ? workerIncarnationId.trim() : null;
        this.tokenType = (tokenType != null && !tokenType.isBlank()) ? tokenType.trim() : "BOOTSTRAP";
        this.authorities = Collections.singleton(new SimpleGrantedAuthority(ROLE_GRID_WORKER));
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

    public String getTokenType() {
        return tokenType;
    }

    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        GridWorkerPrincipal that = (GridWorkerPrincipal) o;
        return Objects.equals(workerId, that.workerId) &&
                Objects.equals(workerIncarnationId, that.workerIncarnationId) &&
                Objects.equals(tokenType, that.tokenType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(workerId, workerIncarnationId, tokenType);
    }

    @Override
    public String toString() {
        return "GridWorkerPrincipal{" +
                "workerId='" + workerId + '\'' +
                ", workerIncarnationId='" + workerIncarnationId + '\'' +
                ", tokenType='" + tokenType + '\'' +
                ", authorities=" + authorities +
                '}';
    }
}
