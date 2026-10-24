package com.openautomate.service;

import com.openautomate.dto.GitImportRequest;
import com.openautomate.dto.ProjectSummaryResponse;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.ProjectGitCredentialService;
import org.eclipse.jgit.api.Git;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.util.FileSystemUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProjectImportServiceTest {

    @TempDir
    Path tempDir;

    private ProjectFilesystemService filesystemService;
    private GitRepositoryService gitRepositoryService;

    @Mock
    private ProjectRegistryService registryService;

    @Mock
    private ProjectGitCredentialService credentialService;

    @Mock
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    private ProjectImportService importService;
    private AutoCloseable mocks;
    private com.openautomate.repository.entity.UserEntity currentUser;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        gitRepositoryService = new GitRepositoryService();
        filesystemService = mock(ProjectFilesystemService.class);

        currentUser = new com.openautomate.repository.entity.UserEntity(
                "user@openautomate.local", "hashedPass", "Test User"
        );
        currentUser.setId(UUID.randomUUID());
        currentUser.setStatus(com.openautomate.model.auth.UserStatus.ACTIVE);
        when(securityService.getCurrentUser()).thenReturn(currentUser);

        when(filesystemService.resolveAndValidateProjectPath(any(), anyString()))
                .thenAnswer(inv -> tempDir.resolve((String) inv.getArgument(1)));
        when(filesystemService.resolveProjectPath(any(), anyString()))
                .thenAnswer(inv -> tempDir.resolve((String) inv.getArgument(1)));
        doAnswer(inv -> {
            Path p = inv.getArgument(0);
            FileSystemUtils.deleteRecursively(p.toFile());
            return null;
        }).when(filesystemService).deleteProjectDirectory(any());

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

    @Test
    @DisplayName("importFromGit clones remote repository and registers project")
    void importFromGit_success() throws Exception {
        // Create a local bare repository as our test remote
        Path bareRepoDir = tempDir.resolve("remote-repo.git");
        Git.init().setBare(true).setDirectory(bareRepoDir.toFile()).call().close();

        // Populate bare repo by pushing an initial commit from a working repo
        Path workDir = tempDir.resolve("work-seed");
        try (Git seedGit = Git.init().setDirectory(workDir.toFile()).setInitialBranch("main").call()) {
            Files.writeString(workDir.resolve("README.md"), "# Test Seed");
            seedGit.add().addFilepattern(".").call();
            seedGit.commit().setMessage("Seed initial commit").setAuthor("Test", "test@local").call();
            seedGit.remoteAdd().setName("origin").setUri(new org.eclipse.jgit.transport.URIish(bareRepoDir.toUri().toString())).call();
            seedGit.push().setRemote("origin").call();
        }

        when(registryService.findByName("ClonedProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        GitImportRequest req = new GitImportRequest(
                "ClonedProject",
                null,
                bareRepoDir.toUri().toString(),
                "main",
                null,
                null,
                false
        );

        ProjectSummaryResponse res = importService.importFromGit(req);

        assertThat(res).isNotNull();
        assertThat(res.getName()).isEqualTo("ClonedProject");

        Path projectDir = tempDir.resolve("ClonedProject");
        assertThat(Files.exists(projectDir)).isTrue();
        assertThat(Files.exists(projectDir.resolve(".git"))).isTrue();
        assertThat(Files.exists(projectDir.resolve("automate.yaml"))).isTrue();
        assertThat(Files.exists(projectDir.resolve("README.md"))).isTrue();

        verify(registryService, times(1)).save(any(Project.class));
    }

    @Test
    @DisplayName("importFromGit with overwriteExisting=true deletes existing directory and clones fresh")
    void importFromGit_withOverwriteExisting_deletesOldFilesAndClonesFresh() throws Exception {
        // Create bare repo
        Path bareRepoDir = tempDir.resolve("remote-repo-overwrite.git");
        Git.init().setBare(true).setDirectory(bareRepoDir.toFile()).call().close();

        Path workDir = tempDir.resolve("work-seed-overwrite");
        try (Git seedGit = Git.init().setDirectory(workDir.toFile()).setInitialBranch("main").call()) {
            Files.writeString(workDir.resolve("NEW_REMOTE.md"), "# From Fresh Git Clone");
            seedGit.add().addFilepattern(".").call();
            seedGit.commit().setMessage("Seed fresh commit").setAuthor("Test", "test@local").call();
            seedGit.remoteAdd().setName("origin").setUri(new org.eclipse.jgit.transport.URIish(bareRepoDir.toUri().toString())).call();
            seedGit.push().setRemote("origin").call();
        }

        // Create an existing leftover directory on disk with old files
        Path existingDir = tempDir.resolve("OverwriteProject");
        Files.createDirectories(existingDir);
        Files.writeString(existingDir.resolve("stale_old_file.txt"), "stale content to be deleted");

        when(registryService.findByName("OverwriteProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        GitImportRequest req = new GitImportRequest(
                "OverwriteProject",
                null,
                bareRepoDir.toUri().toString(),
                "main",
                null,
                null,
                false,
                false,
                true // overwriteExisting = true
        );

        ProjectSummaryResponse res = importService.importFromGit(req);

        assertThat(res).isNotNull();
        assertThat(res.getName()).isEqualTo("OverwriteProject");

        // Old file must be deleted, fresh remote file must exist
        assertThat(Files.exists(existingDir.resolve("stale_old_file.txt"))).isFalse();
        assertThat(Files.exists(existingDir.resolve("NEW_REMOTE.md"))).isTrue();
        assertThat(Files.exists(existingDir.resolve(".git"))).isTrue();
        assertThat(Files.exists(existingDir.resolve("automate.yaml"))).isTrue();
    }

    @Test
    @DisplayName("importFromGit with overwriteExisting=false throws ProjectConflictException when directory exists")
    void importFromGit_withoutOverwriteExisting_throwsConflict() throws Exception {
        Path existingDir = tempDir.resolve("ConflictProject");
        Files.createDirectories(existingDir);

        when(registryService.findByName("ConflictProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        GitImportRequest req = new GitImportRequest(
                "ConflictProject",
                null,
                "https://github.com/test/repo.git",
                "main",
                null,
                null,
                false,
                false,
                false
        );

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> importService.importFromGit(req))
                .isInstanceOf(com.openautomate.exception.ProjectConflictException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    @DisplayName("importFromZip extracts archive, initializes Git if missing, and registers project")
    void importFromZip_success() throws Exception {
        // Create an in-memory zip
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            ZipEntry entry = new ZipEntry("tests/login.yaml");
            zos.putNextEntry(entry);
            zos.write("name: Login Test".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        MockMultipartFile file = new MockMultipartFile("file", "project.zip", "application/zip", baos.toByteArray());

        when(registryService.findByName("ZipProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        ProjectSummaryResponse res = importService.importFromZip(file, "ZipProject", null);

        assertThat(res).isNotNull();
        assertThat(res.getName()).isEqualTo("ZipProject");

        Path projectDir = tempDir.resolve("ZipProject");
        assertThat(Files.exists(projectDir)).isTrue();
        assertThat(Files.exists(projectDir.resolve("tests/login.yaml"))).isTrue();
        assertThat(Files.exists(projectDir.resolve("automate.yaml"))).isTrue();
        assertThat(Files.exists(projectDir.resolve(".git"))).isTrue();

        verify(registryService, times(1)).save(any(Project.class));
    }

    @Test
    @DisplayName("importFromZip strictly rejects Zip Slip attacks and deletes directory")
    void importFromZip_zipSlipRejected() throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            ZipEntry entry = new ZipEntry("../../evil.sh");
            zos.putNextEntry(entry);
            zos.write("echo pwned".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        MockMultipartFile file = new MockMultipartFile("file", "malicious.zip", "application/zip", baos.toByteArray());

        when(registryService.findByName("MaliciousProject")).thenReturn(Optional.empty());
        when(registryService.findByPath(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> importService.importFromZip(file, "MaliciousProject", null))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Zip Slip attack detected");

        Path projectDir = tempDir.resolve("MaliciousProject");
        assertThat(Files.exists(projectDir)).isFalse();
    }
}
