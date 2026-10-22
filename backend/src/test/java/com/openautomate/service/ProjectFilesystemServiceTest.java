package com.openautomate.service;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectDescriptor;
import com.openautomate.model.ProjectType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProjectFilesystemServiceTest {

    private OpenAutomateProperties properties;
    private ProjectFilesystemService filesystemService;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        properties = new OpenAutomateProperties();
        properties.setDefaultWorkspace(tempDir.resolve("default-workspace").toString());
        properties.setAllowedWorkspaces(List.of(tempDir.toString()));
        filesystemService = new ProjectFilesystemService(properties);
    }

    @Test
    void resolveAndValidateProjectPath_validProject_resolvesToChildOfWorkspace() {
        Path resolved = filesystemService.resolveAndValidateProjectPath(null, "TestProject");

        assertThat(resolved).isNotNull();
        assertThat(resolved.getFileName().toString()).isEqualTo("TestProject");
        assertThat(resolved.getParent()).isEqualTo(properties.getDefaultWorkspacePath());
    }

    @Test
    void resolveAndValidateProjectPath_pathTraversal_throwsException() {
        assertThatThrownBy(() -> filesystemService.resolveAndValidateProjectPath(null, "../EscapeDir"))
                .isInstanceOf(ProjectValidationException.class)
                .hasMessageContaining("illegal path traversal");

        assertThatThrownBy(() -> filesystemService.resolveAndValidateProjectPath(null, "foo/bar"))
                .isInstanceOf(ProjectValidationException.class);
    }

    @Test
    void resolveAndValidateProjectPath_existingDirectory_throwsConflictException() throws IOException {
        Path defaultWs = properties.getDefaultWorkspacePath();
        Files.createDirectories(defaultWs);
        Files.createDirectories(defaultWs.resolve("ExistingProject"));

        assertThatThrownBy(() -> filesystemService.resolveAndValidateProjectPath(null, "ExistingProject"))
                .isInstanceOf(ProjectConflictException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void initializeProjectDirectory_createsStandardFoldersAndDescriptor() {
        Path projectPath = filesystemService.resolveAndValidateProjectPath(null, "FullProject");
        Project project = new Project(
                "p-1",
                "FullProject",
                "Sample description",
                ProjectType.WEB,
                projectPath.toString(),
                Instant.now(),
                Instant.now()
        );

        filesystemService.initializeProjectDirectory(projectPath, project);

        // Verify root directory
        assertThat(Files.isDirectory(projectPath)).isTrue();

        // Verify standard folders
        for (String folder : ProjectFilesystemService.STANDARD_PROJECT_FOLDERS) {
            assertThat(Files.isDirectory(projectPath.resolve(folder)))
                    .as("Folder " + folder + " should exist")
                    .isTrue();
        }

        // Verify automate.yaml descriptor
        Path descriptorPath = projectPath.resolve("automate.yaml");
        assertThat(Files.exists(descriptorPath)).isTrue();

        ProjectDescriptor descriptor = filesystemService.readDescriptor(projectPath);
        assertThat(descriptor).isNotNull();
        assertThat(descriptor.getName()).isEqualTo("FullProject");
        assertThat(descriptor.getDescription()).isEqualTo("Sample description");
        assertThat(descriptor.getProjectType()).isEqualTo("WEB");
        assertThat(descriptor.getSchemaVersion()).isEqualTo("1.0");

        List<String> existingFolders = filesystemService.getExistingProjectFolders(projectPath);
        assertThat(existingFolders).containsAll(ProjectFilesystemService.STANDARD_PROJECT_FOLDERS);
        assertThat(filesystemService.isProjectDirectoryValid(projectPath)).isTrue();
    }
}
