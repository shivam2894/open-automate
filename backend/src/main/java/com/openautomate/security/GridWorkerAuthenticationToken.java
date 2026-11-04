package com.openautomate.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;

/**
 * Authentication token for Grid Workers authenticated via bootstrap token or session token.
 */
public class GridWorkerAuthenticationToken extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;

    private final GridWorkerPrincipal principal;

    public GridWorkerAuthenticationToken(GridWorkerPrincipal principal) {
        super(principal.getAuthorities());
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public Object getPrincipal() {
        return this.principal;
    }
}

