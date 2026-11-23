package com.openautomate.service.storage;

import com.openautomate.config.OpenAutomateProperties.StorageMode;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.security.test.context.support.WithMockUser(username = "admin@openautomate.local", roles = {
                "ADMIN" })
public class CentralizedArtifactStorageIntegrationTest {

        @TempDir
        static Path tempCentralizedStorageDir;

        @DynamicPropertySource
        static void configureStorageProperties(DynamicPropertyRegistry registry) {
                registry.add("openautomate.storage.artifacts-dir",
                                () -> tempCentralizedStorageDir.toAbsolutePath().toString());
                registry.add("openautomate.storage.mode", () -> "CENTRALIZED");
        }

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

                testUser = new com.openautomate.repository.entity.UserEntity("centralized@test.local", "hash",
                                "Centralized User");
                testUser = userRepository.saveAndFlush(testUser);

                org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                                testUser.getEmail(), null,
                                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                                "ROLE_USER")));
                org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

                testProject = new Project(
                                "proj-" + UUID.randomUUID(),
                                "Centralized Storage Test Project",
                                "Tests Stage 8D centralized artifact storage behavior",
                                ProjectType.WEB,
                                tempProjectDir.toAbsolutePath().toString(),
                                Instant.now(),
                                Instant.now(),
                                testUser.getId());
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
        @DisplayName("Stage 8D: Centralized storage mode is active and configured root is verified")
        void testCentralizedStorageRootConfiguredAndActive() {
                assertThat(storageService.getStorageMode()).isEqualTo(StorageMode.CENTRALIZED);
                assertThat(((LocalFilesystemArtifactStorageService) storageService).isCentralizedMode()).isTrue();
                assertThat(storageService.getStorageRootPath())
                                .isEqualTo(tempCentralizedStorageDir.toAbsolutePath().normalize());
        }

        @Test
        @DisplayName("Stage 8D: Byte array writes store strictly under centralized root and not in local project workspace")
        void testStoreBytesPhysicallyStoredInCentralizedRootAndNotInProjectWorkspace() throws IOException {
                String executionId = "exec-" + UUID.randomUUID();
                String relativeKey = "screenshots/step_1_failure.png";
                byte[] payload = "centralized-screenshot-png-content".getBytes(StandardCharsets.UTF_8);

                StoredArtifactMetadata meta = storageService.storeArtifact(tempProjectDir, testProject.getId(),
                                executionId, relativeKey, payload);
                assertThat(meta.getStorageKey()).isEqualTo(relativeKey);
                assertThat(meta.getContentType()).isEqualTo("image/png");
                assertThat(meta.getSha256Hash()).hasSize(64);

                // 1. Physically exists under
                // <configuredStorageRoot>/<projectId>/executions/<executionId>/<relativeKey>
                Path expectedCentralizedPath = tempCentralizedStorageDir.resolve(testProject.getId())
                                .resolve("executions")
                                .resolve(executionId)
                                .resolve(relativeKey);
                assertThat(Files.exists(expectedCentralizedPath)).isTrue();
                assertThat(Files.readAllBytes(expectedCentralizedPath)).isEqualTo(payload);

                // 2. Physical file DOES NOT exist anywhere inside tempProjectDir
                Path localReportsPath = tempProjectDir.resolve("reports");
                assertThat(Files.exists(localReportsPath)).isFalse();

                // 3. Load via service resolves from centralized root
                Resource loaded = storageService.loadExecutionArtifact(tempProjectDir, testProject.getId(), executionId,
                                relativeKey);
                assertThat(loaded).isNotNull();
                assertThat(loaded.getContentAsByteArray()).isEqualTo(payload);

                // 4. SHA-256 integrity verified
                assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, testProject.getId(), executionId,
                                relativeKey, meta.getSha256Hash())).isTrue();
        }

        @Test
        @DisplayName("Stage 8D: Stream writes stream directly to centralized storage root calculating SHA-256")
        void testStoreStreamPhysicallyStoredInCentralizedRoot() throws IOException {
                String executionId = "exec-" + UUID.randomUUID();
                String relativeKey = "traces/trace.zip";
                byte[] zipPayload = "PK0304-centralized-trace-stream".getBytes(StandardCharsets.UTF_8);

                StoredArtifactMetadata meta = storageService.storeArtifact(
                                tempProjectDir,
                                testProject.getId(),
                                executionId,
                                relativeKey,
                                new ByteArrayInputStream(zipPayload));

                Path expectedCentralizedPath = tempCentralizedStorageDir.resolve(testProject.getId())
                                .resolve("executions")
                                .resolve(executionId)
                                .resolve(relativeKey);
                assertThat(Files.exists(expectedCentralizedPath)).isTrue();
                assertThat(Files.readAllBytes(expectedCentralizedPath)).isEqualTo(zipPayload);

                // Computed checksum matches physical file
                assertThat(storageService.computeSha256(expectedCentralizedPath)).isEqualTo(meta.getSha256Hash());
        }

        @Test
        @DisplayName("Stage 8D: saveExecutionReport exports report.yaml, report.json, and report.html to centralized storage")
        void testSaveExecutionReportPlacesAllReportsUnderCentralizedRoot() {
                String executionId = "exec-" + UUID.randomUUID();
                ExecutionResult result = new ExecutionResult(executionId, testProject.getId(), "tc-central",
                                "Centralized Test Case");
                result.setStatus(ExecutionStatus.PASSED);
                result.setDurationMs(1800);

                executionReportFilesystemService.saveExecutionReport(tempProjectDir, result);

                Path execCentralDir = tempCentralizedStorageDir.resolve(testProject.getId())
                                .resolve("executions")
                                .resolve(executionId);

                assertThat(Files.exists(execCentralDir.resolve("report.yaml"))).isTrue();
                assertThat(Files.exists(execCentralDir.resolve("report.json"))).isTrue();
                assertThat(Files.exists(execCentralDir.resolve("report.html"))).isTrue();

                // Project workspace has no reports directory
                assertThat(Files.exists(tempProjectDir.resolve("reports"))).isFalse();

                // Verify entities in PostgreSQL
                List<ExecutionArtifactEntity> artifacts = executionArtifactRepository.findByExecutionId(executionId);
                assertThat(artifacts).hasSizeGreaterThanOrEqualTo(2);
                assertThat(artifacts)
                                .anyMatch(a -> "REPORT_JSON".equals(a.getArtifactType()) && a.getSha256Hash() != null);
                assertThat(artifacts)
                                .anyMatch(a -> "REPORT_HTML".equals(a.getArtifactType()) && a.getSha256Hash() != null);
        }

        @Test
        @DisplayName("Stage 8D: REST API endpoints serve reports, screenshots, traces from centralized storage root")
        void testRestApiServesArtifactsFromCentralizedRoot() throws Exception {
                String executionId = "exec-" + UUID.randomUUID();
                ExecutionResult result = new ExecutionResult(executionId, testProject.getId(), "tc-api",
                                "API Artifacts Test");
                result.setStatus(ExecutionStatus.PASSED);

                // Store screenshot
                byte[] screenshotBytes = "fake-centralized-png-bytes".getBytes(StandardCharsets.UTF_8);
                StoredArtifactMetadata scMeta = storageService.storeArtifact(tempProjectDir, testProject.getId(),
                                executionId, "screenshots/step_1_pass.png", screenshotBytes);
                ScreenshotArtifact sc = new ScreenshotArtifact(
                                UUID.randomUUID().toString(),
                                1,
                                ScreenshotPhase.AFTER_STEP,
                                scMeta.getFilename(),
                                scMeta.getStorageKey(),
                                scMeta.getStoredAt(),
                                scMeta.getFileSizeBytes(),
                                scMeta.getSha256Hash(),
                                scMeta.getContentType());
                result.getScreenshots().add(sc);

                // Store trace
                byte[] traceBytes = "fake-centralized-trace-bytes".getBytes(StandardCharsets.UTF_8);
                StoredArtifactMetadata trMeta = storageService.storeArtifact(tempProjectDir, testProject.getId(),
                                executionId, "traces/trace.zip", traceBytes);
                TraceArtifact tr = new TraceArtifact(
                                trMeta.getFilename(),
                                trMeta.getStorageKey(),
                                TraceCaptureStatus.RECORDED,
                                trMeta.getStoredAt(),
                                trMeta.getFileSizeBytes(),
                                trMeta.getSha256Hash(),
                                trMeta.getContentType());
                result.setTraceArtifact(tr);

                executionReportFilesystemService.saveExecutionReport(tempProjectDir, result);
                executionReportFilesystemService.clearCache();

                // 1. GET /report.html
                mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/executions/" + executionId
                                + "/report.html"))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType(MediaType.TEXT_HTML));

                // 2. GET /report.json
                mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/executions/" + executionId
                                + "/report.json"))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType(MediaType.APPLICATION_JSON));

                // 3. GET /artifacts/screenshots/step_1_pass.png
                mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/executions/" + executionId
                                + "/artifacts/screenshots/step_1_pass.png"))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                                .andExpect(content().bytes(screenshotBytes));

                // 4. GET /artifacts/traces
                mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/executions/" + executionId
                                + "/artifacts/traces"))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType("application/zip"))
                                .andExpect(content().bytes(traceBytes));

                // 5. GET /artifacts list
                mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/executions/" + executionId
                                + "/artifacts"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$").isArray())
                                .andExpect(jsonPath("$[0].existsOnDisk").value(true))
                                .andExpect(jsonPath("$[0].integrityValid").value(true));
        }

        @Test
        @DisplayName("Stage 8D: Cross-project isolation: identical execution IDs across projects remain strictly partitioned")
        void testCrossProjectIsolationWithIdenticalExecutionId() throws IOException {
                String sharedExecutionId = "exec-shared-collision-id";

                // Create Project Beta
                Project projectBeta = new Project(
                                "proj-" + UUID.randomUUID(),
                                "Project Beta",
                                "Second project testing isolation",
                                ProjectType.WEB,
                                tempProjectDir.resolve("beta").toAbsolutePath().toString(),
                                Instant.now(),
                                Instant.now(),
                                testUser.getId());
                projectBeta = projectRegistryService.save(projectBeta);

                byte[] payloadAlpha = "alpha-unique-data".getBytes(StandardCharsets.UTF_8);
                byte[] payloadBeta = "beta-unique-data".getBytes(StandardCharsets.UTF_8);

                storageService.storeArtifact(tempProjectDir, testProject.getId(), sharedExecutionId, "data.txt",
                                payloadAlpha);
                storageService.storeArtifact(tempProjectDir.resolve("beta"), projectBeta.getId(), sharedExecutionId,
                                "data.txt", payloadBeta);

                Path alphaFile = tempCentralizedStorageDir.resolve(testProject.getId()).resolve("executions")
                                .resolve(sharedExecutionId).resolve("data.txt");
                Path betaFile = tempCentralizedStorageDir.resolve(projectBeta.getId()).resolve("executions")
                                .resolve(sharedExecutionId).resolve("data.txt");

                assertThat(Files.exists(alphaFile)).isTrue();
                assertThat(Files.exists(betaFile)).isTrue();

                assertThat(Files.readAllBytes(alphaFile)).isEqualTo(payloadAlpha);
                assertThat(Files.readAllBytes(betaFile)).isEqualTo(payloadBeta);

                // Verify independent reads
                Resource loadAlpha = storageService.loadExecutionArtifact(tempProjectDir, testProject.getId(),
                                sharedExecutionId, "data.txt");
                Resource loadBeta = storageService.loadExecutionArtifact(tempProjectDir.resolve("beta"),
                                projectBeta.getId(), sharedExecutionId, "data.txt");

                assertThat(loadAlpha.getContentAsByteArray()).isEqualTo(payloadAlpha);
                assertThat(loadBeta.getContentAsByteArray()).isEqualTo(payloadBeta);
        }

        @Test
        @DisplayName("Stage 8D: Tampered artifacts in centralized storage fail integrity verification")
        void testTamperingAndCorruptionDetectionInCentralizedRoot() throws IOException {
                String executionId = "exec-" + UUID.randomUUID();
                String relativeKey = "reports/report.json";
                byte[] original = "{\"status\":\"VALID\"}".getBytes(StandardCharsets.UTF_8);

                StoredArtifactMetadata meta = storageService.storeArtifact(tempProjectDir, testProject.getId(),
                                executionId, relativeKey, original);
                assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, testProject.getId(), executionId,
                                relativeKey, meta.getSha256Hash())).isTrue();

                // Tamper with physical file in centralized root
                Path physical = tempCentralizedStorageDir.resolve(testProject.getId()).resolve("executions")
                                .resolve(executionId).resolve(relativeKey);
                Files.writeString(physical, "{\"status\":\"CORRUPTED\"}");

                assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, testProject.getId(), executionId,
                                relativeKey, meta.getSha256Hash())).isFalse();
        }

        @Test
        @DisplayName("Stage 8D: Deleting artifact in centralized storage physically removes file")
        void testDeleteArtifactInCentralizedRoot() {
                String executionId = "exec-" + UUID.randomUUID();
                String relativeKey = "temp/artifact-to-delete.txt";

                storageService.storeArtifact(tempProjectDir, testProject.getId(), executionId, relativeKey,
                                "delete-me".getBytes(StandardCharsets.UTF_8));
                Path physical = tempCentralizedStorageDir.resolve(testProject.getId()).resolve("executions")
                                .resolve(executionId).resolve(relativeKey);
                assertThat(Files.exists(physical)).isTrue();

                boolean deleted = storageService.deleteExecutionArtifact(tempProjectDir, testProject.getId(),
                                executionId, relativeKey);
                assertThat(deleted).isTrue();
                assertThat(Files.exists(physical)).isFalse();
                assertThat(storageService.executionArtifactExists(tempProjectDir, testProject.getId(), executionId,
                                relativeKey)).isFalse();
        }
}
