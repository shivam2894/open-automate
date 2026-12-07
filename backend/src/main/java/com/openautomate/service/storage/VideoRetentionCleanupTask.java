package com.openautomate.service.storage;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Scheduled 15-day automatic retention cleanup for recorded execution VIDEO artifacts.
 * Deletes physical video files from server storage after the retention window while preserving
 * the database metadata row and any user-saved localReferencePath.
 */
@Component
public class VideoRetentionCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(VideoRetentionCleanupTask.class);
    public static final int DEFAULT_VIDEO_RETENTION_DAYS = 15;
    public static final String DELETION_REASON_RETENTION = "RETENTION_EXPIRED_15D";

    private final ExecutionArtifactJpaRepository artifactRepository;
    private final ArtifactStorageService storageService;
    private final int retentionDays;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public VideoRetentionCleanupTask(
            ExecutionArtifactJpaRepository artifactRepository,
            ArtifactStorageService storageService,
            @Value("${openautomate.storage.video-retention-days:15}") int retentionDays) {
        this.artifactRepository = artifactRepository;
        this.storageService = storageService;
        this.retentionDays = retentionDays > 0 ? retentionDays : DEFAULT_VIDEO_RETENTION_DAYS;
    }

    @Scheduled(cron = "${openautomate.storage.video-retention-cron:0 30 2 * * ?}")
    @Transactional
    public int purgeExpiredVideos() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return 0;
        }
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        List<ExecutionArtifactEntity> expired =
                artifactRepository.findByArtifactTypeAndDeletedAtIsNullAndCapturedAtBefore("VIDEO", cutoff);
        if (expired.isEmpty()) {
            return 0;
        }

        int deletedCount = 0;
        for (ExecutionArtifactEntity entity : expired) {
            try {
                ExecutionEntity exec = entity.getExecution();
                ProjectEntity project = exec != null ? exec.getProject() : null;
                if (exec != null && project != null) {
                    String rawPath = project.getFilesystemPath();
                    Path projectPath = (rawPath != null && !rawPath.isBlank())
                            ? Paths.get(rawPath)
                            : Paths.get(System.getProperty("user.home"), "openautomate-workspace", project.getId());
                    String storageKey = entity.getStorageKey() != null && !entity.getStorageKey().isBlank()
                            ? entity.getStorageKey()
                            : "videos/" + entity.getFilename();
                    storageService.deleteExecutionArtifact(projectPath, project.getId(), exec.getId(), storageKey);
                }
                entity.setDeletedAt(Instant.now());
                entity.setDeletionReason(DELETION_REASON_RETENTION);
                entity.setUploadStatus("EXPIRED");
                artifactRepository.save(entity);
                deletedCount++;
            } catch (Exception ex) {
                log.warn("Failed to purge expired video artifact {}: {}", entity.getId(), ex.getMessage());
            }
        }
        if (deletedCount > 0) {
            log.info("Video retention cleanup purged {} expired VIDEO artifact(s) older than {} days.",
                    deletedCount, retentionDays);
        }
        return deletedCount;
    }
}
