package com.openautomate.service;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.ProjectDetailsResponse;
import com.openautomate.dto.ProjectSummaryResponse;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.ProjectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.FileSystemUtils;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ProjectServiceTest {

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ProjectRegistryService registryService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private OpenAutomateProperties properties;

    private com.openautomate.repository.entity.UserEntity ownerUser;

    @BeforeEach
    void setUp() {
        registryService.clear();
        userRepository.deleteAll();

        Path wsDir = properties.getDefaultWorkspacePath();
        FileSystemUtils.deleteRecursively(wsDir.toFile());

        ownerUser = new com.openautomate.repository.entity.UserEntity("admin@proj.test", "hash", "Admin User");
        ownerUser = userRepository.saveAndFlush(ownerUser);

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                ownerUser.getEmail(), null, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createProject_success() {
        CreateProjectRequest request = new CreateProjectRequest("SmokeTests", "Smoke tests suite", ProjectType.WEB, null);
        ProjectSummaryResponse response = projectService.createProject(request);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isNotBlank();
        assertThat(response.getName()).isEqualTo("SmokeTests");
        assertThat(response.getProjectType()).isEqualTo(ProjectType.WEB);

        // Verify listing includes project
        List<ProjectSummaryResponse> list = projectService.listProjects();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).getId()).isEqualTo(response.getId());

        // Verify details
        ProjectDetailsResponse details = projectService.getProjectDetails(response.getId());
        assertThat(details.isValid()).isTrue();
        assertThat(details.getFolders()).containsAll(ProjectFilesystemService.STANDARD_PROJECT_FOLDERS);
        assertThat(details.getDescriptor()).isNotNull();
        assertThat(details.getDescriptor().getName()).isEqualTo("SmokeTests");
    }

    @Test
    void createProject_unauthenticated_throwsAccessDenied() {
        SecurityContextHolder.clearContext();
        CreateProjectRequest request = new CreateProjectRequest("UnauthTests", "desc", ProjectType.WEB, null);
        assertThatThrownBy(() -> projectService.createProject(request))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Authentication required");
    }

    @Test
    void createProject_duplicateName_throwsConflict() {
        CreateProjectRequest request1 = new CreateProjectRequest("DuplicateName", "First", ProjectType.WEB, null);
        projectService.createProject(request1);

        CreateProjectRequest request2 = new CreateProjectRequest("DuplicateName", "Second", ProjectType.WEB, null);
        assertThatThrownBy(() -> projectService.createProject(request2))
                .isInstanceOf(ProjectConflictException.class)
                .hasMessageContaining("already registered");
    }

    @Test
    void unregisterProject_success() {
        CreateProjectRequest request = new CreateProjectRequest("ToUnregister", "desc", ProjectType.WEB, null);
        ProjectSummaryResponse created = projectService.createProject(request);

        projectService.unregisterProject(created.getId());
        assertThat(projectService.listProjects()).isEmpty();

        assertThatThrownBy(() -> projectService.getProjectDetails(created.getId()))
                .isInstanceOf(ProjectNotFoundException.class);
    }

    @Test
    void unregisterProject_notFound_throwsException() {
        assertThatThrownBy(() -> projectService.unregisterProject("non-existent-id"))
                .isInstanceOf(ProjectNotFoundException.class);
    }
}
