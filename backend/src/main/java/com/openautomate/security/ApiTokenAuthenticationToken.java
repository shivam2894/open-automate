package com.openautomate.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;
import java.util.UUID;

/**
 * Spring Security Authentication token for machine identities and PATs authenticated via Bearer tokens.
 */
public class ApiTokenAuthenticationToken extends AbstractAuthenticationToken {

    private final Object principal;
    private final UUID tokenId;
    private final String tokenType; // 'SERVICE_ACCOUNT' or 'PERSONAL_ACCESS'

    public ApiTokenAuthenticationToken(Object principal, UUID tokenId, String tokenType,
                                      Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.principal = principal;
        this.tokenId = tokenId;
        this.tokenType = tokenType;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return ""; // Never store raw credential
    }

    @Override
    public Object getPrincipal() {
        return principal;
    }

    public UUID getTokenId() {
        return tokenId;
    }

    public String getTokenType() {
        return tokenType;
    }

    public boolean isMachineToken() {
        return "SERVICE_ACCOUNT".equalsIgnoreCase(tokenType) || principal instanceof ServiceAccountPrincipal;
    }
}
