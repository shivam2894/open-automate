package com.openautomate.service.data;

import com.openautomate.dto.data.DatasetMetadataDto;
import com.openautomate.dto.data.DatasetUploadResponse;
import com.openautomate.exception.DatasetConflictException;
import com.openautomate.exception.DatasetInUseException;
import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.data.format.DatasetFormatRegistry;
import com.openautomate.service.git.GitRepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ProjectDatasetServiceTest {

    @TempDir
    Path tempWorkspace;

    private ProjectRegistryService projectRegistryService;
    private ProjectSecurityService projectSecurityService;
    private GitRepositoryService gitRepositoryService;
    private DatasetJpaRepository datasetRepository;
    private SuiteExecutionJpaRepository suiteExecutionRepository;
    private DatasetFormatRegistry formatRegistry;
    private SecurityAuditService securityAuditService;
    private ProjectDatasetService datasetService;

    private Project testProject;
    private Path projectDataDir;

    @BeforeEach
    void setUp() throws IOException {
        projectRegistryService = mock(ProjectRegistryService.class);
        projectSecurityService = mock(ProjectSecurityService.class);
        gitRepositoryService = mock(GitRepositoryService.class);
        datasetRepository = mock(DatasetJpaRepository.class);
        suiteExecutionRepository = mock(SuiteExecutionJpaRepository.class);
        formatRegistry = new DatasetFormatRegistry();
        securityAuditService = mock(SecurityAuditService.class);

        when(gitRepositoryService.getProjectLock(any(Path.class))).thenReturn(new ReentrantLock());

        datasetService = new ProjectDatasetService(
                projectRegistryService,
                projectSecurityService,
                gitRepositoryService,
                datasetRepository,
                suiteExecutionRepository,
                formatRegistry,
                securityAuditService
        );

        testProject = new Project();
        testProject.setId("proj-1");
        testProject.setName("Test Project");
        testProject.setPath(tempWorkspace.toString());

        projectDataDir = tempWorkspace.resolve("data");
        Files.createDirectories(projectDataDir);

        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(testProject));

        UserEntity mockUser = new UserEntity();
        mockUser.setId(UUID.randomUUID());
        mockUser.setEmail("tester@openautomate.local");
        when(projectSecurityService.getCurrentUser()).thenReturn(mockUser);
        when(projectSecurityService.getCurrentUserId()).thenReturn(mockUser.getId());
    }

    @Test
    @DisplayName("uploadDataset successfully stores CSV in workspace and persists metadata")
    void testUploadCsvSuccess() {
        String csvContent = "username,role\nadmin,ADMIN\njohn,USER\n";
        MockMultipartFile file = new MockMultipartFile("file", "users.csv", "text/csv", csvContent.getBytes());

        when(datasetRepository.findByProjectIdAndStoragePath("proj-1", "data/users.csv")).thenReturn(Optional.empty());
        when(datasetRepository.save(any(DatasetEntity.class))).thenAnswer(invocation -> {
            DatasetEntity e = invocation.getArgument(0);
            e.setId("ds-1");
            return e;
        });

        DatasetUploadResponse response = datasetService.uploadDataset("proj-1", file, "CSV", false);

        assertThat(response).isNotNull();
        assertThat(response.getFileName()).isEqualTo("users.csv");
        assertThat(response.getRelativePath()).isEqualTo("data/users.csv");
        assertThat(response.getFormat()).isEqualTo("CSV");
        assertThat(response.getRowCount()).isEqualTo(2);
        assertThat(response.getColumns()).containsExactly("username", "role");
        assertThat(response.isValid()).isTrue();

        Path targetPath = projectDataDir.resolve("users.csv");
        assertThat(Files.exists(targetPath)).isTrue();

        verify(projectSecurityService).requirePermission("proj-1", ProjectPermission.DATASET_WRITE);
        verify(datasetRepository).save(any(DatasetEntity.class));
    }

    @Test
    @DisplayName("uploadDataset rejects duplicate filename when overwrite is false")
    void testUploadDuplicateConflict() {
        MockMultipartFile file = new MockMultipartFile("file", "existing.csv", "text/csv", "col1\nval2".getBytes());
        DatasetEntity existing = new DatasetEntity();
        existing.setId("ds-existing");
        when(datasetRepository.findByProjectIdAndStoragePath("proj-1", "data/existing.csv")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> datasetService.uploadDataset("proj-1", file, "CSV", false))
                .isInstanceOf(DatasetConflictException.class)
                .hasMessageContaining("already exists in project");
    }

    @Test
    @DisplayName("deleteDataset throws 409 DatasetInUseException if active suite execution is RUNNING")
    void testDeleteDatasetInUse() {
        SuiteExecutionEntity running = new SuiteExecutionEntity();
        running.setStatus(com.openautomate.model.suite.SuiteExecutionStatus.RUNNING);
        when(suiteExecutionRepository.findByProjectIdOrderByStartTimeDesc("proj-1")).thenReturn(List.of(running));

        assertThatThrownBy(() -> datasetService.deleteDataset("proj-1", "ds-1", false))
                .isInstanceOf(DatasetInUseException.class)
                .hasMessageContaining("active suite executions are currently RUNNING");
    }

    @Test
    @DisplayName("deleteDataset removes dataset file and database row when no suites are running")
    void testDeleteDatasetSuccess() throws IOException {
        when(suiteExecutionRepository.findByProjectIdOrderByStartTimeDesc("proj-1")).thenReturn(Collections.emptyList());

        DatasetEntity entity = new DatasetEntity();
        entity.setId("ds-1");
        entity.setProjectId("proj-1");
        entity.setName("test.csv");
        entity.setStoragePath("data/test.csv");

        Files.writeString(projectDataDir.resolve("test.csv"), "col\nval");
        when(datasetRepository.findById("ds-1")).thenReturn(Optional.of(entity));

        datasetService.deleteDataset("proj-1", "ds-1", false);

        assertThat(Files.exists(projectDataDir.resolve("test.csv"))).isFalse();
        verify(datasetRepository).delete(entity);
    }
}
