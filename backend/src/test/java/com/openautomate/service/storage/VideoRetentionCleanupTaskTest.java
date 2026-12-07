package com.openautomate.service.storage;

import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class VideoRetentionCleanupTaskTest {

    @TempDir
    Path tempDir;

    @Test
    void purgeExpiredVideos_deletesFileAndPreservesLocalReferencePath() {
        ExecutionArtifactJpaRepository repo = mock(ExecutionArtifactJpaRepository.class);
        ArtifactStorageService storage = mock(ArtifactStorageService.class);

        ProjectEntity project = new ProjectEntity();
        project.setId("proj-1");
        project.setFilesystemPath(tempDir.toString());

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId("exec-1");
        execution.setProject(project);

        ExecutionArtifactEntity artifact = new ExecutionArtifactEntity();
        artifact.setId("art-1");
        artifact.setExecution(execution);
        artifact.setArtifactType("VIDEO");
        artifact.setFilename("video.webm");
        artifact.setStorageKey("videos/video.webm");
        artifact.setUploadStatus("UPLOADED");
        artifact.setCapturedAt(Instant.now().minus(16, ChronoUnit.DAYS));
        artifact.setLocalReferencePath("/Users/qa/Videos/exec-1/video.webm");

        when(repo.findByArtifactTypeAndDeletedAtIsNullAndCapturedAtBefore(eq("VIDEO"), any(Instant.class)))
                .thenReturn(List.of(artifact));

        VideoRetentionCleanupTask task = new VideoRetentionCleanupTask(repo, storage, 15);
        int count = task.purgeExpiredVideos();

        assertThat(count).isEqualTo(1);
        verify(storage).deleteExecutionArtifact(tempDir, "proj-1", "exec-1", "videos/video.webm");
        verify(repo).save(artifact);
        assertThat(artifact.getDeletedAt()).isNotNull();
        assertThat(artifact.getDeletionReason()).isEqualTo(VideoRetentionCleanupTask.DELETION_REASON_RETENTION);
        assertThat(artifact.getUploadStatus()).isEqualTo("EXPIRED");
        assertThat(artifact.getLocalReferencePath()).isEqualTo("/Users/qa/Videos/exec-1/video.webm");
    }

    @Test
    void purgeExpiredVideos_returnsZeroWhenNoExpiredVideos() {
        ExecutionArtifactJpaRepository repo = mock(ExecutionArtifactJpaRepository.class);
        ArtifactStorageService storage = mock(ArtifactStorageService.class);

        when(repo.findByArtifactTypeAndDeletedAtIsNullAndCapturedAtBefore(eq("VIDEO"), any(Instant.class)))
                .thenReturn(List.of());

        VideoRetentionCleanupTask task = new VideoRetentionCleanupTask(repo, storage, 15);
        int count = task.purgeExpiredVideos();

        assertThat(count).isZero();
        verifyNoInteractions(storage);
    }
}
