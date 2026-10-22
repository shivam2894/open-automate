package com.openautomate.service;

import com.openautomate.dto.*;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.ProjectGitCredentialService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@DisplayName("Project Ownership and Import Operations Security Tests")
class ProjectImportOwnershipSecurityTest {

    @TempDir
    Path tempDir;

    @Mock
    private ProjectFilesystemService filesystemService;

    @Mock
    private ProjectRegistryService registryService;

    @Mock
    private GitRepositoryService gitRepositoryService;

    @Mock
    private ProjectGitCredentialService credentialService;

    @Mock
    private ProjectSecurityService securityService;

    private ProjectService projectService;
    private ProjectImportService importService;
    private AutoCloseable mocks;

    private UserEntity activeUser;
    private final UUID activeUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);

        activeUser = new UserEntity("dev@openautomate.local", "hashedPass", "Developer User");
        activeUser.setId(activeUserId);
        activeUser.setStatus(UserStatus.ACTIVE);

        when(securityService.getCurrentUser()).thenReturn(activeUser);

        when(filesystemService.resolveAndValidateProjectPath(any(), anyString()))
                .thenAnswer(inv -> tempDir.resolve((String) inv.getArgument(1)));
        when(filesystemService.resolveProjectPath(any(), anyString()))
                .thenAnswer(inv -> tempDir.resolve((String) inv.getArgument(1)));

        projectService = new ProjectService(
                filesystemService,
                registryService,
                gitRepositoryService,
                credentialService,
                securityService
        );

        importService = new ProjectImportService(
                filesystemService,
                registryService,
                gitRepositoryService,
                credentialService,
                securityService
        );
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mocks != null) {
            mocks.close();
        }
    }

    // --- 1. ProjectService.createProject ---

    @Test
    @DisplayName("createProject: Authenticated user derives authoritative ownerId")
    void createProject_derivesServerSideOwner() {
        CreateProjectRequest request = new CreateProjectRequest(
                "AuthProject", "Description", ProjectType.WEB, null
        );
        request.setGitOption(CreateProjectRequest.GitInitOption.INIT_LOCAL);
        request.setInitialBranch("main");

        when(registryService.findByName("AuthProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        ProjectSummaryResponse response = projectService.createProject(request);

        assertThat(response).isNotNull();
        assertThat(response.getName()).isEqualTo("AuthProject");

        ArgumentCaptor<Project> projectCaptor = ArgumentCaptor.forClass(Project.class);
        verify(registryService).save(projectCaptor.capture());
        Project saved = projectCaptor.getValue();

        assertThat(saved.getOwnerId()).isEqualTo(activeUserId);
        verify(filesystemService).initializeProjectDirectory(any(), eq(saved), eq(CreateProjectRequest.GitInitOption.INIT_LOCAL), eq("main"));
    }

    @Test
    @DisplayName("createProject: Rejects unauthenticated caller without creating filesystem directory or registry record")
    void createProject_unauthenticated_rejectedFailClosed() {
        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("Authentication required to access project resources"));

        CreateProjectRequest request = new CreateProjectRequest("UnauthProject", null, ProjectType.WEB, null);

        assertThatThrownBy(() -> projectService.createProject(request))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Authentication required");

        verifyNoInteractions(filesystemService);
        verifyNoInteractions(registryService);
    }

    @Test
    @DisplayName("createProject: Rejects suspended or deactivated caller without side effects")
    void createProject_suspendedUser_rejectedFailClosed() {
        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("User account is SUSPENDED; project access denied"));

        CreateProjectRequest request = new CreateProjectRequest("SuspendedProject", null, ProjectType.WEB, null);

        assertThatThrownBy(() -> projectService.createProject(request))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("SUSPENDED");

        verifyNoInteractions(filesystemService);
        verifyNoInteractions(registryService);
    }

    // --- 2. ProjectImportService.importFromGit ---

    @Test
    @DisplayName("importFromGit: Authenticated user derives authoritative ownerId")
    void importFromGit_derivesServerSideOwner() {
        GitImportRequest request = new GitImportRequest("GitProject", null, "https://github.com/test/repo.git", "main", null, null, false);
        when(registryService.findByName("GitProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        doAnswer(inv -> {
            Path target = inv.getArgument(0);
            Files.createDirectories(target);
            return null;
        }).when(gitRepositoryService).cloneRepository(any(), any(), any(), any(), any());

        ProjectSummaryResponse response = importService.importFromGit(request);

        assertThat(response).isNotNull();
        assertThat(response.getName()).isEqualTo("GitProject");

        ArgumentCaptor<Project> captor = ArgumentCaptor.forClass(Project.class);
        verify(registryService).save(captor.capture());
        assertThat(captor.getValue().getOwnerId()).isEqualTo(activeUserId);
    }

    @Test
    @DisplayName("importFromGit: Rejects unauthenticated caller before cloning or creating files")
    void importFromGit_unauthenticated_rejectedBeforeClone() {
        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("Authentication required to access project resources"));

        GitImportRequest request = new GitImportRequest("UnauthGit", null, "https://github.com/test/repo.git", "main", null, null, false);

        assertThatThrownBy(() -> importService.importFromGit(request))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Authentication required");

        verifyNoInteractions(gitRepositoryService);
        verifyNoInteractions(registryService);
    }

    @Test
    @DisplayName("importFromGit: Rejects suspended caller before cloning or creating files")
    void importFromGit_suspendedUser_rejectedBeforeClone() {
        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("User account is SUSPENDED; project access denied"));

        GitImportRequest request = new GitImportRequest("SuspendedGit", null, "https://github.com/test/repo.git", "main", null, null, false);

        assertThatThrownBy(() -> importService.importFromGit(request))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("SUSPENDED");

        verifyNoInteractions(gitRepositoryService);
        verifyNoInteractions(registryService);
    }

    // --- 3. ProjectImportService.importFromZip ---

    @Test
    @DisplayName("importFromZip: Authenticated user derives authoritative ownerId")
    void importFromZip_derivesServerSideOwner() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            ZipEntry entry = new ZipEntry("tests/test.yaml");
            zos.putNextEntry(entry);
            zos.write("name: Sample Test".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        MockMultipartFile file = new MockMultipartFile("file", "project.zip", "application/zip", baos.toByteArray());

        when(registryService.findByName("ZipProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        ProjectSummaryResponse response = importService.importFromZip(file, "ZipProject", null);

        assertThat(response).isNotNull();
        ArgumentCaptor<Project> captor = ArgumentCaptor.forClass(Project.class);
        verify(registryService).save(captor.capture());
        assertThat(captor.getValue().getOwnerId()).isEqualTo(activeUserId);
    }

    @Test
    @DisplayName("importFromZip: Rejects unauthenticated caller before unzipping")
    void importFromZip_unauthenticated_rejectedBeforeUnzip() {
        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("Authentication required to access project resources"));

        MockMultipartFile file = new MockMultipartFile("file", "test.zip", "application/zip", new byte[]{1, 2, 3});

        assertThatThrownBy(() -> importService.importFromZip(file, "UnauthZip", null))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Authentication required");

        verifyNoInteractions(registryService);
    }

    @Test
    @DisplayName("importFromZip: Rejects suspended caller before unzipping")
    void importFromZip_suspendedUser_rejectedBeforeUnzip() {
        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("User account is SUSPENDED; project access denied"));

        MockMultipartFile file = new MockMultipartFile("file", "test.zip", "application/zip", new byte[]{1, 2, 3});

        assertThatThrownBy(() -> importService.importFromZip(file, "SuspendedZip", null))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("SUSPENDED");

        verifyNoInteractions(registryService);
    }

    // --- 4. ProjectImportService.registerExistingProject ---

    @Test
    @DisplayName("registerExistingProject: Authenticated user derives authoritative ownerId")
    void registerExistingProject_derivesServerSideOwner() throws Exception {
        Path existingDir = tempDir.resolve("ExistingProject");
        Files.createDirectories(existingDir);

        when(registryService.findByName("ExistingProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        RegisterExistingProjectRequest req = new RegisterExistingProjectRequest(existingDir.toString(), "ExistingProject", "Desc");
        ProjectSummaryResponse response = importService.registerExistingProject(req);

        assertThat(response).isNotNull();
        ArgumentCaptor<Project> captor = ArgumentCaptor.forClass(Project.class);
        verify(registryService).save(captor.capture());
        assertThat(captor.getValue().getOwnerId()).isEqualTo(activeUserId);
    }

    @Test
    @DisplayName("registerExistingProject: Rejects unauthenticated caller before registering")
    void registerExistingProject_unauthenticated_rejected() throws Exception {
        Path existingDir = tempDir.resolve("ExistingProject2");
        Files.createDirectories(existingDir);

        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("Authentication required to access project resources"));

        RegisterExistingProjectRequest req = new RegisterExistingProjectRequest(existingDir.toString(), "ExistingProject2", "Desc");

        assertThatThrownBy(() -> importService.registerExistingProject(req))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Authentication required");

        verifyNoInteractions(registryService);
    }

    // --- 5. ProjectImportService.inspectDestination ---

    @Test
    @DisplayName("inspectDestination: Rejects unauthenticated caller")
    void inspectDestination_unauthenticated_rejected() {
        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("Authentication required to access project resources"));

        InspectDestinationRequest req = new InspectDestinationRequest("TargetProj", null, null, null, null, null);

        assertThatThrownBy(() -> importService.inspectDestination(req))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Authentication required");
    }

    @Test
    @DisplayName("inspectDestination: Rejects suspended caller")
    void inspectDestination_suspendedUser_rejected() {
        reset(securityService);
        when(securityService.getCurrentUser()).thenThrow(new AccessDeniedException("User account is SUSPENDED; project access denied"));

        InspectDestinationRequest req = new InspectDestinationRequest("TargetProj", null, null, null, null, null);

        assertThatThrownBy(() -> importService.inspectDestination(req))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("SUSPENDED");
    }
}
