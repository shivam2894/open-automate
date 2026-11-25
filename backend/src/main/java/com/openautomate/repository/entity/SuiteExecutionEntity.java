package com.openautomate.repository.entity;

import com.openautomate.model.execution.TraceRecordingMode;
import com.openautomate.model.suite.*;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Entity
@Table(name = "suite_executions")
public class SuiteExecutionEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private ProjectEntity project;

    @Column(name = "suite_id", length = 64, nullable = false)
    private String suiteId;

    @Column(name = "suite_name", length = 255, nullable = false)
    private String suiteName;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private SuiteExecutionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_policy", length = 32, nullable = false)
    private FailurePolicy failurePolicy;

    @Enumerated(EnumType.STRING)
    @Column(name = "browser_mode", length = 32, nullable = false)
    private SuiteBrowserMode browserMode;

    @Column(name = "parallel_workers", nullable = false)
    private int parallelWorkers = 1;

    @Column(name = "git_commit_sha", length = 64)
    private String gitCommitSha;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "end_time")
    private Instant endTime;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "total_test_cases", nullable = false)
    private int totalTestCases;

    @Column(name = "passed_count", nullable = false)
    private int passedCount;

    @Column(name = "failed_count", nullable = false)
    private int failedCount;

    @Column(name = "not_run_count", nullable = false)
    private int notRunCount;

    @Column(name = "current_test_case_index", nullable = false)
    private int currentTestCaseIndex;

    @Column(name = "current_test_case_name", length = 255)
    private String currentTestCaseName;

    @Column(name = "current_test_case_id", length = 64)
    private String currentTestCaseId;

    @Column(name = "stop_reason", columnDefinition = "TEXT")
    private String stopReason;

    @Column(name = "failure_summary", columnDefinition = "TEXT")
    private String failureSummary;

    @Column(name = "screenshot_on_failure", nullable = false)
    private Boolean screenshotOnFailure = true;

    @Column(name = "screenshot_before_step", nullable = false)
    private Boolean screenshotBeforeStep = false;

    @Column(name = "screenshot_after_step", nullable = false)
    private Boolean screenshotAfterStep = false;

    @Column(name = "full_page_screenshot", nullable = false)
    private Boolean fullPageScreenshot = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "trace_mode", length = 32, nullable = false)
    private TraceRecordingMode traceMode = TraceRecordingMode.ON_FAILURE;

    @Column(name = "record_video", nullable = false)
    private Boolean recordVideo = false;

    @Column(name = "capture_console_logs", nullable = false)
    private Boolean captureConsoleLogs = false;

    @Column(name = "triggered_by", length = 64, nullable = false)
    private String triggeredBy = "MANUAL";

    @Column(name = "cancellation_requested_at")
    private Instant cancellationRequestedAt;

    @Column(name = "cancelled_by_user_id")
    private java.util.UUID cancelledByUserId;

    @Column(name = "cancellation_reason", length = 255)
    private String cancellationReason;

    @Column(name = "cleanup_status", length = 32, nullable = false)
    private String cleanupStatus = "NOT_APPLICABLE";

    @Column(name = "dataset_path", length = 1024)
    private String datasetPath;

    @Column(name = "dataset_sha256", length = 64)
    private String datasetSha256;

    @Column(name = "schedule_id", length = 64)
    private String scheduleId;

    @Column(name = "trigger_idempotency_key", length = 128, unique = true)
    private String triggerIdempotencyKey;

    @Column(name = "claimed_by_worker", length = 128)
    private String claimedByWorker;

    @Column(name = "claim_expires_at")
    private Instant claimExpiresAt;

    @Column(name = "claim_generation", nullable = false)
    private long claimGeneration = 1L;

    @Column(name = "last_heartbeat_at")
    private Instant lastHeartbeatAt;

    @OneToMany(mappedBy = "suiteExecution", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("runOrder ASC")
    private List<SuiteTestCaseExecutionEntity> testCaseResults = new ArrayList<>();

    public SuiteExecutionEntity() {
    }

    public static SuiteExecutionEntity fromModel(SuiteExecutionResult model, ProjectEntity project) {
        if (model == null) return null;
        SuiteExecutionEntity entity = new SuiteExecutionEntity();
        entity.setId(model.getSuiteExecutionId());
        entity.setProject(project);
        entity.setCancellationRequestedAt(model.getCancellationRequestedAt());
        entity.setCancellationReason(model.getCancellationReason());
        entity.setCleanupStatus(model.getCleanupStatus() != null ? model.getCleanupStatus() : "NOT_APPLICABLE");
        entity.setSuiteId(model.getSuiteId());
        entity.setSuiteName(model.getSuiteName());
        entity.setStatus(model.getStatus());
        entity.setFailurePolicy(model.getFailurePolicy());
        entity.setBrowserMode(model.getBrowserMode());
        entity.setParallelWorkers(model.getParallelWorkers());
        entity.setGitCommitSha(model.getGitCommitSha());
        entity.setStartTime(model.getStartTime() != null ? model.getStartTime() : Instant.now());
        entity.setEndTime(model.getEndTime());
        entity.setDurationMs(model.getDurationMs());
        entity.setTotalTestCases(model.getTotalTestCases());
        entity.setPassedCount(model.getPassedCount());
        entity.setFailedCount(model.getFailedCount());
        entity.setNotRunCount(model.getNotRunCount());
        entity.setCurrentTestCaseIndex(model.getCurrentTestCaseIndex());
        entity.setCurrentTestCaseName(model.getCurrentTestCaseName());
        entity.setCurrentTestCaseId(model.getCurrentTestCaseId());
        entity.setStopReason(model.getStopReason());
        entity.setFailureSummary(model.getFailureSummary());
        entity.setScreenshotOnFailure(model.getScreenshotOnFailure());
        entity.setScreenshotBeforeStep(model.getScreenshotBeforeStep());
        entity.setScreenshotAfterStep(model.getScreenshotAfterStep());
        entity.setFullPageScreenshot(model.getFullPageScreenshot());
        entity.setTraceMode(model.getTraceMode());
        entity.setRecordVideo(Boolean.TRUE.equals(model.getRecordVideo()));
        entity.setCaptureConsoleLogs(Boolean.TRUE.equals(model.getCaptureConsoleLogs()));
        entity.setDatasetPath(model.getDatasetPath());
        entity.setDatasetSha256(model.getDatasetSha256());
        entity.setScheduleId(model.getScheduleId());
        entity.setTriggerIdempotencyKey(model.getTriggerIdempotencyKey());
        entity.setClaimedByWorker(model.getClaimedByWorker());
        entity.setClaimExpiresAt(model.getClaimExpiresAt());
        if (model.getClaimGeneration() > 0) {
            entity.setClaimGeneration(model.getClaimGeneration());
        }
        entity.setLastHeartbeatAt(model.getLastHeartbeatAt());
        return entity;
    }

    public void updateFromModel(SuiteExecutionResult model) {
        if (model == null) return;
        this.suiteId = model.getSuiteId();
        this.suiteName = model.getSuiteName();
        this.status = model.getStatus();
        this.failurePolicy = model.getFailurePolicy();
        this.browserMode = model.getBrowserMode();
        this.parallelWorkers = model.getParallelWorkers();
        this.gitCommitSha = model.getGitCommitSha();
        if (model.getStartTime() != null) {
            this.startTime = model.getStartTime();
        }
        this.endTime = model.getEndTime();
        this.durationMs = model.getDurationMs();
        this.totalTestCases = model.getTotalTestCases();
        this.passedCount = model.getPassedCount();
        this.failedCount = model.getFailedCount();
        this.notRunCount = model.getNotRunCount();
        this.currentTestCaseIndex = model.getCurrentTestCaseIndex();
        this.currentTestCaseName = model.getCurrentTestCaseName();
        this.currentTestCaseId = model.getCurrentTestCaseId();
        this.stopReason = model.getStopReason();
        this.failureSummary = model.getFailureSummary();
        this.screenshotOnFailure = model.getScreenshotOnFailure();
        this.screenshotBeforeStep = model.getScreenshotBeforeStep();
        this.cancellationRequestedAt = model.getCancellationRequestedAt();
        this.cancellationReason = model.getCancellationReason();
        if (model.getCleanupStatus() != null) {
            this.cleanupStatus = model.getCleanupStatus();
        }
        this.screenshotAfterStep = model.getScreenshotAfterStep();
        this.fullPageScreenshot = model.getFullPageScreenshot();
        this.traceMode = model.getTraceMode();
        this.recordVideo = Boolean.TRUE.equals(model.getRecordVideo());
        this.captureConsoleLogs = Boolean.TRUE.equals(model.getCaptureConsoleLogs());
        if (model.getDatasetPath() != null) {
            this.datasetPath = model.getDatasetPath();
        }
        if (model.getDatasetSha256() != null) {
            this.datasetSha256 = model.getDatasetSha256();
        }
        if (model.getScheduleId() != null) {
            this.scheduleId = model.getScheduleId();
        }
        if (model.getTriggerIdempotencyKey() != null) {
            this.triggerIdempotencyKey = model.getTriggerIdempotencyKey();
        }
        if (model.getClaimedByWorker() != null) {
            this.claimedByWorker = model.getClaimedByWorker();
        }
        if (model.getClaimExpiresAt() != null) {
            this.claimExpiresAt = model.getClaimExpiresAt();
        }
        if (model.getClaimGeneration() > 0) {
            this.claimGeneration = model.getClaimGeneration();
        }
        if (model.getLastHeartbeatAt() != null) {
            this.lastHeartbeatAt = model.getLastHeartbeatAt();
        }
    }

    public SuiteExecutionResult toModel() {
        SuiteExecutionResult model = new SuiteExecutionResult();
        model.setSuiteExecutionId(this.id);
        model.setProjectId(this.project != null ? this.project.getId() : null);
        model.setSuiteId(this.suiteId);
        model.setSuiteName(this.suiteName);
        model.setStatus(this.status);
        model.setFailurePolicy(this.failurePolicy);
        model.setBrowserMode(this.browserMode);
        model.setParallelWorkers(this.parallelWorkers);
        model.setGitCommitSha(this.gitCommitSha);
        model.setStartTime(this.startTime);
        model.setEndTime(this.endTime);
        model.setDurationMs(this.durationMs);
        model.setTotalTestCases(this.totalTestCases);
        model.setPassedCount(this.passedCount);
        model.setFailedCount(this.failedCount);
        model.setNotRunCount(this.notRunCount);
        model.setCurrentTestCaseIndex(this.currentTestCaseIndex);
        model.setCurrentTestCaseName(this.currentTestCaseName);
        model.setCurrentTestCaseId(this.currentTestCaseId);
        model.setStopReason(this.stopReason);
        model.setFailureSummary(this.failureSummary);
        model.setScreenshotOnFailure(this.screenshotOnFailure);
        model.setDatasetPath(this.datasetPath);
        model.setDatasetSha256(this.datasetSha256);
        model.setScreenshotBeforeStep(this.screenshotBeforeStep);
        model.setScreenshotAfterStep(this.screenshotAfterStep);
        model.setFullPageScreenshot(this.fullPageScreenshot);
        model.setTraceMode(this.traceMode);
        model.setRecordVideo(this.recordVideo != null ? this.recordVideo : false);
        model.setCaptureConsoleLogs(this.captureConsoleLogs != null ? this.captureConsoleLogs : false);
        model.setCancellationRequestedAt(this.cancellationRequestedAt);
        model.setCancellationReason(this.cancellationReason);
        model.setCleanupStatus(this.cleanupStatus);
        model.setScheduleId(this.scheduleId);
        model.setTriggerIdempotencyKey(this.triggerIdempotencyKey);
        model.setClaimedByWorker(this.claimedByWorker);
        model.setClaimExpiresAt(this.claimExpiresAt);
        model.setClaimGeneration(this.claimGeneration);
        model.setLastHeartbeatAt(this.lastHeartbeatAt);

        if (this.testCaseResults != null) {
            List<TestCaseExecutionSummary> cases = new ArrayList<>();
            for (SuiteTestCaseExecutionEntity caseEntity : this.testCaseResults) {
                cases.add(caseEntity.toModel());
            }
            model.setTestCaseResults(cases);
        }

        return model;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public ProjectEntity getProject() {
        return project;
    }

    public void setProject(ProjectEntity project) {
        this.project = project;
    }

    public String getSuiteId() {
        return suiteId;
    }

    public void setSuiteId(String suiteId) {
        this.suiteId = suiteId;
    }

    public String getSuiteName() {
        return suiteName;
    }

    public void setSuiteName(String suiteName) {
        this.suiteName = suiteName;
    }

    public SuiteExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(SuiteExecutionStatus status) {
        this.status = status;
    }

    public FailurePolicy getFailurePolicy() {
        return failurePolicy;
    }

    public void setFailurePolicy(FailurePolicy failurePolicy) {
        this.failurePolicy = failurePolicy;
    }

    public SuiteBrowserMode getBrowserMode() {
        return browserMode;
    }

    public void setBrowserMode(SuiteBrowserMode browserMode) {
        this.browserMode = browserMode;
    }

    public int getParallelWorkers() {
        return parallelWorkers >= 1 ? parallelWorkers : 1;
    }

    public void setParallelWorkers(int parallelWorkers) {
        this.parallelWorkers = parallelWorkers >= 1 ? parallelWorkers : 1;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public void setStartTime(Instant startTime) {
        this.startTime = startTime;
    }

    public Instant getEndTime() {
        return endTime;
    }

    public void setEndTime(Instant endTime) {
        this.endTime = endTime;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public int getTotalTestCases() {
        return totalTestCases;
    }

    public void setTotalTestCases(int totalTestCases) {
        this.totalTestCases = totalTestCases;
    }

    public int getPassedCount() {
        return passedCount;
    }

    public void setPassedCount(int passedCount) {
        this.passedCount = passedCount;
    }

    public int getFailedCount() {
        return failedCount;
    }

    public void setFailedCount(int failedCount) {
        this.failedCount = failedCount;
    }

    public int getNotRunCount() {
        return notRunCount;
    }

    public void setNotRunCount(int notRunCount) {
        this.notRunCount = notRunCount;
    }

    public int getCurrentTestCaseIndex() {
        return currentTestCaseIndex;
    }

    public void setCurrentTestCaseIndex(int currentTestCaseIndex) {
        this.currentTestCaseIndex = currentTestCaseIndex;
    }

    public String getCurrentTestCaseName() {
        return currentTestCaseName;
    }

    public void setCurrentTestCaseName(String currentTestCaseName) {
        this.currentTestCaseName = currentTestCaseName;
    }

    public String getCurrentTestCaseId() {
        return currentTestCaseId;
    }

    public void setCurrentTestCaseId(String currentTestCaseId) {
        this.currentTestCaseId = currentTestCaseId;
    }

    public String getStopReason() {
        return stopReason;
    }

    public void setStopReason(String stopReason) {
        this.stopReason = stopReason;
    }

    public String getFailureSummary() {
        return failureSummary;
    }

    public void setFailureSummary(String failureSummary) {
        this.failureSummary = failureSummary;
    }

    public Boolean getScreenshotOnFailure() {
        return screenshotOnFailure;
    }

    public void setScreenshotOnFailure(Boolean screenshotOnFailure) {
        this.screenshotOnFailure = screenshotOnFailure;
    }

    public Boolean getScreenshotBeforeStep() {
        return screenshotBeforeStep;
    }

    public void setScreenshotBeforeStep(Boolean screenshotBeforeStep) {
        this.screenshotBeforeStep = screenshotBeforeStep;
    }

    public Boolean getScreenshotAfterStep() {
        return screenshotAfterStep;
    }

    public void setScreenshotAfterStep(Boolean screenshotAfterStep) {
        this.screenshotAfterStep = screenshotAfterStep;
    }

    public Boolean getFullPageScreenshot() {
        return fullPageScreenshot;
    }

    public void setFullPageScreenshot(Boolean fullPageScreenshot) {
        this.fullPageScreenshot = fullPageScreenshot;
    }

    public TraceRecordingMode getTraceMode() {
        return traceMode;
    }

    public void setTraceMode(TraceRecordingMode traceMode) {
        this.traceMode = traceMode;
    }

    public String getTriggeredBy() {
        return triggeredBy;
    }

    public void setTriggeredBy(String triggeredBy) {
        this.triggeredBy = triggeredBy;
    }

    public List<SuiteTestCaseExecutionEntity> getTestCaseResults() {
        return testCaseResults;
    }

    public void setTestCaseResults(List<SuiteTestCaseExecutionEntity> testCaseResults) {
        this.testCaseResults = testCaseResults;
    }

    public String getGitCommitSha() {
        return gitCommitSha;
    }

    public void setGitCommitSha(String gitCommitSha) {
        this.gitCommitSha = gitCommitSha;
    }

    public Instant getCancellationRequestedAt() {
        return cancellationRequestedAt;
    }

    public void setCancellationRequestedAt(Instant cancellationRequestedAt) {
        this.cancellationRequestedAt = cancellationRequestedAt;
    }

    public java.util.UUID getCancelledByUserId() {
        return cancelledByUserId;
    }

    public void setCancelledByUserId(java.util.UUID cancelledByUserId) {
        this.cancelledByUserId = cancelledByUserId;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public String getCleanupStatus() {
        return cleanupStatus;
    }

    public void setCleanupStatus(String cleanupStatus) {
        this.cleanupStatus = cleanupStatus != null ? cleanupStatus : "NOT_APPLICABLE";
    }

    public String getDatasetPath() {
        return datasetPath;
    }

    public void setDatasetPath(String datasetPath) {
        this.datasetPath = datasetPath;
    }

    public String getDatasetSha256() {
        return datasetSha256;
    }

    public void setDatasetSha256(String datasetSha256) {
        this.datasetSha256 = datasetSha256;
    }

    public String getScheduleId() {
        return scheduleId;
    }

    public void setScheduleId(String scheduleId) {
        this.scheduleId = scheduleId;
    }

    public String getTriggerIdempotencyKey() {
        return triggerIdempotencyKey;
    }

    public void setTriggerIdempotencyKey(String triggerIdempotencyKey) {
        this.triggerIdempotencyKey = triggerIdempotencyKey;
    }

    public String getClaimedByWorker() {
        return claimedByWorker;
    }

    public void setClaimedByWorker(String claimedByWorker) {
        this.claimedByWorker = claimedByWorker;
    }

    public Instant getClaimExpiresAt() {
        return claimExpiresAt;
    }

    public void setClaimExpiresAt(Instant claimExpiresAt) {
        this.claimExpiresAt = claimExpiresAt;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(Instant lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public Boolean getRecordVideo() {
        return recordVideo;
    }

    public void setRecordVideo(Boolean recordVideo) {
        this.recordVideo = recordVideo;
    }

    public Boolean getCaptureConsoleLogs() {
        return captureConsoleLogs;
    }

    public void setCaptureConsoleLogs(Boolean captureConsoleLogs) {
        this.captureConsoleLogs = captureConsoleLogs;
    }

    @PrePersist
    @PreUpdate
    private void ensureCaptureDefaults() {
        if (this.screenshotOnFailure == null) this.screenshotOnFailure = Boolean.TRUE;
        if (this.screenshotBeforeStep == null) this.screenshotBeforeStep = Boolean.FALSE;
        if (this.screenshotAfterStep == null) this.screenshotAfterStep = Boolean.FALSE;
        if (this.fullPageScreenshot == null) this.fullPageScreenshot = Boolean.FALSE;
        if (this.traceMode == null) this.traceMode = TraceRecordingMode.ON_FAILURE;
        if (this.recordVideo == null) this.recordVideo = Boolean.FALSE;
        if (this.captureConsoleLogs == null) this.captureConsoleLogs = Boolean.FALSE;
        if (this.triggeredBy == null) this.triggeredBy = "MANUAL";
        if (this.cleanupStatus == null) this.cleanupStatus = "NOT_APPLICABLE";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SuiteExecutionEntity that = (SuiteExecutionEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
