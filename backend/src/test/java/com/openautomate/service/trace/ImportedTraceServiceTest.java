package com.openautomate.service.trace;

import com.openautomate.dto.trace.ImportedTraceDto;
import com.openautomate.dto.trace.RenameTraceRequest;
import com.openautomate.dto.trace.TraceValidationResult;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TraceNotFoundException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.repository.ImportedTraceJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ImportedTraceEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ImportedTraceServiceTest {

    @Mock
    private ImportedTraceJpaRepository traceRepository;

    @Mock
    private ProjectJpaRepository projectRepository;

    @Mock
    private ProjectRegistryService projectRegistryService;

    @Mock
    private ProjectSecurityService projectSecurityService;

    @Mock
    private ArtifactStorageService artifactStorageService;

    @Mock
    private GitRepositoryService gitRepositoryService;

    @Mock
    private PlaywrightTraceArchiveValidator archiveValidator;

    @Mock
    private SecurityAuditService securityAuditService;

    @TempDir
    Path tempDir;

    private ImportedTraceService importedTraceService;
    private final String projectId = "project-123";
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        importedTraceService = new ImportedTraceService(
                traceRepository,
                projectRepository,
                projectRegistryService,
                projectSecurityService,
                artifactStorageService,
                gitRepositoryService,
                archiveValidator,
                securityAuditService
        );
    }

    private byte[] createSampleTraceZip() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("trace.trace"));
            zos.write("{\"type\":\"context-options\",\"browserName\":\"chromium\"}\n".getBytes());
            zos.closeEntry();
        }
        return baos.toByteArray();
    }

    @Test
    @DisplayName("Successfully import a valid Playwright trace archive")
    void testImportTraceSuccess() throws Exception {
        byte[] zipBytes = createSampleTraceZip();
        MockMultipartFile file = new MockMultipartFile("file", "checkout-trace.zip", "application/zip", zipBytes);

        Project project = new Project(projectId, "Test Project", "Desc", ProjectType.WEB, tempDir.toString(), Instant.now(), Instant.now());
        ProjectEntity projectEntity = new ProjectEntity();
        projectEntity.setId(projectId);

        when(projectSecurityService.getCurrentUserId()).thenReturn(userId);
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(projectEntity));
        when(gitRepositoryService.getProjectLock(any())).thenReturn(new ReentrantLock());
        when(traceRepository.findByProjectIdAndSha256Hash(eq(projectId), any())).thenReturn(Optional.empty());

        TraceValidationResult valResult = TraceValidationResult.success("chromium", "119.0", 2500L, 2, 1000L, Map.of("actionCount", 5));
        when(archiveValidator.validateArchive(any())).thenReturn(valResult);

        when(traceRepository.save(any(ImportedTraceEntity.class))).thenAnswer(invocation -> {
            ImportedTraceEntity entity = invocation.getArgument(0);
            return entity;
        });

        ImportedTraceDto result = importedTraceService.importTrace(projectId, file);

        assertThat(result).isNotNull();
        assertThat(result.getName()).isEqualTo("checkout-trace");
        assertThat(result.getOriginalFilename()).isEqualTo("checkout-trace.zip");
        assertThat(result.getBrowserName()).isEqualTo("chromium");
        assertThat(result.getTraceDurationMs()).isEqualTo(2500L);
        assertThat(result.getValidationStatus()).isEqualTo("READY");
        assertThat(result.getViewerUrl()).contains("/trace-viewer/index.html?trace=");

        verify(projectSecurityService).requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        verify(artifactStorageService).storeExecutionArtifact(eq(tempDir), eq(projectId), eq("imported-traces"), any(String.class), any(InputStream.class));
    }

    @Test
    @DisplayName("Duplicate trace import returns existing record without duplicate storage")
    void testImportTraceDuplicateReturnsExisting() throws Exception {
        byte[] zipBytes = createSampleTraceZip();
        MockMultipartFile file = new MockMultipartFile("file", "duplicate.zip", "application/zip", zipBytes);

        Project project = new Project(projectId, "Test Project", "Desc", ProjectType.WEB, tempDir.toString(), Instant.now(), Instant.now());
        ProjectEntity projectEntity = new ProjectEntity();
        projectEntity.setId(projectId);

        ImportedTraceEntity existing = new ImportedTraceEntity();
        existing.setId("trace-existing");
        existing.setName("original-name");
        existing.setOriginalFilename("duplicate.zip");
        existing.setValidationStatus("READY");
        existing.setStoragePath("traces/imported/trace-existing/duplicate.zip");

        when(projectSecurityService.getCurrentUserId()).thenReturn(userId);
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(projectEntity));
        when(gitRepositoryService.getProjectLock(any())).thenReturn(new ReentrantLock());
        when(traceRepository.findByProjectIdAndSha256Hash(eq(projectId), any())).thenReturn(Optional.of(existing));

        ImportedTraceDto result = importedTraceService.importTrace(projectId, file);

        assertThat(result).isNotNull();
        assertThat(result.getId()).isEqualTo("trace-existing");
        verify(archiveValidator, never()).validateArchive(any());
        verify(artifactStorageService, never()).storeExecutionArtifact(any(), any(), any(), any(), any(InputStream.class));
    }

    @Test
    @DisplayName("Invalid Playwright trace fails with IllegalArgumentException")
    void testImportTraceValidationFailure() throws Exception {
        byte[] zipBytes = createSampleTraceZip();
        MockMultipartFile file = new MockMultipartFile("file", "bad.zip", "application/zip", zipBytes);

        Project project = new Project(projectId, "Test Project", "Desc", ProjectType.WEB, tempDir.toString(), Instant.now(), Instant.now());
        ProjectEntity projectEntity = new ProjectEntity();
        projectEntity.setId(projectId);

        when(projectSecurityService.getCurrentUserId()).thenReturn(userId);
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        when(projectRepository.findById(projectId)).thenReturn(Optional.of(projectEntity));
        when(gitRepositoryService.getProjectLock(any())).thenReturn(new ReentrantLock());
        when(traceRepository.findByProjectIdAndSha256Hash(eq(projectId), any())).thenReturn(Optional.empty());

        TraceValidationResult valResult = TraceValidationResult.failure("No Playwright trace files found");
        when(archiveValidator.validateArchive(any())).thenReturn(valResult);

        assertThatThrownBy(() -> importedTraceService.importTrace(projectId, file))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No Playwright trace files found");
    }

    @Test
    @DisplayName("List traces returns mapped DTOs ordered by createdAt desc")
    void testListTraces() {
        ImportedTraceEntity e1 = new ImportedTraceEntity();
        e1.setId("trace-1");
        e1.setName("Trace 1");
        e1.setValidationStatus("READY");

        when(traceRepository.findByProjectIdOrderByCreatedAtDesc(projectId)).thenReturn(List.of(e1));

        List<ImportedTraceDto> list = importedTraceService.listTraces(projectId);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).getName()).isEqualTo("Trace 1");
        verify(projectSecurityService).requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
    }

    @Test
    @DisplayName("Rename trace updates display name")
    void testRenameTrace() {
        ImportedTraceEntity entity = new ImportedTraceEntity();
        entity.setId("trace-1");
        entity.setName("Old Name");

        when(projectSecurityService.getCurrentUserId()).thenReturn(userId);
        when(traceRepository.findByIdAndProjectId("trace-1", projectId)).thenReturn(Optional.of(entity));
        when(traceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        RenameTraceRequest req = new RenameTraceRequest();
        req.setName("New Name");

        ImportedTraceDto dto = importedTraceService.renameTrace(projectId, "trace-1", req);

        assertThat(dto.getName()).isEqualTo("New Name");
    }

    @Test
    @DisplayName("Delete trace removes entity and cleans artifact")
    void testDeleteTrace() {
        ImportedTraceEntity entity = new ImportedTraceEntity();
        entity.setId("trace-1");
        entity.setName("trace-1");
        entity.setStoragePath("traces/imported/trace-1/trace.zip");
        ProjectEntity pe = new ProjectEntity();
        pe.setId(projectId);
        entity.setProject(pe);

        Project project = new Project(projectId, "Test Project", "Desc", ProjectType.WEB, tempDir.toString(), Instant.now(), Instant.now());

        when(projectSecurityService.getCurrentUserId()).thenReturn(userId);
        when(traceRepository.findByIdAndProjectId("trace-1", projectId)).thenReturn(Optional.of(entity));
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        when(gitRepositoryService.getProjectLock(any())).thenReturn(new ReentrantLock());
        when(traceRepository.findAll()).thenReturn(List.of());

        importedTraceService.deleteTrace(projectId, "trace-1");

        verify(traceRepository).delete(entity);
        verify(artifactStorageService).deleteExecutionArtifact(eq(tempDir), eq(projectId), eq("imported-traces"), eq("traces/imported/trace-1/trace.zip"));
    }

    @Test
    @DisplayName("Non-existent trace throws TraceNotFoundException")
    void testGetTraceNotFound() {
        when(traceRepository.findByIdAndProjectId("trace-missing", projectId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> importedTraceService.getTrace(projectId, "trace-missing"))
                .isInstanceOf(TraceNotFoundException.class);
    }
}
