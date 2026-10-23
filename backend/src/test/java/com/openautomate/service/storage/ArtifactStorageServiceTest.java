package com.openautomate.service.storage;

import com.openautomate.config.OpenAutomateProperties.StorageMode;
import com.openautomate.model.storage.StoredArtifactMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArtifactStorageServiceTest {

    @TempDir
    Path tempProjectDir;

    @TempDir
    Path tempCustomStorageDir;

    private LocalFilesystemArtifactStorageService storageService;

    @BeforeEach
    void setUp() {
        storageService = new LocalFilesystemArtifactStorageService(tempCustomStorageDir.toString());
    }

    @Test
    @DisplayName("Stores and loads byte array execution artifact correctly with SHA-256 and MIME metadata")
    void testStoreAndLoadBytes() throws IOException {
        String executionId = "exec-123456";
        String relativeKey = "screenshots/step_1_failure.png";
        byte[] payload = "fake-png-binary-content".getBytes(StandardCharsets.UTF_8);

        StoredArtifactMetadata meta = storageService.storeArtifact(tempProjectDir, executionId, relativeKey, payload);
        assertThat(meta.getStorageKey()).isEqualTo(relativeKey);
        assertThat(meta.getFilename()).isEqualTo("step_1_failure.png");
        assertThat(meta.getFileSizeBytes()).isEqualTo(payload.length);
        assertThat(meta.getContentType()).isEqualTo("image/png");
        assertThat(meta.getSha256Hash()).isNotNull().hasSize(64);

        assertThat(storageService.executionArtifactExists(tempProjectDir, executionId, relativeKey)).isTrue();

        Resource loaded = storageService.loadExecutionArtifact(tempProjectDir, executionId, relativeKey);
        assertThat(loaded).isNotNull();
        assertThat(loaded.exists()).isTrue();
        assertThat(loaded.getContentAsByteArray()).isEqualTo(payload);

        // Verify integrity
        assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, executionId, relativeKey, meta.getSha256Hash())).isTrue();
        assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, executionId, relativeKey, "invalidhash")).isFalse();
    }

    @Test
    @DisplayName("Stores and loads stream execution artifact correctly with streaming SHA-256")
    void testStoreAndLoadStream() throws IOException {
        String executionId = "exec-789";
        String relativeKey = "traces/trace.zip";
        byte[] payload = "mock-zip-bytes".getBytes(StandardCharsets.UTF_8);

        StoredArtifactMetadata meta = storageService.storeArtifact(tempProjectDir, executionId, relativeKey, new ByteArrayInputStream(payload));
        assertThat(meta.getStorageKey()).isEqualTo(relativeKey);
        assertThat(meta.getFileSizeBytes()).isEqualTo(payload.length);
        assertThat(meta.getContentType()).isEqualTo("application/zip");
        assertThat(meta.getSha256Hash()).isNotNull().hasSize(64);

        Resource loaded = storageService.loadExecutionArtifact(tempProjectDir, executionId, relativeKey);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getContentAsByteArray()).isEqualTo(payload);

        // Verify computed SHA-256 matches computeSha256 on physical file
        Path physicalPath = storageService.resolveExecutionArtifactPath(tempProjectDir, executionId, relativeKey);
        assertThat(storageService.computeSha256(physicalPath)).isEqualTo(meta.getSha256Hash());
    }

    @Test
    @DisplayName("Detects artifact corruption and tampering")
    void testDetectsCorruption() throws IOException {
        String executionId = "exec-corrupt-test";
        String relativeKey = "reports/report.json";
        byte[] originalContent = "{\"status\": \"PASSED\"}".getBytes(StandardCharsets.UTF_8);

        StoredArtifactMetadata meta = storageService.storeArtifact(tempProjectDir, executionId, relativeKey, originalContent);
        String originalSha = meta.getSha256Hash();

        // Verify initial integrity
        assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, executionId, relativeKey, originalSha)).isTrue();

        // Tamper with the physical file
        Path file = storageService.resolveExecutionArtifactPath(tempProjectDir, executionId, relativeKey);
        Files.writeString(file, "{\"status\": \"TAMPERED\"}");

        // Integrity verification should now fail
        assertThat(storageService.verifyArtifactIntegrity(tempProjectDir, executionId, relativeKey, originalSha)).isFalse();
    }

    @Test
    @DisplayName("Configurable storage root path is initialized and retrievable")
    void testConfigurableStorageRoot() {
        assertThat(storageService.getStorageRootPath()).isEqualTo(tempCustomStorageDir.normalize());
    }

    @Test
    @DisplayName("Detects MIME types accurately across all supported artifact formats")
    void testMimeTypeDetection() {
        assertThat(storageService.detectContentType("screenshots/img.png")).isEqualTo("image/png");
        assertThat(storageService.detectContentType("traces/trace.zip")).isEqualTo("application/zip");
        assertThat(storageService.detectContentType("report.json")).isEqualTo("application/json");
        assertThat(storageService.detectContentType("report.html")).isEqualTo("text/html; charset=UTF-8");
        assertThat(storageService.detectContentType("report.yaml")).isEqualTo("application/x-yaml");
        assertThat(storageService.detectContentType("unknown.bin")).isEqualTo("application/octet-stream");
    }

    @Test
    @DisplayName("Rejects path traversal in executionId")
    void testRejectsPathTraversalInExecutionId() {
        assertThatThrownBy(() -> storageService.getExecutionDirectory(tempProjectDir, "../../../etc"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> storageService.storeExecutionArtifact(tempProjectDir, "exec/sub", "file.png", new byte[0]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Rejects path traversal in relativeKey")
    void testRejectsPathTraversalInRelativeKey() {
        String executionId = "exec-safe-123";

        assertThatThrownBy(() -> storageService.resolveExecutionArtifactPath(tempProjectDir, executionId, "../secret.txt"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> storageService.resolveExecutionArtifactPath(tempProjectDir, executionId, "/absolute/path"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> storageService.storeExecutionArtifact(tempProjectDir, executionId, "dir/../../escape.txt", new byte[0]))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Safely deletes artifact and checks existence")
    void testDeleteArtifact() {
        String executionId = "exec-delete-test";
        String relativeKey = "temp/junk.dat";
        storageService.storeExecutionArtifact(tempProjectDir, executionId, relativeKey, "junk".getBytes(StandardCharsets.UTF_8));

        assertThat(storageService.executionArtifactExists(tempProjectDir, executionId, relativeKey)).isTrue();
        boolean deleted = storageService.deleteExecutionArtifact(tempProjectDir, executionId, relativeKey);
        assertThat(deleted).isTrue();
        assertThat(storageService.executionArtifactExists(tempProjectDir, executionId, relativeKey)).isFalse();
    }

    @Test
    @DisplayName("Stage 8D: Isolates artifacts by projectId under configured storage root")
    void testProjectScopedStorageHierarchy() {
        String projectId = "proj-alpha";
        String executionId = "exec-alpha-1";
        String relativeKey = "screenshots/shot.png";
        byte[] payload = "alpha-shot".getBytes(StandardCharsets.UTF_8);

        StoredArtifactMetadata meta = storageService.storeArtifact(tempProjectDir, projectId, executionId, relativeKey, payload);
        assertThat(meta.getStorageKey()).isEqualTo(relativeKey);

        Path expectedPath = tempCustomStorageDir.resolve(projectId).resolve("executions").resolve(executionId).resolve("screenshots").resolve("shot.png");
        assertThat(Files.exists(expectedPath)).isTrue();
        assertThat(storageService.executionArtifactExists(tempProjectDir, projectId, executionId, relativeKey)).isTrue();

        Resource loaded = storageService.loadExecutionArtifact(tempProjectDir, projectId, executionId, relativeKey);
        assertThat(loaded).isNotNull();
        assertThat(loaded.exists()).isTrue();
    }

    @Test
    @DisplayName("Stage 8E7: Guarantees cross-project artifact isolation under centralized storage")
    void testCrossProjectArtifactIsolation() {
        String projectA = "proj-alpha";
        String projectB = "proj-beta";
        String executionId = "exec-shared-name";
        String relativeKey = "screenshots/isolated.png";
        byte[] payloadA = "alpha-secret".getBytes(StandardCharsets.UTF_8);

        storageService.storeArtifact(tempProjectDir, projectA, executionId, relativeKey, payloadA);

        // Project A can access its artifact
        assertThat(storageService.executionArtifactExists(tempProjectDir, projectA, executionId, relativeKey)).isTrue();

        // Project B cannot access Project A's artifact even with identical executionId and key
        assertThat(storageService.executionArtifactExists(tempProjectDir, projectB, executionId, relativeKey)).isFalse();
        Resource resourceB = storageService.loadExecutionArtifact(tempProjectDir, projectB, executionId, relativeKey);
        assertThat(resourceB == null || !resourceB.exists()).isTrue();
    }

    @Test
    @DisplayName("Stage 8E7: Rejects malformed and encoded path traversal keys")
    void testRejectsMalformedKeys() {
        String executionId = "exec-safe-456";

        assertThatThrownBy(() -> storageService.resolveExecutionArtifactPath(tempProjectDir, "proj-alpha", executionId, "../etc/shadow"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> storageService.resolveExecutionArtifactPath(tempProjectDir, "proj-alpha", executionId, "dir/../../secret"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
