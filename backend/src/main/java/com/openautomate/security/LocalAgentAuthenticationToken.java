package com.openautomate.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;

public class LocalAgentAuthenticationToken extends AbstractAuthenticationToken {

    private static final long serialVersionUID = 1L;
    private final LocalAgentPrincipal principal;

    public LocalAgentAuthenticationToken(LocalAgentPrincipal principal) {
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
        return principal;
    }
}
