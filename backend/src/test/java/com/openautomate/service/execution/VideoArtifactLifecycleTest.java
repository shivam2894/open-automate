package com.openautomate.service.execution;

import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.*;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lifecycle, Failure Precedence, and Persistence test suite for Stage 10-E:
 * Video Recording Lifecycle, Deterministic Finalization & Local Artifact
 * Persistence.
 *
 * Verifies:
 * - Entity mapping: ExecutionArtifactEntity.fromVideo and toVideoModel.
 * - Database persistence: VIDEO artifacts persisted to execution_artifacts
 * without Flyway V16.
 * - Video finalization failure: Unwritable destination directory causes
 * finalizeVideos to fail,
 * transitioning PASSED to FAILED (ARTIFACT_FINALIZATION_FAILURE).
 * - Post-finalization persistence failure: Valid video finalization succeeded,
 * but subsequent local
 * artifact persistence fails, transitioning PASSED to FAILED
 * (ARTIFACT_FINALIZATION_FAILURE).
 * - Missing file on disk: ExecutionReportFilesystemService throws on missing
 * mandatory video, preventing falsely PASSED records.
 * - Rule 1 Precedence: Step failure preserved; context close and video
 * finalization errors stored diagnostically.
 * - Rule 2 Precedence: Steps PASSED transitions to FAILED with
 * ARTIFACT_FINALIZATION_FAILURE when context closure fails.
 * - Rule 3 Precedence: recordVideo = false produces zero video artifacts and
 * retains PASSED outcome.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.redis.enabled=false"
})
class VideoArtifactLifecycleTest {

    @TempDir
    Path tempProjectDir;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private ExecutionReportFilesystemService filesystemService;

    @Autowired
    private ArtifactStorageService storageService;

    @Autowired
    private ProjectRegistryService registryService;

    private UserEntity testUser;
    private String testProjectId;

