package com.openautomate.service.auth;

import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.ApiTokenAuthenticationToken;
import com.openautomate.security.SecurityUser;
import com.openautomate.security.ServiceAccountPrincipal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Authoritative security service evaluating project-level roles, memberships, and permissions.
 * Guarantees zero silent bypass, strict project tenancy, and cross-project IDOR prevention.
 */
@Service
public class ProjectSecurityService {

    private static final Logger log = LoggerFactory.getLogger(ProjectSecurityService.class);

    private final ProjectJpaRepository projectRepository;
    private final ProjectMembershipJpaRepository membershipRepository;
    private final UserJpaRepository userRepository;

    public ProjectSecurityService(ProjectJpaRepository projectRepository,
                                  ProjectMembershipJpaRepository membershipRepository,
                                  UserJpaRepository userRepository) {
        this.projectRepository = projectRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
    }

    /**
     * Resolves the current authenticated user from Spring Security context and database.
     * Fails closed if unauthenticated or if the account is no longer ACTIVE.
     */
    @Transactional(readOnly = true)
    public UserEntity getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            throw new AccessDeniedException("Authentication required to access project resources");
        }

        if (auth.getPrincipal() instanceof ServiceAccountPrincipal sa) {
            throw new AccessDeniedException("Operation requires interactive human user; service account '" + sa.getServiceAccountName() + "' cannot perform this operation");
        }

        UUID userId = null;
        String email = null;

        if (auth.getPrincipal() instanceof SecurityUser securityUser) {
            userId = securityUser.getId();
            email = securityUser.getUsername();
        } else if (auth.getPrincipal() instanceof org.springframework.security.core.userdetails.UserDetails userDetails) {
            email = userDetails.getUsername();
        } else if (auth.getPrincipal() instanceof String principalStr) {
            email = principalStr;
        } else {
            email = auth.getName();
        }

        UserEntity user;
        if (userId != null) {
            user = userRepository.findById(userId)
                    .orElseThrow(() -> new AccessDeniedException("Authenticated user record not found"));
        } else if (email != null) {
            final String normalizedEmail = email.toLowerCase().trim();
            user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                    .orElseThrow(() -> new AccessDeniedException("Authenticated user record not found: " + normalizedEmail));
        } else {
            throw new AccessDeniedException("Authentication required to access project resources");
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccessDeniedException("User account is " + user.getStatus() + "; project access denied");
        }

        return user;
    }

    /**
     * Returns the UUID of the current authenticated active user.
     */
    @Transactional(readOnly = true)
    public UUID getCurrentUserId() {
        return getCurrentUser().getId();
    }

    /**
     * Resolves the current user's role in the given project, if they are a member.
     */
    @Transactional(readOnly = true)
    public Optional<ProjectRole> getCurrentUserProjectRole(String projectId) {
        if (projectId == null || projectId.trim().isEmpty()) {
            return Optional.empty();
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof ServiceAccountPrincipal sa) {
            if (projectId.equals(sa.getProjectId())) {
                return Optional.ofNullable(sa.getRole());
            }
            return Optional.empty();
        }

        try {
            UserEntity user = getCurrentUser();
            return membershipRepository.findByProjectIdAndUserId(projectId, user.getId())
                    .map(ProjectMembershipEntity::getRole);
        } catch (AccessDeniedException ex) {
            return Optional.empty();
        }
    }

    /**
     * Checks if the current user is a member of the project.
     */
    @Transactional(readOnly = true)
    public boolean isProjectMember(String projectId) {
        return getCurrentUserProjectRole(projectId).isPresent();
    }

    /**
     * Evaluates whether the current user has the specified permission on the project.
     * Platform administrators do NOT silently bypass project membership.
     */
    @Transactional(readOnly = true)
    public boolean hasPermission(String projectId, ProjectPermission permission) {
        if (projectId == null || permission == null) {
            return false;
        }

        if (!projectRepository.existsById(projectId)) {
            return false;
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof ApiTokenAuthenticationToken) {
            if (permission == ProjectPermission.PROJECT_DELETE ||
                permission == ProjectPermission.OWNERSHIP_TRANSFER ||
                permission == ProjectPermission.GIT_CREDENTIAL_MANAGE) {
                return false;
            }
        }

        if (auth != null && auth.getPrincipal() instanceof ServiceAccountPrincipal sa) {
            if (!projectId.equals(sa.getProjectId())) {
                return false;
            }
            if (!permission.isAllowedFor(sa.getRole())) {
                return false;
            }
            return sa.hasScope(permission.name());
        }

        Optional<ProjectRole> roleOpt = getCurrentUserProjectRole(projectId);
        return roleOpt.map(permission::isAllowedFor).orElse(false);
    }

    /**
     * Enforces that the current user has the specified permission on the project.
     * Throws ProjectNotFoundException if the project does not exist.
     * Throws AccessDeniedException if the user lacks the permission or membership.
     */
    @Transactional(readOnly = true)
    public void requirePermission(String projectId, ProjectPermission permission) {
        if (projectId == null || !projectRepository.existsById(projectId)) {
            throw new ProjectNotFoundException("Project not found: " + projectId);
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof ApiTokenAuthenticationToken) {
            if (permission == ProjectPermission.PROJECT_DELETE ||
                permission == ProjectPermission.OWNERSHIP_TRANSFER ||
                permission == ProjectPermission.GIT_CREDENTIAL_MANAGE) {
                log.warn("Prohibited operation for machine/API token: {}", permission);
                throw new AccessDeniedException("Prohibited operation for API token: " + permission.name());
            }
        }

        if (auth != null && auth.getPrincipal() instanceof ServiceAccountPrincipal sa) {
            if (!projectId.equals(sa.getProjectId())) {
                log.warn("Access denied: Service account '{}' belongs to project '{}', attempted cross-project access on '{}'",
                        sa.getServiceAccountName(), sa.getProjectId(), projectId);
                throw new AccessDeniedException("You are not a member of project: " + projectId);
            }

            if (!permission.isAllowedFor(sa.getRole())) {
                log.warn("Access denied: Service account '{}' with role {} lacks permission {} on project '{}'",
                        sa.getServiceAccountName(), sa.getRole(), permission, projectId);
                throw new AccessDeniedException("Role " + sa.getRole() + " lacks permission " + permission.name() + " on project: " + projectId);
            }

            if (!sa.hasScope(permission.name())) {
                throw new AccessDeniedException("Token lacks required scope: " + permission.name());
            }
            return;
        }

        UserEntity user = getCurrentUser();
        Optional<ProjectRole> roleOpt = membershipRepository.findByProjectIdAndUserId(projectId, user.getId())
                .map(ProjectMembershipEntity::getRole);

        if (roleOpt.isEmpty()) {
            log.warn("Access denied: User '{}' ({}) is not a member of project '{}'",
                    user.getEmail(), user.getId(), projectId);
            throw new AccessDeniedException("You are not a member of project: " + projectId);
        }

        ProjectRole role = roleOpt.get();
        if (!permission.isAllowedFor(role)) {
            log.warn("Access denied: User '{}' with role {} lacks permission {} on project '{}'",
                    user.getEmail(), role, permission, projectId);
            throw new AccessDeniedException("Role " + role + " lacks permission " + permission.name() + " on project: " + projectId);
        }
    }

    /**
     * Enforces project membership and permission for an explicit user ID (e.g., Personal Agent owner
     * or execution-dispatch owner) without relying on an interactive SecurityContextHolder user principal.
     */
    @Transactional(readOnly = true)
    public UserEntity requirePermission(UUID userId, String projectId, ProjectPermission permission) {
        if (projectId == null || !projectRepository.existsById(projectId)) {
            throw new ProjectNotFoundException("Project not found: " + projectId);
        }
        if (userId == null) {
            throw new AccessDeniedException("User ID is required for project permission: " + permission.name());
        }
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new AccessDeniedException("User record not found: " + userId));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AccessDeniedException("User account is " + user.getStatus() + "; project access denied");
        }
        ProjectRole role = membershipRepository.findByProjectIdAndUserId(projectId, userId)
                .map(ProjectMembershipEntity::getRole)
                .orElseThrow(() -> new AccessDeniedException("You are not a member of project: " + projectId));
        if (!permission.isAllowedFor(role)) {
            throw new AccessDeniedException("Role " + role + " lacks permission " + permission.name() + " on project: " + projectId);
        }
        return user;
    }

    /**
     * Returns project IDs accessible by the current user.
     */
    @Transactional(readOnly = true)
    public List<String> getAccessibleProjectIds() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof ServiceAccountPrincipal sa) {
            return List.of(sa.getProjectId());
        }

        try {
            UserEntity user = getCurrentUser();
            return membershipRepository.findByUserId(user.getId()).stream()
                    .map(ProjectMembershipEntity::getProjectId)
                    .toList();
        } catch (AccessDeniedException ex) {
            return java.util.Collections.emptyList();
        }
    }

    /**
     * Validates that a nested resource (test case, test object, execution, artifact, session)
     * genuinely belongs to the target project. Prevents cross-project IDOR attacks.
     */
    public void verifyResourceBelongsToProject(String resourceProjectId, String targetProjectId, String resourceType, String resourceId) {
        if (resourceProjectId == null || !resourceProjectId.equals(targetProjectId)) {
            log.warn("Cross-project IDOR attempt detected: {} '{}' belongs to project '{}', but request specified project '{}'",
                    resourceType, resourceId, resourceProjectId, targetProjectId);
            throw new AccessDeniedException("Resource " + resourceType + " '" + resourceId + "' does not belong to project '" + targetProjectId + "'");
        }
    }
}
