package com.openautomate.service.storage;

import com.openautomate.dto.execution.ExecutionArtifactResponse;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.*;
import com.openautomate.model.storage.StoredArtifactMetadata;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.security.test.context.support.WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
class PersistentArtifactStorageIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ArtifactStorageService storageService;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private ExecutionReportFilesystemService executionReportFilesystemService;

    @Autowired
    private ExecutionArtifactJpaRepository executionArtifactRepository;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @TempDir
    Path tempProjectDir;

    private Project testProject;
    private com.openautomate.repository.entity.UserEntity testUser;

    @BeforeEach
    void setUp() {
        executionArtifactRepository.deleteAll();
        executionRepository.deleteAllInBatch();
        projectRepository.deleteAll();
        userRepository.deleteAll();

        testUser = new com.openautomate.repository.entity.UserEntity("artifact@test.local", "hash", "Artifact User");
        testUser = userRepository.saveAndFlush(testUser);

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        testUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        testProject = new Project(
                "proj-" + UUID.randomUUID(),
                "Artifact Storage Test Project",
                "Tests Stage 8D persistent artifact storage and metadata",
                ProjectType.WEB,
                tempProjectDir.toAbsolutePath().toString(),
                Instant.now(),
                Instant.now(),
                testUser.getId()
        );
        testProject = projectRegistryService.save(testProject);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        executionArtifactRepository.deleteAll();
        executionRepository.deleteAllInBatch();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("Stage 8D: Configurable storage root is active and verified")
    void testConfigurableStorageRootActive() {
        Path root = storageService.getStorageRootPath();
        assertThat(root).isNotNull();
        assertThat(Files.exists(root)).isTrue();
    }

    @Test
    @DisplayName("Stage 8D: Artifact writes compute streaming SHA-256 and MIME metadata accurately")
    void testStoreArtifactComputesSha256AndMimeType() throws IOException {
        String executionId = "exec-" + UUID.randomUUID();
        String relativeKey = "screenshots/step_1_failure.png";
        byte[] payload = "test-screenshot-png-binary-data".getBytes(StandardCharsets.UTF_8);

        StoredArtifactMetadata meta = storageService.storeArtifact(tempProjectDir, executionId, relativeKey, payload);
        assertThat(meta.getStorageKey()).isEqualTo(relativeKey);
        assertThat(meta.getFilename()).isEqualTo("step_1_failure.png");
        assertThat(meta.getFileSizeBytes()).isEqualTo(payload.length);
        assertThat(meta.getContentType()).isEqualTo("image/png");
        assertThat(meta.getSha256Hash()).hasSize(64);

        // Verify loaded content
        Resource loaded = storageService.loadExecutionArtifact(tempProjectDir, executionId, relativeKey);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getContentAsByteArray()).isEqualTo(payload);

        // Verify SHA-256 integrity
        assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, executionId, relativeKey, meta.getSha256Hash())).isTrue();
    }

    @Test
    @DisplayName("Stage 8D: Stream writes stream directly to disk computing SHA-256 without memory buffering")
    void testStoreStreamComputesSha256Accurately() throws IOException {
        String executionId = "exec-" + UUID.randomUUID();
        String relativeKey = "traces/trace.zip";
        byte[] zipPayload = "PK0304-mock-playwright-trace-content".getBytes(StandardCharsets.UTF_8);

        StoredArtifactMetadata meta = storageService.storeArtifact(
                tempProjectDir,
                executionId,
                relativeKey,
                new ByteArrayInputStream(zipPayload)
        );

        assertThat(meta.getStorageKey()).isEqualTo(relativeKey);
        assertThat(meta.getContentType()).isEqualTo("application/zip");
        assertThat(meta.getFileSizeBytes()).isEqualTo(zipPayload.length);
        assertThat(meta.getSha256Hash()).hasSize(64);

        // Verify integrity against calculated file hash
        Path file = storageService.resolveExecutionArtifactPath(tempProjectDir, executionId, relativeKey);
        assertThat(storageService.computeSha256(file)).isEqualTo(meta.getSha256Hash());
    }

    @Test
    @DisplayName("Stage 8D: Tampered or corrupted artifacts fail integrity verification")
    void testIntegrityVerificationFailsOnTampering() throws IOException {
        String executionId = "exec-" + UUID.randomUUID();
        String relativeKey = "reports/report.json";
        byte[] content = "{\"status\": \"PASSED\"}".getBytes(StandardCharsets.UTF_8);

        StoredArtifactMetadata meta = storageService.storeArtifact(tempProjectDir, executionId, relativeKey, content);
        String expectedHash = meta.getSha256Hash();

        // Valid initially
        assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, executionId, relativeKey, expectedHash)).isTrue();

        // Tamper with disk contents
        Path physicalPath = storageService.resolveExecutionArtifactPath(tempProjectDir, executionId, relativeKey);
        Files.writeString(physicalPath, "{\"status\": \"CORRUPTED\"}");

        // Now integrity fails
        assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, executionId, relativeKey, expectedHash)).isFalse();
    }

    @Test
    @DisplayName("Stage 8D: Missing artifacts return false gracefully without throwing exceptions")
    void testMissingArtifactHandling() {
        String executionId = "exec-" + UUID.randomUUID();
        assertThat(storageService.executionArtifactExists(tempProjectDir, executionId, "screenshots/missing.png")).isFalse();
        assertThat(storageService.loadExecutionArtifact(tempProjectDir, executionId, "screenshots/missing.png")).isNull();
        assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, executionId, "screenshots/missing.png", "anyhash")).isFalse();
    }

    @Test
    @DisplayName("Stage 8D: Path traversal attempts in executionId and relativeKey are strictly rejected")
    void testPathTraversalDefenses() {
        String safeExecId = "exec-" + UUID.randomUUID();

        assertThatThrownBy(() -> storageService.getExecutionDirectory(tempProjectDir, "../../../etc"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> storageService.resolveExecutionArtifactPath(tempProjectDir, safeExecId, "../../../secret.txt"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> storageService.resolveExecutionArtifactPath(tempProjectDir, safeExecId, "/absolute/file.png"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Stage 8D: Execution artifacts persist to PostgreSQL and REST API lists them with integrity status")
    void testPostgreSqlPersistenceAndRestApiList() throws Exception {
        String executionId = "exec-" + UUID.randomUUID();
        ExecutionResult result = new ExecutionResult(executionId, testProject.getId(), "tc-stage8d", "Stage 8D Test");
        result.setStatus(ExecutionStatus.PASSED);
        result.setDurationMs(2500);

        // Store a screenshot
        byte[] screenshotBytes = "screenshot-data".getBytes(StandardCharsets.UTF_8);
        StoredArtifactMetadata scMeta = storageService.storeArtifact(tempProjectDir, executionId, "screenshots/step_1_pass.png", screenshotBytes);
        ScreenshotArtifact sc = new ScreenshotArtifact(
                UUID.randomUUID().toString(),
                1,
                ScreenshotPhase.AFTER_STEP,
                scMeta.getFilename(),
                scMeta.getStorageKey(),
                scMeta.getStoredAt(),
                scMeta.getFileSizeBytes(),
                scMeta.getSha256Hash(),
                scMeta.getContentType()
        );
        result.getScreenshots().add(sc);

        // Store a trace
        byte[] traceBytes = "trace-zip-data".getBytes(StandardCharsets.UTF_8);
        StoredArtifactMetadata trMeta = storageService.storeArtifact(tempProjectDir, executionId, "traces/trace.zip", traceBytes);
        TraceArtifact tr = new TraceArtifact(
                trMeta.getFilename(),
                trMeta.getStorageKey(),
                TraceCaptureStatus.RECORDED,
                trMeta.getStoredAt(),
                trMeta.getFileSizeBytes(),
                trMeta.getSha256Hash(),
                trMeta.getContentType()
        );
        result.setTraceArtifact(tr);

        // Persist execution report
        executionReportFilesystemService.saveExecutionReport(tempProjectDir, result);

        // Simulate application restart
        executionReportFilesystemService.clearCache();

        // Verify artifact entities in PostgreSQL
        List<ExecutionArtifactEntity> artifacts = executionArtifactRepository.findByExecutionId(executionId);
        assertThat(artifacts).hasSizeGreaterThanOrEqualTo(2);
        assertThat(artifacts).anyMatch(a -> "SCREENSHOT".equals(a.getArtifactType()) && a.getSha256Hash() != null);
        assertThat(artifacts).anyMatch(a -> "TRACE".equals(a.getArtifactType()) && a.getSha256Hash() != null);

        // Test GET /api/v1/projects/{projectId}/executions/{executionId}/artifacts
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/executions/" + executionId + "/artifacts")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].executionId").value(executionId))
                .andExpect(jsonPath("$[0].existsOnDisk").value(true))
                .andExpect(jsonPath("$[0].integrityValid").value(true));
    }
}