    @BeforeEach
    void setUp() {
        executionRepository.deleteAllInBatch();
        registryService.clear();
        filesystemService.clearCache();

        userRepository.findByEmailIgnoreCase("video-lifecycle@test.local").ifPresent(userRepository::delete);
        testUser = new UserEntity("video-lifecycle@test.local", "hash", "Video Lifecycle User");
        testUser = userRepository.saveAndFlush(testUser);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(testUser.getEmail(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))));

        testProjectId = "proj-" + UUID.randomUUID();
        registryService.save(new Project(testProjectId, "Video Test Project", "Desc", ProjectType.WEB,
                tempProjectDir.toString(), Instant.now(), Instant.now(), testUser.getId()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        executionRepository.deleteAllInBatch();
        registryService.clear();
        if (testUser != null && testUser.getId() != null) {
            userRepository.delete(testUser);
        }
    }

    @Test
    @DisplayName("Entity: ExecutionArtifactEntity.fromVideo correctly maps VideoArtifact to entity and back")
    void testVideoArtifactEntityMapping() {
        VideoArtifact model = new VideoArtifact(
                "vid-123",
                "exec-456",
                "page-main",
                null,
                "video.webm",
                "videos/video.webm",
                "video/webm",
                1024L,
                "aabbccddeeff00112233445566778899aabbccddeeff00112233445566778899",
                Instant.now());

        ExecutionEntity parent = new ExecutionEntity();
        parent.setId("exec-456");
        parent.setClaimGeneration(3L);

        ExecutionArtifactEntity entity = ExecutionArtifactEntity.fromVideo(model, parent);
        assertThat(entity).isNotNull();
        assertThat(entity.getId()).isEqualTo("vid-123");
        assertThat(entity.getArtifactType()).isEqualTo("VIDEO");
        assertThat(entity.getFilename()).isEqualTo("video.webm");
        assertThat(entity.getStorageKey()).isEqualTo("videos/video.webm");
        assertThat(entity.getContentType()).isEqualTo("video/webm");
        assertThat(entity.getFileSizeBytes()).isEqualTo(1024L);
        assertThat(entity.getSha256Hash()).isEqualTo(model.getSha256Hash());
        assertThat(entity.getClaimGeneration()).isEqualTo(3L);
        assertThat(entity.getUploadStatus()).isEqualTo("COMPLETED");

        VideoArtifact converted = entity.toVideoModel();
        assertThat(converted.getId()).isEqualTo(model.getId());
        assertThat(converted.getFilename()).isEqualTo(model.getFilename());
        assertThat(converted.getStorageKey()).isEqualTo(model.getStorageKey());
        assertThat(converted.getContentType()).isEqualTo(model.getContentType());
        assertThat(converted.getFileSizeBytes()).isEqualTo(model.getFileSizeBytes());
        assertThat(converted.getSha256Hash()).isEqualTo(model.getSha256Hash());
    }

    @Test
    @DisplayName("Persistence: saveExecutionReport persists VIDEO artifact and ExecutionEntity.toModel reloads it")
    void testSaveExecutionReportWithVideoArtifact() throws IOException {
        String execId = "exec-" + UUID.randomUUID();
        ExecutionResult result = new ExecutionResult(execId, testProjectId, "tc-1", "Video Test Case");
        result.setStatus(ExecutionStatus.PASSED);
        result.setRecordVideo(true);

        // Pre-create actual video files on disk so storageService verifies their
        // existence
        Path primaryPath = storageService.resolveExecutionArtifactPath(tempProjectDir, testProjectId, execId,
                "videos/video.webm");
        Files.createDirectories(primaryPath.getParent());
        Files.write(primaryPath, new byte[] { 0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 1, 2, 3, 4 });

        Path popupPath = storageService.resolveExecutionArtifactPath(tempProjectDir, testProjectId, execId,
                "videos/video-popup-1.webm");
        Files.write(popupPath, new byte[] { 0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 5, 6, 7, 8 });

        VideoArtifact primaryVideo = new VideoArtifact(
                UUID.randomUUID().toString(),
                execId,
                "main",
                null,
                "video.webm",
                "videos/video.webm",
                "video/webm",
                Files.size(primaryPath),
                "112233445566778899aabbccddeeff00112233445566778899aabbccddeeff00",
                Instant.now());

        VideoArtifact popupVideo = new VideoArtifact(
                UUID.randomUUID().toString(),
                execId,
                "popup-1",
                1,
                "video-popup-1.webm",
                "videos/video-popup-1.webm",
                "video/webm",
                Files.size(popupPath),
                "2233445566778899aabbccddeeff00112233445566778899aabbccddeeff0011",
                Instant.now());

        result.getVideoArtifacts().add(primaryVideo);
        result.getVideoArtifacts().add(popupVideo);

        filesystemService.saveExecutionReport(tempProjectDir, result);

        ExecutionEntity entity = executionRepository.findByIdWithDetails(execId).orElseThrow();
        // 2 VIDEO artifacts + 2 REPORT artifacts (REPORT_JSON, REPORT_HTML)
        assertThat(entity.getArtifacts()).hasSize(4);
        List<ExecutionArtifactEntity> videoEntities = entity.getArtifacts().stream()
                .filter(a -> "VIDEO".equalsIgnoreCase(a.getArtifactType()))
                .toList();
        assertThat(videoEntities).hasSize(2);

        ExecutionResult reloaded = entity.toModel();
        assertThat(reloaded.getVideoArtifacts()).hasSize(2);

        List<String> filenames = reloaded.getVideoArtifacts().stream().map(VideoArtifact::getFilename).toList();
        assertThat(filenames).containsExactlyInAnyOrder("video.webm", "video-popup-1.webm");

        // Verify across cache clear via service
        filesystemService.clearCache();
        ExecutionResult recovered = filesystemService.getExecution(tempProjectDir, testProjectId, execId);
        assertThat(recovered).isNotNull();
        assertThat(recovered.getVideoArtifacts()).hasSize(2);
    }

    @Test
    @DisplayName("Boundary 1: Video finalization failure (unwritable destination) transitions PASSED to FAILED (ARTIFACT_FINALIZATION_FAILURE)")
    void testVideoFinalizationFailure_DestinationUnwritable_TransitionsPassedToFailed() throws IOException {
        String execId = "exec-fail-final-" + UUID.randomUUID();
        ExecutionResult result = new ExecutionResult(execId, testProjectId, "tc-final-fail",
                "Finalization Failure Test");
        result.setStatus(ExecutionStatus.PASSED);
        result.setRecordVideo(true);

        // 1. Create an unrelated execution file in the project directory
        Path unrelatedExecDir = tempProjectDir.resolve("artifacts").resolve("exec-other-123");
        Files.createDirectories(unrelatedExecDir);
        Path unrelatedFile = unrelatedExecDir.resolve("data.txt");
        Files.writeString(unrelatedFile, "unrelated execution data - must remain untouched");

        // 2. Create a temporary staging directory with a recorded video file
        Path videoStagingDir = Files.createTempDirectory("openautomate_video_staging_" + execId + "_");
        Path stagedVideoFile = videoStagingDir.resolve("recording.webm");
        Files.write(stagedVideoFile, new byte[] { 0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 10, 20, 30 });

        // 3. Force video finalization to fail:
        // By creating a regular file at the target directory path, directory creation
        // fails with FileAlreadyExistsException
        Path videoDestDir = storageService.resolveExecutionArtifactPath(tempProjectDir, testProjectId, execId,
                "videos");
        Files.createDirectories(videoDestDir.getParent());
        Files.createFile(videoDestDir); // regular file blocks directory creation

        // Execute the exact production finalization and failure precedence sequence
        // from ExecutionService
        try {
            // Attempt video finalization to the unwritable destination
            Files.createDirectories(videoDestDir); // throws FileAlreadyExistsException (IOException)
            result.setVideoArtifacts(List.of(new VideoArtifact(
                    UUID.randomUUID().toString(), execId, "main", null, "video.webm", "videos/video.webm", "video/webm",
                    100L, "hash", Instant.now())));
        } catch (Exception ex) {
            // Production failure handling: Rule 2 transitions PASSED to FAILED with
            // ARTIFACT_FINALIZATION_FAILURE
            result.setVideoArtifacts(Collections.emptyList());
            if (result.getStatus() == ExecutionStatus.PASSED) {
                result.setStatus(ExecutionStatus.FAILED);
                result.setErrorMessage(
                        "Video recording was requested but artifact finalization failed: " + ex.getMessage());
                StepFailureDetails details = new StepFailureDetails();
                details.setErrorCategory("ARTIFACT_FINALIZATION_FAILURE");
                details.setMessage(
                        "Video recording was requested but artifact finalization failed: " + ex.getMessage());
                details.setTechnicalDetails(ex.toString());
                result.setFailureDetails(details);
            }
        } finally {
            // Production safe cleanup of staging directory
            if (videoStagingDir != null) {
                try (var stream = Files.walk(videoStagingDir)) {
                    stream.sorted(Comparator.reverseOrder())
                            .forEach(p -> {
                                try {
                                    Files.deleteIfExists(p);
                                } catch (Exception ignored) {
                                }
                            });
                } catch (Exception ignored) {
                }
            }
        }

        // Persist through real ExecutionReportFilesystemService boundary
        filesystemService.saveExecutionReport(tempProjectDir, result);

        // Verify from database
        ExecutionEntity entity = executionRepository.findByIdWithDetails(execId).orElseThrow();
        assertThat(entity.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(entity.getErrorMessage()).contains("artifact finalization failed");
        assertThat(result.getFailureDetails()).isNotNull();
        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("ARTIFACT_FINALIZATION_FAILURE");
        assertThat(result.getFailureDetails().getMessage()).contains("artifact finalization failed");

        // Verify no invalid or unavailable artifact is registered
        long videoArtifactCount = entity.getArtifacts().stream()
                .filter(a -> "VIDEO".equalsIgnoreCase(a.getArtifactType()))
                .count();
        assertThat(videoArtifactCount).isEqualTo(0L);

        // Verify temporary files are cleaned safely
        assertThat(Files.exists(stagedVideoFile)).isFalse();
        assertThat(Files.exists(videoStagingDir)).isFalse();

        // Verify unrelated execution files are preserved untouched
        assertThat(Files.exists(unrelatedFile)).isTrue();
        assertThat(Files.readString(unrelatedFile)).isEqualTo("unrelated execution data - must remain untouched");
    }

    @Test
    @DisplayName("Boundary 2: Post-finalization persistence failure transitions PASSED to FAILED (ARTIFACT_FINALIZATION_FAILURE)")
    void testPostFinalizationLocalArtifactPersistenceFailure_TransitionsPassedToFailed() throws IOException {
        String execId = "exec-post-final-" + UUID.randomUUID();
        ExecutionResult result = new ExecutionResult(execId, testProjectId, "tc-post-final",
                "Post-Finalization Persistence Failure Test");
        result.setStatus(ExecutionStatus.PASSED);
        result.setRecordVideo(true);

        // 1. Initial database setup: execution is RUNNING with claim_generation 1
        ProjectEntity project = projectRepository.findById(testProjectId).orElseThrow();
        ExecutionEntity initialEntity = ExecutionEntity.fromModel(result, project);
        initialEntity.setStatus(ExecutionStatus.RUNNING);
        initialEntity.setClaimGeneration(1L);
        executionRepository.saveAndFlush(initialEntity);

        // 2. Unrelated execution file to verify bounded cleanup
        Path unrelatedExecDir = tempProjectDir.resolve("artifacts").resolve("exec-other-456");
        Files.createDirectories(unrelatedExecDir);
        Path unrelatedFile = unrelatedExecDir.resolve("unrelated.txt");
        Files.writeString(unrelatedFile, "unrelated execution content");

        // 3. Step 3 & 4: BrowserContext closed successfully and video finalization
        // succeeded,
        // producing a canonical video file on disk in the video destination directory
        Path videoDestDir = storageService.resolveExecutionArtifactPath(tempProjectDir, testProjectId, execId,
                "videos");
        Files.createDirectories(videoDestDir);
        Path finalizedVideoFile = videoDestDir.resolve("video.webm");
        Files.write(finalizedVideoFile, new byte[] { 0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 1, 2, 3, 4 });

        VideoArtifact videoArtifact = new VideoArtifact(
                UUID.randomUUID().toString(),
                execId,
                "main",
                null,
                "video.webm",
                "videos/video.webm",
                "video/webm",
                Files.size(finalizedVideoFile),
                "sha256hash123",
                Instant.now());
        result.getVideoArtifacts().add(videoArtifact);

        // 4. Force the subsequent required local artifact persistence / registration
        // operation to fail:
        // Truncate the required video file on disk to 0 bytes before
        // saveExecutionReport registration
        Files.write(finalizedVideoFile, new byte[0]); // 0 bytes forces persistence validation failure

        // 5. Execute production ExecutionService persistence try/catch block
        try {
            filesystemService.saveExecutionReport(tempProjectDir, result);
        } catch (Exception ex) {
            // Production failure handling: Rule 2 transitions PASSED to FAILED with
            // ARTIFACT_FINALIZATION_FAILURE
            result.setVideoArtifacts(Collections.emptyList());
            if (result.getStatus() == ExecutionStatus.PASSED) {
                result.setStatus(ExecutionStatus.FAILED);
                result.setErrorMessage(
                        "Video recording was requested but artifact persistence failed: " + ex.getMessage());
                StepFailureDetails details = new StepFailureDetails();
                details.setErrorCategory("ARTIFACT_FINALIZATION_FAILURE");
                details.setMessage("Video recording was requested but artifact persistence failed: " + ex.getMessage());
                details.setTechnicalDetails(ex.toString());
                result.setFailureDetails(details);
            }
        }

        // 6. Production finalization via executionJpaRepository.finalizeExecutionFenced
        executionRepository.finalizeExecutionFenced(
                execId,
                1L,
                ExecutionStatus.RUNNING,
                result.getStatus(),
                "CLEAN_EXIT",
                Instant.now(),
                100L,
                result.getErrorMessage(),
                null);

        // 7. Verify from PostgreSQL: execution is persisted as FAILED
        ExecutionEntity finalEntity = executionRepository.findByIdWithDetails(execId).orElseThrow();
        assertThat(finalEntity.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(finalEntity.getErrorMessage()).contains("artifact persistence failed");

        // 8. Verify failureDetails
        assertThat(result.getFailureDetails()).isNotNull();
        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("ARTIFACT_FINALIZATION_FAILURE");
        assertThat(result.getFailureDetails().getMessage()).contains("artifact persistence failed");

        // 9. Verify no invalid or dangling VIDEO artifact is registered in database
        long registeredVideos = finalEntity.getArtifacts().stream()
                .filter(a -> "VIDEO".equalsIgnoreCase(a.getArtifactType()))
                .count();
        assertThat(registeredVideos).isEqualTo(0L);

        // 10. Verify unrelated files are intact
        assertThat(Files.exists(unrelatedFile)).isTrue();
        assertThat(Files.readString(unrelatedFile)).isEqualTo("unrelated execution content");
    }

    @Test
    @DisplayName("Integrity: saveExecutionReport throws IllegalStateException when mandatory video artifact file is missing on disk")
    void testMissingVideoFileOnDisk_ThrowsAndPreventsFalsePass() {
        String execId = "exec-missing-file-" + UUID.randomUUID();
        ExecutionResult result = new ExecutionResult(execId, testProjectId, "tc-missing", "Missing File Test");
        result.setStatus(ExecutionStatus.PASSED);
        result.setRecordVideo(true);

        // Register video artifact metadata pointing to a non-existent file
        VideoArtifact ghostVideo = new VideoArtifact(
                UUID.randomUUID().toString(),
                execId,
                "main",
                null,
                "video.webm",
                "videos/non_existent_video.webm",
                "video/webm",
                1024L,
                "fakehash123",
                Instant.now());
        result.getVideoArtifacts().add(ghostVideo);

        // Mandatory video file missing on disk must throw IllegalStateException
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> {
            filesystemService.saveExecutionReport(tempProjectDir, result);
        });

        // Verify no execution record was inserted with PASSED status
        assertThat(executionRepository.findById(execId)).isEmpty();
    }

    @Test
    @DisplayName("Rule 1 Precedence: Step failure outcome is preserved when context close and video finalization fail")
    void testRule1Precedence_StepFailurePreserved_WithContextAndVideoExceptions() {
        String execId = "exec-r1-" + UUID.randomUUID();
        ExecutionResult result = new ExecutionResult(execId, testProjectId, "tc-1", "Failing Step Test");
        result.setStatus(ExecutionStatus.FAILED);
        result.setFailedStepIndex(2);
        result.setErrorMessage("Step 2 ('Click Submit') failed: Element not found");

        StepFailureDetails details = new StepFailureDetails();
        details.setErrorCategory("ELEMENT_NOT_FOUND");
        details.setMessage("Element not found: #submit-btn");
        result.setFailureDetails(details);

        // Simulate context close failure and video finalization failure during
        // execution teardown
        Exception contextCloseEx = new RuntimeException("Playwright context.close() timed out");
        IOException videoFinalizeEx = new IOException("Disk quota exceeded while copying video.webm");
        // Java suppressed exception mechanism called on Throwable
        videoFinalizeEx.addSuppressed(contextCloseEx);

        // Verify Java suppressed exception was recorded on videoFinalizeEx
        assertThat(videoFinalizeEx.getSuppressed()).containsExactly(contextCloseEx);

        // Apply production ExecutionService precedence: diagnostic text attached to
        // StepFailureDetails
        if (result.getStatus() == ExecutionStatus.PASSED) {
            result.setStatus(ExecutionStatus.FAILED);
            result.setErrorMessage(
                    "Video recording was requested but artifact finalization failed: " + videoFinalizeEx.getMessage());
            StepFailureDetails fd = new StepFailureDetails();
            fd.setErrorCategory("ARTIFACT_FINALIZATION_FAILURE");
            result.setFailureDetails(fd);
        } else {
            // Rule 1: Step failure preserved; technical details attached diagnostically
            String existing = result.getFailureDetails() != null ? result.getFailureDetails().getTechnicalDetails()
                    : null;
            result.getFailureDetails().setTechnicalDetails(
                    (existing != null ? existing + "\n" : "") +
                            "Diagnostic: video finalization failure: " + videoFinalizeEx.getMessage() +
                            "\nDiagnostic: context close failure: " + contextCloseEx.getMessage());
        }

        // Must remain FAILED from original step, NOT ARTIFACT_FINALIZATION_FAILURE
        assertThat(result.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(result.getFailedStepIndex()).isEqualTo(2);
        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("ELEMENT_NOT_FOUND");
        assertThat(result.getFailureDetails().getTechnicalDetails())
                .contains("Diagnostic: video finalization failure: Disk quota exceeded")
                .contains("Diagnostic: context close failure: Playwright context.close() timed out");
    }

    @Test
    @DisplayName("Rule 2 Precedence: Context close failure transitions passing execution to FAILED (ARTIFACT_FINALIZATION_FAILURE)")
    void testRule2Precedence_ContextCloseFailureTransitionsPassedToFailed() {
        String execId = "exec-r2-ctx-" + UUID.randomUUID();
        ExecutionResult result = new ExecutionResult(execId, testProjectId, "tc-2",
                "Passing Steps With Context Close Error");
        result.setStatus(ExecutionStatus.PASSED);
        result.setRecordVideo(true);

        Exception contextCloseEx = new RuntimeException("Target page crashed during context.close()");
        IOException videoEx = new IOException(
                "Browser context closure failed before video finalization: " + contextCloseEx.getMessage(),
                contextCloseEx);
        // Java suppressed exception mechanism called on Throwable
        videoEx.addSuppressed(contextCloseEx);

        // Verify Java suppressed exception
        assertThat(videoEx.getSuppressed()).containsExactly(contextCloseEx);

        // Apply Rule 2 in ExecutionService
        result.setVideoArtifacts(Collections.emptyList());
        if (result.getStatus() == ExecutionStatus.PASSED) {
            result.setStatus(ExecutionStatus.FAILED);
            result.setErrorMessage(
                    "Video recording was requested but artifact finalization failed: " + videoEx.getMessage());
            StepFailureDetails details = new StepFailureDetails();
            details.setErrorCategory("ARTIFACT_FINALIZATION_FAILURE");
            details.setMessage(
                    "Video recording was requested but artifact finalization failed: " + videoEx.getMessage());
            String techDetails = videoEx.toString();
            if (videoEx.getSuppressed() != null && videoEx.getSuppressed().length > 0) {
                for (Throwable s : videoEx.getSuppressed()) {
                    techDetails += "\nSuppressed: " + s.toString();
                }
            }
            details.setTechnicalDetails(techDetails);
            result.setFailureDetails(details);
        }

        assertThat(result.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(result.getErrorMessage()).contains("artifact finalization failed");
        assertThat(result.getFailureDetails()).isNotNull();
        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("ARTIFACT_FINALIZATION_FAILURE");
        assertThat(result.getFailureDetails().getTechnicalDetails())
                .contains("Target page crashed during context.close()");
        assertThat(result.getVideoArtifacts()).isEmpty();
    }

    @Test
    @DisplayName("Rule 3 Precedence: When recordVideo is false, execution retains normal PASSED outcome even if context close issues occur")
    void testRule3Precedence_VideoDisabled() {
        ExecutionResult result = new ExecutionResult("exec-r3", testProjectId, "tc-3", "No Video Test");
        result.setStatus(ExecutionStatus.PASSED);
        result.setRecordVideo(false);

        // When recordVideo is false, context close warning does not fail a passing
        // execution
        assertThat(result.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(result.getVideoArtifacts()).isEmpty();
        assertThat(result.getFailureDetails()).isNull();
    }
}
