package com.openautomate.worker.staging;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerStagingManagerTest {

    @TempDir
    Path tempDir;

    private WorkerStagingManager stagingManager;

    @BeforeEach
    void setUp() {
        stagingManager = new WorkerStagingManager(tempDir);
    }

    @Test
    @DisplayName("Should resolve isolated assignment directories per assignment ID")
    void testAssignmentDirectoryIsolation() {
        Path assign1Dir = stagingManager.resolveAssignmentStagingDir("assign-1");
        Path assign2Dir = stagingManager.resolveAssignmentStagingDir("assign-2");

        assertThat(assign1Dir).isNotEqualTo(assign2Dir);
        assertThat(assign1Dir.getFileName().toString()).isEqualTo("assign-1");
        assertThat(assign2Dir.getFileName().toString()).isEqualTo("assign-2");

        Path res1Dir = stagingManager.resolveAssignmentResourcesDir("assign-1");
        assertThat(res1Dir).isEqualTo(assign1Dir.resolve("resources"));
    }

    @Test
    @DisplayName("Should clean single assignment staging directory idempotently")
    void testCleanAssignmentStaging() throws IOException {
        Path assignDir = stagingManager.resolveAssignmentStagingDir("assign-1");
        Files.createDirectories(assignDir.resolve("resources/documents"));
        Path sampleFile = assignDir.resolve("resources/documents/sample.pdf");
        Files.writeString(sampleFile, "test data");

        assertThat(Files.exists(sampleFile)).isTrue();

        stagingManager.cleanAssignmentStaging("assign-1");
        assertThat(Files.exists(assignDir)).isFalse();

        // Idempotent second call should not throw
        stagingManager.cleanAssignmentStaging("assign-1");
    }

    @Test
    @DisplayName("Should recover stale assignment staging directories and preserve active assignments")
    void testRecoverStaleStagingPreservesActiveAssignments() throws IOException {
        Path activeDir = stagingManager.resolveAssignmentStagingDir("active-1");
        Files.createDirectories(activeDir.resolve("resources"));
        Path activeFile = activeDir.resolve("resources/valid.pdf");
        Files.writeString(activeFile, "active content");

        Path staleDir1 = stagingManager.resolveAssignmentStagingDir("stale-1");
        Files.createDirectories(staleDir1.resolve("resources"));
        Files.writeString(staleDir1.resolve("resources/old.pdf"), "stale content");

        Path staleDir2 = stagingManager.resolveAssignmentStagingDir("stale-2");
        Files.createDirectories(staleDir2.resolve("resources"));
        Files.writeString(staleDir2.resolve("resources/old2.pdf"), "stale content 2");

        int cleaned = stagingManager.cleanStaleStagingDirectories(Set.of("active-1"));

        assertThat(cleaned).isEqualTo(2);
        assertThat(Files.exists(activeDir)).isTrue();
        assertThat(Files.exists(activeFile)).isTrue();
        assertThat(Files.exists(staleDir1)).isFalse();
        assertThat(Files.exists(staleDir2)).isFalse();
    }

    @Test
    @DisplayName("Should clean incomplete .part files while keeping completed regular files")
    void testCleanIncompletePartFiles() throws IOException {
        Path assignDir = stagingManager.resolveAssignmentStagingDir("active-with-parts");
        Path resDir = assignDir.resolve("resources");
        Files.createDirectories(resDir);

        Path validFile = resDir.resolve("report.pdf");
        Files.writeString(validFile, "valid completed file");

        Path partFile1 = resDir.resolve("report.pdf.part.uuid-1234");
        Files.writeString(partFile1, "incomplete download 1");

        Path partFile2 = resDir.resolve("image.png.part");
        Files.writeString(partFile2, "incomplete download 2");

        int removed = stagingManager.cleanIncompletePartFiles(assignDir);

        assertThat(removed).isEqualTo(2);
        assertThat(Files.exists(validFile)).isTrue();
        assertThat(Files.exists(partFile1)).isFalse();
        assertThat(Files.exists(partFile2)).isFalse();
    }

    @Test
    @DisplayName("Startup crash recovery should purge all directories when active assignments set is empty")
    void testStartupCrashRecovery() throws IOException {
        Path crashDir = stagingManager.resolveAssignmentStagingDir("crashed-run-1");
        Files.createDirectories(crashDir.resolve("resources"));
        Files.writeString(crashDir.resolve("resources/dump.bin"), "crashed data");

        int cleaned = stagingManager.cleanStaleStagingDirectories(Collections.emptySet());

        assertThat(cleaned).isEqualTo(1);
        assertThat(Files.exists(crashDir)).isFalse();
    }
}
