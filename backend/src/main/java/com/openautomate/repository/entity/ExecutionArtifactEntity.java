package com.openautomate.repository.entity;

import com.openautomate.model.execution.ScreenshotArtifact;
import com.openautomate.model.execution.ScreenshotPhase;
import com.openautomate.model.execution.TraceArtifact;
import com.openautomate.model.execution.TraceCaptureStatus;
import com.openautomate.model.execution.VideoArtifact;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "execution_artifacts", uniqueConstraints = {
        @UniqueConstraint(name = "uq_artifacts_idempotency", columnNames = {
                "execution_id", "claim_generation", "idempotency_key"
        })
})
public class ExecutionArtifactEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_id", nullable = false)
    private ExecutionEntity execution;

    @Column(name = "artifact_type", length = 32, nullable = false)
    private String artifactType; // "SCREENSHOT", "TRACE", "REPORT_JSON", "REPORT_HTML"

    @Column(name = "filename", length = 255, nullable = false)
    private String filename;

    @Column(name = "storage_key", length = 1024, nullable = false)
    private String storageKey;

    @Column(name = "content_type", length = 64)
    private String contentType;

    @Column(name = "file_size_bytes", nullable = false)
    private long fileSizeBytes;

    @Column(name = "sha256_hash", length = 64)
    private String sha256Hash;

    @Column(name = "step_index")
    private Integer stepIndex;

    @Column(name = "invocation_id", length = 64)
    private String invocationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "screenshot_phase", length = 32)
    private ScreenshotPhase screenshotPhase;

    @Enumerated(EnumType.STRING)
    @Column(name = "trace_capture_status", length = 32)
    private TraceCaptureStatus traceCaptureStatus;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt;

    @Column(name = "claim_generation", nullable = false)
    private long claimGeneration = 1L;

    @Column(name = "assignment_id", length = 64)
    private String assignmentId;

    @Column(name = "worker_id", length = 64)
    private String workerId;

    @Column(name = "worker_incarnation_id", length = 36)
    private String workerIncarnationId;

    @Column(name = "data_iteration_index")
    private Integer dataIterationIndex;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "upload_status", length = 32, nullable = false)
    private String uploadStatus = "COMPLETED";

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    @Column(name = "local_reference_path", length = 1024)
    private String localReferencePath;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "deletion_reason", length = 64)
    private String deletionReason;

    public ExecutionArtifactEntity() {
    }

    public static ExecutionArtifactEntity fromScreenshot(ScreenshotArtifact screenshot, ExecutionEntity parent) {
        if (screenshot == null) return null;
        ExecutionArtifactEntity entity = new ExecutionArtifactEntity();
        entity.setId(screenshot.getId() != null ? screenshot.getId() : UUID.randomUUID().toString());
        entity.setExecution(parent);
        entity.setArtifactType("SCREENSHOT");
        entity.setFilename(screenshot.getFilename());
        entity.setStorageKey(screenshot.getStorageKey());
        entity.setContentType(screenshot.getContentType() != null ? screenshot.getContentType() : "image/png");
        entity.setFileSizeBytes(screenshot.getFileSizeBytes());
        entity.setSha256Hash(screenshot.getSha256Hash());
        entity.setStepIndex(screenshot.getStepIndex());
        entity.setInvocationId(screenshot.getInvocationId());
        entity.setScreenshotPhase(screenshot.getPhase());
        entity.setCapturedAt(screenshot.getCapturedAt() != null ? screenshot.getCapturedAt() : Instant.now());
        entity.setClaimGeneration(parent != null ? parent.getClaimGeneration() : 1L);
        return entity;
    }

    public static ExecutionArtifactEntity fromTrace(TraceArtifact trace, ExecutionEntity parent) {
        if (trace == null || trace.getStatus() != TraceCaptureStatus.RECORDED) return null;
        ExecutionArtifactEntity entity = new ExecutionArtifactEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setExecution(parent);
        entity.setArtifactType("TRACE");
        entity.setFilename(trace.getFilename() != null ? trace.getFilename() : "trace.zip");
        entity.setStorageKey(trace.getStorageKey() != null ? trace.getStorageKey() : "traces/trace.zip");
        entity.setContentType(trace.getContentType() != null ? trace.getContentType() : "application/zip");
        entity.setFileSizeBytes(trace.getFileSizeBytes());
        entity.setSha256Hash(trace.getSha256Hash());
        entity.setTraceCaptureStatus(trace.getStatus());
        entity.setErrorMessage(trace.getErrorMessage());
        entity.setCapturedAt(trace.getCapturedAt() != null ? trace.getCapturedAt() : Instant.now());
        entity.setClaimGeneration(parent != null ? parent.getClaimGeneration() : 1L);
        return entity;
    }

    public static ExecutionArtifactEntity fromReport(String artifactType, String filename, String storageKey, String contentType, long size, String sha256Hash, ExecutionEntity parent) {
        ExecutionArtifactEntity entity = new ExecutionArtifactEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setExecution(parent);
        entity.setArtifactType(artifactType);
        entity.setFilename(filename);
        entity.setStorageKey(storageKey);
        entity.setContentType(contentType);
        entity.setFileSizeBytes(size);
        entity.setSha256Hash(sha256Hash);
        entity.setCapturedAt(Instant.now());
        entity.setClaimGeneration(parent != null ? parent.getClaimGeneration() : 1L);
        return entity;
    }

    public static ExecutionArtifactEntity fromDownload(com.openautomate.model.execution.DownloadArtifact download, ExecutionEntity parent) {
        if (download == null) return null;
        ExecutionArtifactEntity entity = new ExecutionArtifactEntity();
        entity.setId(download.getId() != null ? download.getId() : UUID.randomUUID().toString());
        entity.setExecution(parent);
        entity.setArtifactType("DOWNLOAD");
        entity.setFilename(download.getSanitizedFilename());
        entity.setStorageKey(download.getStorageKey());
        entity.setContentType(download.getContentType());
        entity.setFileSizeBytes(download.getFileSizeBytes());
        entity.setSha256Hash(download.getSha256Hash());
        entity.setStepIndex(download.getStepIndex());
        entity.setInvocationId(download.getInvocationId());
        entity.setCapturedAt(download.getCapturedAt() != null ? download.getCapturedAt() : Instant.now());
        entity.setClaimGeneration(parent != null ? parent.getClaimGeneration() : 1L);
        entity.setUploadStatus("COMPLETED");
        entity.setUploadedAt(Instant.now());
        return entity;
    }

    public static ExecutionArtifactEntity fromVideo(VideoArtifact video, ExecutionEntity parent) {
        if (video == null) return null;
        ExecutionArtifactEntity entity = new ExecutionArtifactEntity();
        entity.setId(video.getId() != null ? video.getId() : UUID.randomUUID().toString());
        entity.setExecution(parent);
        entity.setArtifactType("VIDEO");
        entity.setFilename(video.getFilename());
        entity.setStorageKey(video.getStorageKey());
        entity.setContentType(video.getContentType() != null ? video.getContentType() : "video/webm");
        entity.setFileSizeBytes(video.getFileSizeBytes());
        entity.setSha256Hash(video.getSha256Hash());
        entity.setCapturedAt(video.getCapturedAt() != null ? video.getCapturedAt() : Instant.now());
        entity.setClaimGeneration(parent != null ? parent.getClaimGeneration() : 1L);
        entity.setUploadStatus("COMPLETED");
        entity.setUploadedAt(Instant.now());
        return entity;
    }

    public ScreenshotArtifact toScreenshotModel() {
        ScreenshotPhase phase = this.screenshotPhase;
        if (phase == null) {
            if ("STEP_FAILURE".equalsIgnoreCase(this.artifactType)) {
                phase = ScreenshotPhase.FAILURE;
            } else if ("STEP_BEFORE".equalsIgnoreCase(this.artifactType)) {
                phase = ScreenshotPhase.BEFORE_STEP;
            } else if ("STEP_AFTER".equalsIgnoreCase(this.artifactType)) {
                phase = ScreenshotPhase.AFTER_STEP;
            }
        }
        ScreenshotArtifact model = new ScreenshotArtifact(
                this.id,
                this.stepIndex != null ? this.stepIndex : 0,
                phase,
                this.filename,
                this.storageKey,
                this.capturedAt,
                this.fileSizeBytes,
                this.sha256Hash,
                this.contentType
        );
        model.setInvocationId(this.invocationId);
        if (this.stepIndex != null && this.stepIndex > 0) {
            model.setExecutionSeq(this.stepIndex);
        }
        return model;
    }

    public TraceArtifact toTraceModel() {
        TraceArtifact model = new TraceArtifact(
                this.filename,
                this.storageKey,
                this.traceCaptureStatus != null ? this.traceCaptureStatus : TraceCaptureStatus.RECORDED,
                this.capturedAt,
                this.fileSizeBytes,
                this.sha256Hash,
                this.contentType
        );
        model.setErrorMessage(this.errorMessage);
        return model;
    }

    public com.openautomate.model.execution.DownloadArtifact toDownloadModel() {
        return new com.openautomate.model.execution.DownloadArtifact(
                this.id,
                this.execution != null ? this.execution.getId() : null,
                this.stepIndex != null ? this.stepIndex : 0,
                this.filename,
                this.filename,
                this.storageKey,
                this.fileSizeBytes,
                this.sha256Hash,
                this.contentType,
                "COMPLETED",
                this.capturedAt != null ? this.capturedAt : Instant.now()
        );
    }

    public VideoArtifact toVideoModel() {
        return new VideoArtifact(
                this.id,
                this.execution != null ? this.execution.getId() : null,
                null,
                null,
                this.filename,
                this.storageKey,
                this.contentType,
                this.fileSizeBytes,
                this.sha256Hash,
                this.capturedAt != null ? this.capturedAt : Instant.now()
        );
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getInvocationId() {
        return invocationId;
    }

    public void setInvocationId(String invocationId) {
        this.invocationId = invocationId;
    }

    public ExecutionEntity getExecution() {
        return execution;
    }

    public void setExecution(ExecutionEntity execution) {
        this.execution = execution;
    }

    public String getArtifactType() {
        return artifactType;
    }

    public void setArtifactType(String artifactType) {
        this.artifactType = artifactType;
    }

    public String getFilename() {
        return filename;
    }

    public void setFilename(String filename) {
        this.filename = filename;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public long getFileSizeBytes() {
        return fileSizeBytes;
    }

    public void setFileSizeBytes(long fileSizeBytes) {
        this.fileSizeBytes = fileSizeBytes;
    }

    public String getSha256Hash() {
        return sha256Hash;
    }

    public void setSha256Hash(String sha256Hash) {
        this.sha256Hash = sha256Hash;
    }

    public Integer getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(Integer stepIndex) {
        this.stepIndex = stepIndex;
    }

    public ScreenshotPhase getScreenshotPhase() {
        return screenshotPhase;
    }

    public void setScreenshotPhase(ScreenshotPhase screenshotPhase) {
        this.screenshotPhase = screenshotPhase;
    }

    public TraceCaptureStatus getTraceCaptureStatus() {
        return traceCaptureStatus;
    }

    public void setTraceCaptureStatus(TraceCaptureStatus traceCaptureStatus) {
        this.traceCaptureStatus = traceCaptureStatus;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public String getWorkerId() {
        return workerId;
    }

    public void setWorkerId(String workerId) {
        this.workerId = workerId;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public Integer getDataIterationIndex() {
        return dataIterationIndex;
    }

    public void setDataIterationIndex(Integer dataIterationIndex) {
        this.dataIterationIndex = dataIterationIndex;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getUploadStatus() {
        return uploadStatus;
    }

    public void setUploadStatus(String uploadStatus) {
        this.uploadStatus = uploadStatus;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(Instant uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public String getLocalReferencePath() {
        return localReferencePath;
    }

    public void setLocalReferencePath(String localReferencePath) {
        this.localReferencePath = localReferencePath;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public String getDeletionReason() {
        return deletionReason;
    }

    public void setDeletionReason(String deletionReason) {
        this.deletionReason = deletionReason;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ExecutionArtifactEntity that = (ExecutionArtifactEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
