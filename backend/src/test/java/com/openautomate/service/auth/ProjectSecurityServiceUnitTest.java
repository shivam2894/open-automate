package com.openautomate.service.auth;

import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.SecurityUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProjectSecurityServiceUnitTest {

    @Mock
    private ProjectJpaRepository projectRepository;

    @Mock
    private ProjectMembershipJpaRepository membershipRepository;

    @Mock
    private UserJpaRepository userRepository;

    private ProjectSecurityService securityService;

    private final String projectId = "proj-unit-1";
    private final UUID userId = UUID.randomUUID();
    private UserEntity user;

    @BeforeEach
    void setUp() {
        securityService = new ProjectSecurityService(projectRepository, membershipRepository, userRepository);
        user = new UserEntity("test@openautomate.local", "hashedPass", "Test User");
        user.setId(userId);
        user.setStatus(UserStatus.ACTIVE);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateUser(PlatformRole platformRole) {
        user.getRoles().clear();
        user.addRole(platformRole);
        SecurityUser securityUser = new SecurityUser(user);
        TestingAuthenticationToken auth = new TestingAuthenticationToken(securityUser, null, securityUser.getAuthorities());
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);
        lenient().when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }

    @Test
    @DisplayName("Platform administrator without project membership is denied access")
    void platformAdminWithoutMembership_denied() {
        authenticateUser(PlatformRole.ROLE_ADMIN);
        when(projectRepository.existsById(projectId)).thenReturn(true);
        when(membershipRepository.findByProjectIdAndUserId(projectId, userId)).thenReturn(Optional.empty());

        assertThat(securityService.hasPermission(projectId, ProjectPermission.PROJECT_READ)).isFalse();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.TEST_CASE_WRITE)).isFalse();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.OBJECT_WRITE)).isFalse();

        assertThatThrownBy(() -> securityService.requirePermission(projectId, ProjectPermission.PROJECT_READ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("You are not a member of project");
    }

    @Test
    @DisplayName("OWNER has full authoring, read, write, and deletion permissions")
    void ownerRole_hasAllPermissions() {
        authenticateUser(PlatformRole.ROLE_USER);
        when(projectRepository.existsById(projectId)).thenReturn(true);
        ProjectMembershipEntity membership = new ProjectMembershipEntity(projectId, userId, ProjectRole.OWNER);
        when(membershipRepository.findByProjectIdAndUserId(projectId, userId)).thenReturn(Optional.of(membership));

        assertThat(securityService.hasPermission(projectId, ProjectPermission.PROJECT_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.PROJECT_DELETE)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.TEST_CASE_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.TEST_CASE_WRITE)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.OBJECT_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.OBJECT_WRITE)).isTrue();

        securityService.requirePermission(projectId, ProjectPermission.PROJECT_READ);
        securityService.requirePermission(projectId, ProjectPermission.PROJECT_DELETE);
        securityService.requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
    }

    @Test
    @DisplayName("MAINTAINER has authoring and read permissions but lacks PROJECT_DELETE")
    void maintainerRole_authoringAllowed_destructiveDenied() {
        authenticateUser(PlatformRole.ROLE_USER);
        when(projectRepository.existsById(projectId)).thenReturn(true);
        ProjectMembershipEntity membership = new ProjectMembershipEntity(projectId, userId, ProjectRole.MAINTAINER);
        when(membershipRepository.findByProjectIdAndUserId(projectId, userId)).thenReturn(Optional.of(membership));

        assertThat(securityService.hasPermission(projectId, ProjectPermission.PROJECT_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.TEST_CASE_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.TEST_CASE_WRITE)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.OBJECT_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.OBJECT_WRITE)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.PROJECT_DELETE)).isFalse();

        assertThatThrownBy(() -> securityService.requirePermission(projectId, ProjectPermission.PROJECT_DELETE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("lacks permission PROJECT_DELETE");
    }

    @Test
    @DisplayName("VIEWER has read permissions but lacks TEST_CASE_WRITE, OBJECT_WRITE, and PROJECT_DELETE")
    void viewerRole_readAllowed_mutationsDenied() {
        authenticateUser(PlatformRole.ROLE_USER);
        when(projectRepository.existsById(projectId)).thenReturn(true);
        ProjectMembershipEntity membership = new ProjectMembershipEntity(projectId, userId, ProjectRole.VIEWER);
        when(membershipRepository.findByProjectIdAndUserId(projectId, userId)).thenReturn(Optional.of(membership));

        assertThat(securityService.hasPermission(projectId, ProjectPermission.PROJECT_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.TEST_CASE_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.OBJECT_READ)).isTrue();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.TEST_CASE_WRITE)).isFalse();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.OBJECT_WRITE)).isFalse();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.PROJECT_DELETE)).isFalse();

        assertThatThrownBy(() -> securityService.requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("lacks permission TEST_CASE_WRITE");

        assertThatThrownBy(() -> securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("lacks permission OBJECT_WRITE");
    }

    @Test
    @DisplayName("requirePermission throws ProjectNotFoundException when project does not exist")
    void requirePermission_projectNotFound() {
        when(projectRepository.existsById("nonexistent")).thenReturn(false);

        assertThatThrownBy(() -> securityService.requirePermission("nonexistent", ProjectPermission.PROJECT_READ))
                .isInstanceOf(ProjectNotFoundException.class)
                .hasMessageContaining("Project not found: nonexistent");
    }

    @Test
    @DisplayName("verifyResourceBelongsToProject prevents cross-project IDOR substitution")
    void verifyResourceBelongsToProject_detectsIdor() {
        // Matching project succeeds
        securityService.verifyResourceBelongsToProject("proj-1", "proj-1", "TestCase", "tc-1");

        // Mismatched project throws AccessDeniedException
        assertThatThrownBy(() -> securityService.verifyResourceBelongsToProject("proj-2", "proj-1", "TestCase", "tc-1"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("does not belong to project 'proj-1'");
    }

    @Test
    @DisplayName("getCurrentUser fails closed when account is not ACTIVE")
    void getCurrentUser_failsClosedWhenNotActive() {
        authenticateUser(PlatformRole.ROLE_USER);
        user.setStatus(UserStatus.SUSPENDED);

        assertThatThrownBy(() -> securityService.getCurrentUser())
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("User account is SUSPENDED; project access denied");
    }

    @Test
    @DisplayName("hasPermission fails closed (returns false) when unauthenticated")
    void hasPermission_unauthenticated_returnsFalse() {
        SecurityContextHolder.clearContext();
        when(projectRepository.existsById(projectId)).thenReturn(true);

        assertThat(securityService.hasPermission(projectId, ProjectPermission.PROJECT_READ)).isFalse();
        assertThat(securityService.hasPermission(projectId, ProjectPermission.TEST_CASE_WRITE)).isFalse();
    }

    @Test
    @DisplayName("requirePermission throws AccessDeniedException when unauthenticated")
    void requirePermission_unauthenticated_throwsAccessDenied() {
        SecurityContextHolder.clearContext();
        when(projectRepository.existsById(projectId)).thenReturn(true);

        assertThatThrownBy(() -> securityService.requirePermission(projectId, ProjectPermission.PROJECT_READ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Authentication required");
    }

    @Test
    @DisplayName("getAccessibleProjectIds returns empty list when unauthenticated")
    void getAccessibleProjectIds_unauthenticated_returnsEmpty() {
        SecurityContextHolder.clearContext();

        assertThat(securityService.getAccessibleProjectIds()).isEmpty();
    }

    @Test
    @DisplayName("getAccessibleProjectIds returns user project memberships when authenticated")
    void getAccessibleProjectIds_authenticated_returnsProjects() {
        authenticateUser(PlatformRole.ROLE_USER);
        ProjectMembershipEntity m1 = new ProjectMembershipEntity("p-1", userId, ProjectRole.OWNER);
        ProjectMembershipEntity m2 = new ProjectMembershipEntity("p-2", userId, ProjectRole.VIEWER);
        when(membershipRepository.findByUserId(userId)).thenReturn(java.util.List.of(m1, m2));

        assertThat(securityService.getAccessibleProjectIds()).containsExactly("p-1", "p-2");
    }
}
