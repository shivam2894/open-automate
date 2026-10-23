package com.openautomate.security;

import com.openautomate.model.auth.ProjectRole;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.*;

/**
 * Spring Security principal representing a project-scoped Service Account machine identity.
 */
public class ServiceAccountPrincipal implements UserDetails {

    private final UUID serviceAccountId;
    private final String serviceAccountName;
    private final String projectId;
    private final ProjectRole role;
    private final Set<String> scopes;
    private final Set<GrantedAuthority> authorities;

    public ServiceAccountPrincipal(UUID serviceAccountId, String serviceAccountName, String projectId,
                                   ProjectRole role, Set<String> scopes) {
        this.serviceAccountId = serviceAccountId;
        this.serviceAccountName = serviceAccountName;
        this.projectId = projectId;
        this.role = role;
        this.scopes = scopes != null ? Collections.unmodifiableSet(scopes) : Collections.emptySet();

        Set<GrantedAuthority> auths = new HashSet<>();
        auths.add(new SimpleGrantedAuthority("ROLE_SERVICE_ACCOUNT"));
        if (role != null) {
            auths.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        }
        this.authorities = Collections.unmodifiableSet(auths);
    }

    public UUID getServiceAccountId() {
        return serviceAccountId;
    }

    public String getServiceAccountName() {
        return serviceAccountName;
    }

    public String getProjectId() {
        return projectId;
    }

    public ProjectRole getRole() {
        return role;
    }

    public Set<String> getScopes() {
        return scopes;
    }

    public boolean hasScope(String requiredScope) {
        if (scopes.isEmpty()) {
            return true; // No scope restrictions configured -> inherits full role permissions
        }
        return scopes.contains(requiredScope) || scopes.contains("*");
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return ""; // No password
    }

    @Override
    public String getUsername() {
        return "sa:" + serviceAccountName + "@" + projectId;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
