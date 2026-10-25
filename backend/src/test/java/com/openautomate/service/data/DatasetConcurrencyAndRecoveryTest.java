package com.openautomate.service.data;

import com.openautomate.dto.data.SaveDatasetEditsRequest;
import com.openautomate.exception.DatasetConflictException;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.data.format.DatasetFormatRegistry;
import com.openautomate.service.git.GitRepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DatasetConcurrencyAndRecoveryTest {

    @TempDir
    Path tempWorkspace;

    private ProjectRegistryService projectRegistryService;
    private ProjectSecurityService projectSecurityService;
    private GitRepositoryService gitRepositoryService;
    private DatasetJpaRepository datasetRepository;
    private DatasetFormatRegistry formatRegistry;
    private SecurityAuditService securityAuditService;
    private DatasetEditorService editorService;

    private final String projectId = "proj-conc";
    private final String datasetId = "ds-conc-1";
    private Path projectDataDir;

    @BeforeEach
    void setUp() throws IOException {
        projectRegistryService = mock(ProjectRegistryService.class);
        projectSecurityService = mock(ProjectSecurityService.class);
        gitRepositoryService = mock(GitRepositoryService.class);
        datasetRepository = mock(DatasetJpaRepository.class);
        formatRegistry = new DatasetFormatRegistry();
        securityAuditService = mock(SecurityAuditService.class);

        when(gitRepositoryService.getProjectLock(any(Path.class))).thenReturn(new ReentrantLock());

        editorService = new DatasetEditorService(
                datasetRepository,
                projectRegistryService,
                projectSecurityService,
                formatRegistry,
                gitRepositoryService,
                securityAuditService,
                null
        );

        Project testProject = new Project();
        testProject.setId(projectId);
        testProject.setName("Concurrency Test Project");
        testProject.setPath(tempWorkspace.toString());
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(testProject));

        projectDataDir = tempWorkspace.resolve("data");
        Files.createDirectories(projectDataDir);
    }

    @Test
    @DisplayName("saveDatasetEdits rejects submission with stale expectedVersion (409 Conflict)")
    void testOptimisticVersionConflict() throws IOException {
        Path csvFile = projectDataDir.resolve("items.csv");
        Files.writeString(csvFile, "item,qty\npen,10\n");

        DatasetEntity entity = new DatasetEntity();
        entity.setId(datasetId);
        entity.setProjectId(projectId);
        entity.setName("items.csv");
        entity.setFormat("CSV");
        entity.setStoragePath("data/items.csv");
        entity.setVersion(2); // Current DB version is 2

        when(datasetRepository.findById(datasetId)).thenReturn(Optional.of(entity));
        when(datasetRepository.findByIdForUpdate(datasetId)).thenReturn(Optional.of(entity));

        // Client submits edit with expectedVersion = 1 (stale)
        SaveDatasetEditsRequest staleRequest = new SaveDatasetEditsRequest(
                1,
                List.of("item", "qty"),
                List.of(Map.of("item", "pen", "qty", "12"))
        );

        assertThatThrownBy(() -> editorService.saveDatasetEdits(projectId, datasetId, staleRequest, UUID.randomUUID()))
                .isInstanceOf(DatasetConflictException.class)
                .hasMessageContaining("version 1")
                .hasMessageContaining("current version 2");

        // Verify target file on disk was NOT modified
        assertThat(Files.readString(csvFile)).isEqualTo("item,qty\npen,10\n");
    }

    @Test
    @DisplayName("saveDatasetEdits succeeds when expectedVersion matches and increments version")
    void testOptimisticVersionSuccess() throws IOException {
        Path csvFile = projectDataDir.resolve("items.csv");
        Files.writeString(csvFile, "item,qty\npen,10\n");

        DatasetEntity entity = new DatasetEntity();
        entity.setId(datasetId);
        entity.setProjectId(projectId);
        entity.setName("items.csv");
        entity.setFormat("CSV");
        entity.setStoragePath("data/items.csv");
        entity.setVersion(1);

        when(datasetRepository.findById(datasetId)).thenReturn(Optional.of(entity));
        when(datasetRepository.findByIdForUpdate(datasetId)).thenReturn(Optional.of(entity));
        when(datasetRepository.save(any(DatasetEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SaveDatasetEditsRequest validRequest = new SaveDatasetEditsRequest(
                1,
                List.of("item", "qty"),
                List.of(Map.of("item", "pen", "qty", "25"), Map.of("item", "notebook", "qty", "5"))
        );

        var response = editorService.saveDatasetEdits(projectId, datasetId, validRequest, UUID.randomUUID());

        assertThat(response.getVersion()).isEqualTo(2);
        assertThat(response.getRowCount()).isEqualTo(2);
        // Verify disk file updated
        assertThat(Files.readString(csvFile)).contains("pen,25").contains("notebook,5");
    }
}
