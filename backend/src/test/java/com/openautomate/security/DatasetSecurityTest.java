package com.openautomate.security;

import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class DatasetSecurityTest {

    private ProjectJpaRepository projectRepository;
    private ProjectMembershipJpaRepository membershipRepository;
    private UserJpaRepository userRepository;
    private ProjectSecurityService securityService;

    private UserEntity user;
    private final String projectId = "proj-sec-test";

    @BeforeEach
    void setUp() {
        projectRepository = mock(ProjectJpaRepository.class);
        membershipRepository = mock(ProjectMembershipJpaRepository.class);
        userRepository = mock(UserJpaRepository.class);

        securityService = new ProjectSecurityService(projectRepository, membershipRepository, userRepository);

        user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail("user@example.com");
        user.setStatus(UserStatus.ACTIVE);

        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        when(userRepository.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));

        SecurityUser secUser = new SecurityUser(user);
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(secUser, null, secUser.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(projectRepository.existsById(projectId)).thenReturn(true);
    }

    @Test
    @DisplayName("OWNER has DATASET_READ, DATASET_WRITE, DATASET_DELETE")
    void testOwnerPermissions() {
        ProjectMembershipEntity membership = new ProjectMembershipEntity();
        membership.setProjectId(projectId);
        membership.setUser(user);
        membership.setRole(ProjectRole.OWNER);

        when(membershipRepository.findByProjectIdAndUserId(projectId, user.getId()))
                .thenReturn(Optional.of(membership));

        assertThatCode(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_READ)).doesNotThrowAnyException();
        assertThatCode(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE)).doesNotThrowAnyException();
        assertThatCode(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_DELETE)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("MAINTAINER has DATASET_READ, DATASET_WRITE, DATASET_DELETE")
    void testMaintainerPermissions() {
        ProjectMembershipEntity membership = new ProjectMembershipEntity();
        membership.setProjectId(projectId);
        membership.setUser(user);
        membership.setRole(ProjectRole.MAINTAINER);

        when(membershipRepository.findByProjectIdAndUserId(projectId, user.getId()))
                .thenReturn(Optional.of(membership));

        assertThatCode(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_READ)).doesNotThrowAnyException();
        assertThatCode(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE)).doesNotThrowAnyException();
        assertThatCode(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_DELETE)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("VIEWER has DATASET_READ but lacks DATASET_WRITE and DATASET_DELETE")
    void testViewerPermissions() {
        ProjectMembershipEntity membership = new ProjectMembershipEntity();
        membership.setProjectId(projectId);
        membership.setUser(user);
        membership.setRole(ProjectRole.VIEWER);

        when(membershipRepository.findByProjectIdAndUserId(projectId, user.getId()))
                .thenReturn(Optional.of(membership));

        assertThatCode(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_READ)).doesNotThrowAnyException();

        assertThatThrownBy(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Role VIEWER lacks permission DATASET_WRITE");

        assertThatThrownBy(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_DELETE))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Role VIEWER lacks permission DATASET_DELETE");
    }

    @Test
    @DisplayName("Cross-project IDOR access is rejected when user is not a member")
    void testCrossProjectAccessDenied() {
        when(membershipRepository.findByProjectIdAndUserId(projectId, user.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> securityService.requirePermission(projectId, ProjectPermission.DATASET_READ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("not a member of project");
    }
}
