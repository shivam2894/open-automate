package com.openautomate.repository.entity;

import com.openautomate.model.execution.*;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Entity
@Table(name = "executions")
public class ExecutionEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private ProjectEntity project;

    @Column(name = "test_case_id", length = 64, nullable = false)
    private String testCaseId;

    @Column(name = "test_case_name", length = 255, nullable = false)
    private String testCaseName;

    @Column(name = "suite_execution_id", length = 64)
    private String suiteExecutionId;

    @Column(name = "git_commit_sha", length = 64)
    private String gitCommitSha;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private ExecutionStatus status;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "end_time")
    private Instant endTime;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "total_steps", nullable = false)
    private int totalSteps;

    @Column(name = "failed_step_index")
    private Integer failedStepIndex;

    @Column(name = "failed_invocation_id", length = 64)
    private String failedInvocationId;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "failure_category", length = 64)
    private String failureCategory;

    @Column(name = "failure_target_object_id", length = 64)
    private String failureTargetObjectId;

    @Column(name = "failure_target_object_name", length = 255)
    private String failureTargetObjectName;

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
    private boolean recordVideo = false;

    @Column(name = "capture_console_logs", nullable = false)
    private boolean captureConsoleLogs = false;

    @Column(name = "json_report_path", length = 255)
    private String jsonReportPath;

    @Column(name = "html_report_path", length = 255)
    private String htmlReportPath;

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

    @Column(name = "claimed_by_worker", length = 128)
    private String claimedByWorker;

    @Enumerated(EnumType.STRING)
    @Column(name = "execution_target", length = 32)
    private ExecutionTarget executionTarget;

    @Column(name = "target_worker_id", length = 64)
    private String targetWorkerId;

    @Column(name = "agent_display_name", length = 80)
    private String agentDisplayName;

    @Column(name = "agent_os", length = 64)
    private String agentOs;

    @Column(name = "agent_version", length = 64)
    private String agentVersion;

    @Column(name = "browser_version", length = 64)
    private String browserVersion;

    @Column(name = "worker_incarnation_id", length = 36)
    private String workerIncarnationId;

    @Column(name = "current_assignment_id", length = 64)
    private String currentAssignmentId;

    @Column(name = "claim_expires_at")
    private Instant claimExpiresAt;

    @Column(name = "claim_generation", nullable = false)
    private long claimGeneration = 1L;

    @Column(name = "last_heartbeat_at")
    private Instant lastHeartbeatAt;

    @Column(name = "data_iteration_index")
    private Integer dataIterationIndex;

    @Column(name = "total_iterations")
    private Integer totalIterations;

    @Column(name = "iteration_data_summary", columnDefinition = "TEXT")
    private String iterationDataSummary;

    @Column(name = "dataset_path", length = 1024)
    private String datasetPath;

    @Column(name = "dataset_sha256", length = 64)
    private String datasetSha256;

    @Column(name = "parent_execution_id", length = 64)
    private String parentExecutionId;

    @Column(name = "pause_instruction", columnDefinition = "TEXT")
    private String pauseInstruction;

    @Column(name = "pause_variable_name", length = 128)
    private String pauseVariableName;

    @Column(name = "pause_expires_at")
    private Instant pauseExpiresAt;

    @Column(name = "pause_step_index")
    private Integer pauseStepIndex;

    @Column(name = "resume_artifact_id", length = 64)
    private String resumeArtifactId;

    @Column(name = "resumed_at")
    private Instant resumedAt;

    @OneToMany(mappedBy = "execution", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("executionSeq ASC")
    private List<StepExecutionResultEntity> stepResults = new ArrayList<>();

    @OneToMany(mappedBy = "execution", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private Set<ExecutionArtifactEntity> artifacts = new LinkedHashSet<>();

    public ExecutionEntity() {
    }

    public String getFailedInvocationId() {
        return failedInvocationId;
    }

    public String getPauseInstruction() { return pauseInstruction; }
    public void setPauseInstruction(String pauseInstruction) { this.pauseInstruction = pauseInstruction; }
    public String getPauseVariableName() { return pauseVariableName; }
    public void setPauseVariableName(String pauseVariableName) { this.pauseVariableName = pauseVariableName; }
    public Instant getPauseExpiresAt() { return pauseExpiresAt; }
    public void setPauseExpiresAt(Instant pauseExpiresAt) { this.pauseExpiresAt = pauseExpiresAt; }
    public Integer getPauseStepIndex() { return pauseStepIndex; }
    public void setPauseStepIndex(Integer pauseStepIndex) { this.pauseStepIndex = pauseStepIndex; }
    public String getResumeArtifactId() { return resumeArtifactId; }
    public void setResumeArtifactId(String resumeArtifactId) { this.resumeArtifactId = resumeArtifactId; }
    public Instant getResumedAt() { return resumedAt; }
    public void setResumedAt(Instant resumedAt) { this.resumedAt = resumedAt; }

    public void setFailedInvocationId(String failedInvocationId) {
        this.failedInvocationId = failedInvocationId;
    }

    public static ExecutionEntity fromModel(ExecutionResult model, ProjectEntity project) {
        if (model == null)
            return null;
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(model.getExecutionId());
        entity.setProject(project);
        entity.setCancellationRequestedAt(model.getCancellationRequestedAt());
        entity.setCancellationReason(model.getCancellationReason());
        entity.setCleanupStatus(model.getCleanupStatus() != null ? model.getCleanupStatus() : "NOT_APPLICABLE");
        entity.setClaimedByWorker(model.getClaimedByWorker());
        entity.setClaimExpiresAt(model.getClaimExpiresAt());
        entity.setClaimGeneration(model.getClaimGeneration() > 0 ? model.getClaimGeneration() : 1L);
        entity.setLastHeartbeatAt(model.getLastHeartbeatAt());
        entity.setTestCaseId(model.getTestCaseId());
        entity.setTestCaseName(model.getTestCaseName());
        entity.setGitCommitSha(model.getGitCommitSha());
        entity.setStatus(model.getStatus());
        entity.setStartTime(model.getStartTime() != null ? model.getStartTime() : Instant.now());
        entity.setEndTime(model.getEndTime());
        entity.setDurationMs(model.getDurationMs());
        entity.setTotalSteps(model.getTotalSteps());
        entity.setFailedStepIndex(model.getFailedStepIndex());
        entity.setFailedInvocationId(model.getFailedInvocationId());
        entity.setErrorMessage(model.getErrorMessage());

        if (model.getFailureDetails() != null) {
            entity.setFailureCategory(model.getFailureDetails().getErrorCategory());
            entity.setFailureTargetObjectId(model.getFailureDetails().getTargetObjectId());
            entity.setFailureTargetObjectName(model.getFailureDetails().getTargetObjectName());
        }

        entity.setScreenshotOnFailure(model.getScreenshotOnFailure());
        entity.setScreenshotBeforeStep(model.getScreenshotBeforeStep());
        entity.setScreenshotAfterStep(model.getScreenshotAfterStep());
        entity.setFullPageScreenshot(model.getFullPageScreenshot());
        entity.setTraceMode(model.getTraceMode());
        entity.setRecordVideo(model.isRecordVideo() || (model.getVideoArtifacts() != null && !model.getVideoArtifacts().isEmpty()));
        entity.setCaptureConsoleLogs(model.isCaptureConsoleLogs());
        entity.setJsonReportPath(model.getJsonReportPath());
        entity.setHtmlReportPath(model.getHtmlReportPath());
        entity.setDataIterationIndex(model.getDataIterationIndex());
        entity.setTotalIterations(model.getTotalIterations());
        entity.setIterationDataSummary(model.getIterationDataSummary());
        entity.setDatasetPath(model.getDatasetPath());
        entity.setDatasetSha256(model.getDatasetSha256());
        entity.setParentExecutionId(model.getParentExecutionId());
        if (model.getSuiteExecutionId() != null) {
            entity.setSuiteExecutionId(model.getSuiteExecutionId());
        }
        entity.setExecutionTarget(model.getExecutionTarget());
        entity.setTargetWorkerId(model.getTargetWorkerId());
        entity.setAgentDisplayName(model.getAgentDisplayName());
        entity.setAgentOs(model.getAgentOs());
        entity.setAgentVersion(model.getAgentVersion());
        entity.setBrowserVersion(model.getBrowserVersion());

        return entity;
    }

    public void updateFromModel(ExecutionResult model) {
        if (model == null)
            return;
        this.testCaseId = model.getTestCaseId();
        this.testCaseName = model.getTestCaseName();
        this.gitCommitSha = model.getGitCommitSha();
        this.status = model.getStatus();
        if (model.getStartTime() != null) {
            this.startTime = model.getStartTime();
        }
        this.endTime = model.getEndTime();
        this.durationMs = model.getDurationMs();
        this.totalSteps = model.getTotalSteps();
        this.failedStepIndex = model.getFailedStepIndex();
        this.failedInvocationId = model.getFailedInvocationId();
        this.errorMessage = model.getErrorMessage();

        if (model.getFailureDetails() != null) {
            this.failureCategory = model.getFailureDetails().getErrorCategory();
            this.failureTargetObjectId = model.getFailureDetails().getTargetObjectId();
            this.failureTargetObjectName = model.getFailureDetails().getTargetObjectName();
        }

        this.screenshotOnFailure = model.getScreenshotOnFailure();
        this.screenshotBeforeStep = model.getScreenshotBeforeStep();
        this.screenshotAfterStep = model.getScreenshotAfterStep();
        this.fullPageScreenshot = model.getFullPageScreenshot();
        this.traceMode = model.getTraceMode();
        this.recordVideo = this.recordVideo || model.isRecordVideo() || (model.getVideoArtifacts() != null && !model.getVideoArtifacts().isEmpty());
        this.captureConsoleLogs = this.captureConsoleLogs || model.isCaptureConsoleLogs();
        this.jsonReportPath = model.getJsonReportPath();
        this.htmlReportPath = model.getHtmlReportPath();
        this.cancellationRequestedAt = model.getCancellationRequestedAt();
        this.cancellationReason = model.getCancellationReason();
        if (model.getCleanupStatus() != null) {
            this.cleanupStatus = model.getCleanupStatus();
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
        if (model.getDataIterationIndex() != null) {
            this.dataIterationIndex = model.getDataIterationIndex();
        }
        if (model.getTotalIterations() != null) {
            this.totalIterations = model.getTotalIterations();
        }
        if (model.getIterationDataSummary() != null) {
            this.iterationDataSummary = model.getIterationDataSummary();
        }
        if (model.getDatasetPath() != null) {
            this.datasetPath = model.getDatasetPath();
        }
        if (model.getDatasetSha256() != null) {
            this.datasetSha256 = model.getDatasetSha256();
        }
        if (model.getSuiteExecutionId() != null) {
            this.suiteExecutionId = model.getSuiteExecutionId();
        }
        if (model.getParentExecutionId() != null) {
            this.parentExecutionId = model.getParentExecutionId();
        }
        if (model.getExecutionTarget() != null) {
            this.executionTarget = model.getExecutionTarget();
        }
        if (model.getTargetWorkerId() != null) {
            this.targetWorkerId = model.getTargetWorkerId();
        }
        if (model.getAgentDisplayName() != null) {
            this.agentDisplayName = model.getAgentDisplayName();
        }
        if (model.getAgentOs() != null) {
            this.agentOs = model.getAgentOs();
        }
        if (model.getAgentVersion() != null) {
            this.agentVersion = model.getAgentVersion();
        }
        if (model.getBrowserVersion() != null) {
            this.browserVersion = model.getBrowserVersion();
        }
    }

    public ExecutionResult toModel() {
        ExecutionResult model = new ExecutionResult();
        model.setExecutionId(this.id);
        model.setProjectId(this.project != null ? this.project.getId() : null);
        model.setSuiteExecutionId(this.suiteExecutionId);
        model.setTestCaseId(this.testCaseId);
        model.setTestCaseName(this.testCaseName);
        model.setGitCommitSha(this.gitCommitSha);
        model.setStatus(this.status);
        model.setStartTime(this.startTime);
        model.setEndTime(this.endTime);
        model.setDurationMs(this.durationMs);
        model.setTotalSteps(this.totalSteps);
        model.setFailedStepIndex(this.failedStepIndex);
        model.setFailedInvocationId(this.failedInvocationId);
        model.setErrorMessage(this.errorMessage);
        model.setCancellationRequestedAt(this.cancellationRequestedAt);
        model.setCancellationReason(this.cancellationReason);
        model.setCleanupStatus(this.cleanupStatus);
        model.setClaimedByWorker(this.claimedByWorker);
        model.setClaimExpiresAt(this.claimExpiresAt);
        model.setClaimGeneration(this.claimGeneration);
        model.setLastHeartbeatAt(this.lastHeartbeatAt);
        model.setDataIterationIndex(this.dataIterationIndex);
        model.setTotalIterations(this.totalIterations);
        model.setIterationDataSummary(this.iterationDataSummary);
        model.setDatasetPath(this.datasetPath);
        model.setDatasetSha256(this.datasetSha256);
        model.setRecordVideo(
                this.recordVideo || (model.getVideoArtifacts() != null && !model.getVideoArtifacts().isEmpty()));
        model.setCaptureConsoleLogs(this.captureConsoleLogs);
        model.setParentExecutionId(this.parentExecutionId);
        model.setPauseInstruction(this.pauseInstruction);
        model.setPauseVariableName(this.pauseVariableName);
        model.setPauseExpiresAt(this.pauseExpiresAt);
        model.setPauseStepIndex(this.pauseStepIndex);
        model.setResumeArtifactId(this.resumeArtifactId);
        model.setResumedAt(this.resumedAt);

        model.setExecutionTarget(this.executionTarget);
        model.setTargetWorkerId(this.targetWorkerId);
        model.setAgentDisplayName(this.agentDisplayName);
        model.setAgentOs(this.agentOs);
        model.setAgentVersion(this.agentVersion);
        model.setBrowserVersion(this.browserVersion);

        if (this.executionTarget != null) {
            model.setDistributed(this.executionTarget == ExecutionTarget.DISTRIBUTED_GRID
                    || this.executionTarget == ExecutionTarget.PERSONAL_AGENT);
        } else if (this.claimedByWorker != null && !this.claimedByWorker.isBlank()
                && !this.claimedByWorker.startsWith("pool-")
                && !this.claimedByWorker.startsWith("main")
                && !this.claimedByWorker.startsWith("http-nio-")) {
            model.setDistributed(true);
        }

        if (this.failureCategory != null || this.failureTargetObjectId != null || this.errorMessage != null) {
            StepFailureDetails details = new StepFailureDetails();
            details.setErrorCategory(this.failureCategory);
            details.setMessage(this.errorMessage);
            details.setTargetObjectId(this.failureTargetObjectId);
            details.setTargetObjectName(this.failureTargetObjectName);
            model.setFailureDetails(details);
        }

        model.setScreenshotOnFailure(this.screenshotOnFailure);
        model.setScreenshotBeforeStep(this.screenshotBeforeStep);
        model.setScreenshotAfterStep(this.screenshotAfterStep);
        model.setFullPageScreenshot(this.fullPageScreenshot);
        model.setTraceMode(this.traceMode);
        model.setJsonReportPath(this.jsonReportPath);
        model.setHtmlReportPath(this.htmlReportPath);

        // Map step results - deduplicate by keeping highest claimGeneration and invocationRevision per (dataIterationIndex, executionSeq)
        try {
            if (this.stepResults != null && org.hibernate.Hibernate.isInitialized(this.stepResults)) {
                Map<String, StepExecutionResultEntity> latestStepsByKey = new LinkedHashMap<>();
                for (StepExecutionResultEntity stepEntity : this.stepResults) {
                    int iter = stepEntity.getDataIterationIndex();
                    int seq = stepEntity.getExecutionSeq() > 0 ? stepEntity.getExecutionSeq() : stepEntity.getStepIndex();
                    String key = iter + ":" + seq;
                    StepExecutionResultEntity existing = latestStepsByKey.get(key);
                    if (existing == null
                            || stepEntity.getClaimGeneration() > existing.getClaimGeneration()
                            || (stepEntity.getClaimGeneration() == existing.getClaimGeneration()
                                && stepEntity.getInvocationRevision() > existing.getInvocationRevision())) {
                        latestStepsByKey.put(key, stepEntity);
                    }
                }
                List<StepExecutionResult> steps = latestStepsByKey.values().stream()
                        .sorted(Comparator.comparingInt(s -> s.getExecutionSeq() > 0 ? s.getExecutionSeq() : s.getStepIndex()))
                        .map(StepExecutionResultEntity::toModel)
                        .collect(Collectors.toList());
                model.setStepResults(steps);
            }
        } catch (Exception ignored) {
            // Prevent LazyInitializationException if Hibernate session is closed
        }

        // Map artifacts
        boolean hasConsoleArtifact = false;
        try {
            if (this.artifacts != null && org.hibernate.Hibernate.isInitialized(this.artifacts)) {
                List<ScreenshotArtifact> screenshots = new ArrayList<>();
                for (ExecutionArtifactEntity artifactEntity : this.artifacts) {
                    String type = artifactEntity.getArtifactType();
                    if ("SCREENSHOT".equalsIgnoreCase(type)
                            || "STEP_FAILURE".equalsIgnoreCase(type)
                            || "STEP_SCREENSHOT".equalsIgnoreCase(type)
                            || "STEP_BEFORE".equalsIgnoreCase(type)
                            || "STEP_AFTER".equalsIgnoreCase(type)
                            || "FULL_PAGE".equalsIgnoreCase(type)) {
                        screenshots.add(artifactEntity.toScreenshotModel());
                    } else if ("TRACE".equalsIgnoreCase(type)) {
                        model.setTraceArtifact(artifactEntity.toTraceModel());
                    } else if ("VIDEO".equalsIgnoreCase(type)) {
                        model.getVideoArtifacts().add(artifactEntity.toVideoModel());
                    } else if ("CONSOLE_LOG".equalsIgnoreCase(type)) {
                        hasConsoleArtifact = true;
                    }
                }
                model.setScreenshots(screenshots);
            }
        } catch (Exception ignored) {
            // Prevent LazyInitializationException if Hibernate session is closed
        }

        // Reconcile video & console log flags with recorded settings and actual artifacts
        model.setRecordVideo(this.recordVideo || (model.getVideoArtifacts() != null && !model.getVideoArtifacts().isEmpty()));
        model.setCaptureConsoleLogs(this.captureConsoleLogs || hasConsoleArtifact);

        if (model.getTraceArtifact() == null) {
            if (this.totalIterations != null && this.totalIterations > 0 && this.dataIterationIndex == null) {
                // For data-driven parent executions, individual traces are attached to child
                // iterations
                model.setTraceArtifact(null);
            } else if (this.traceMode == TraceRecordingMode.OFF || this.traceMode == null) {
                model.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISABLED));
            } else if (this.traceMode == TraceRecordingMode.ON_FAILURE && this.status == ExecutionStatus.PASSED) {
                model.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISCARDED));
            } else if (this.status != null && this.status.isTerminal()) {
                TraceArtifact failedTrace = TraceArtifact.statusOnly(TraceCaptureStatus.FAILED);
                failedTrace.setErrorMessage("Trace artifact was not persisted or exceeded upload size");
                model.setTraceArtifact(failedTrace);
            } else {
                model.setTraceArtifact(null);
            }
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

    public String getTestCaseId() {
        return testCaseId;
    }

    public void setTestCaseId(String testCaseId) {
        this.testCaseId = testCaseId;
    }

    public String getTestCaseName() {
        return testCaseName;
    }

    public void setTestCaseName(String testCaseName) {
        this.testCaseName = testCaseName;
    }

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    public String getGitCommitSha() {
        return gitCommitSha;
    }

    public void setGitCommitSha(String gitCommitSha) {
        this.gitCommitSha = gitCommitSha;
    }

    public ExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(ExecutionStatus status) {
        this.status = status;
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

    public int getTotalSteps() {
        return totalSteps;
    }

    public void setTotalSteps(int totalSteps) {
        this.totalSteps = totalSteps;
    }

    public Integer getFailedStepIndex() {
        return failedStepIndex;
    }

    public void setFailedStepIndex(Integer failedStepIndex) {
        this.failedStepIndex = failedStepIndex;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getFailureCategory() {
        return failureCategory;
    }

    public void setFailureCategory(String failureCategory) {
        this.failureCategory = failureCategory;
    }

    public String getFailureTargetObjectId() {
        return failureTargetObjectId;
    }

    public void setFailureTargetObjectId(String failureTargetObjectId) {
        this.failureTargetObjectId = failureTargetObjectId;
    }

    public String getFailureTargetObjectName() {
        return failureTargetObjectName;
    }

    public void setFailureTargetObjectName(String failureTargetObjectName) {
        this.failureTargetObjectName = failureTargetObjectName;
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

    public String getJsonReportPath() {
        return jsonReportPath;
    }

    public void setJsonReportPath(String jsonReportPath) {
        this.jsonReportPath = jsonReportPath;
    }

    public String getHtmlReportPath() {
        return htmlReportPath;
    }

    public void setHtmlReportPath(String htmlReportPath) {
        this.htmlReportPath = htmlReportPath;
    }

    public String getTriggeredBy() {
        return triggeredBy;
    }

    public void setTriggeredBy(String triggeredBy) {
        this.triggeredBy = triggeredBy;
    }

    public List<StepExecutionResultEntity> getStepResults() {
        return stepResults;
    }

    public void setStepResults(List<StepExecutionResultEntity> stepResults) {
        this.stepResults = stepResults;
    }

    public Set<ExecutionArtifactEntity> getArtifacts() {
        return artifacts;
    }

    public void setArtifacts(Set<ExecutionArtifactEntity> artifacts) {
        this.artifacts = artifacts;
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

    public String getClaimedByWorker() {
        return claimedByWorker;
    }

    public void setClaimedByWorker(String claimedByWorker) {
        this.claimedByWorker = claimedByWorker;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public String getCurrentAssignmentId() {
        return currentAssignmentId;
    }

    public void setCurrentAssignmentId(String currentAssignmentId) {
        this.currentAssignmentId = currentAssignmentId;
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

    public Integer getDataIterationIndex() {
        return dataIterationIndex;
    }

    public void setDataIterationIndex(Integer dataIterationIndex) {
        this.dataIterationIndex = dataIterationIndex;
    }

    public Integer getTotalIterations() {
        return totalIterations;
    }

    public void setTotalIterations(Integer totalIterations) {
        this.totalIterations = totalIterations;
    }

    public String getIterationDataSummary() {
        return iterationDataSummary;
    }

    public void setIterationDataSummary(String iterationDataSummary) {
        this.iterationDataSummary = iterationDataSummary;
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

    public String getParentExecutionId() {
        return parentExecutionId;
    }

    public void setParentExecutionId(String parentExecutionId) {
        this.parentExecutionId = parentExecutionId;
    }

    public boolean isRecordVideo() {
        return recordVideo;
    }

    public void setRecordVideo(boolean recordVideo) {
        this.recordVideo = recordVideo;
    }

    public boolean isCaptureConsoleLogs() {
        return captureConsoleLogs;
    }

    public void setCaptureConsoleLogs(boolean captureConsoleLogs) {
        this.captureConsoleLogs = captureConsoleLogs;
    }

    @PrePersist
    private void onPrePersist() {
        ensureExecutionTargetForNewRow();
        ensureCaptureDefaults();
    }

    private void ensureExecutionTargetForNewRow() {
        if (this.executionTarget == null) {
            throw new IllegalStateException("executionTarget must be resolved before persisting a new ExecutionEntity");
        }
    }

    @PreUpdate
    private void ensureCaptureDefaults() {
        if (this.screenshotOnFailure == null)
            this.screenshotOnFailure = Boolean.TRUE;
        if (this.screenshotBeforeStep == null)
            this.screenshotBeforeStep = Boolean.FALSE;
        if (this.screenshotAfterStep == null)
            this.screenshotAfterStep = Boolean.FALSE;
        if (this.fullPageScreenshot == null)
            this.fullPageScreenshot = Boolean.FALSE;
        if (this.traceMode == null)
            this.traceMode = TraceRecordingMode.ON_FAILURE;
        if (this.triggeredBy == null)
            this.triggeredBy = "MANUAL";
    }

    public ExecutionTarget getExecutionTarget() { return executionTarget; }
    public void setExecutionTarget(ExecutionTarget executionTarget) { this.executionTarget = executionTarget; }
    public String getTargetWorkerId() { return targetWorkerId; }
    public void setTargetWorkerId(String targetWorkerId) { this.targetWorkerId = targetWorkerId; }
    public String getAgentDisplayName() { return agentDisplayName; }
    public void setAgentDisplayName(String agentDisplayName) { this.agentDisplayName = agentDisplayName; }
    public String getAgentOs() { return agentOs; }
    public void setAgentOs(String agentOs) { this.agentOs = agentOs; }
    public String getAgentVersion() { return agentVersion; }
    public void setAgentVersion(String agentVersion) { this.agentVersion = agentVersion; }
    public String getBrowserVersion() { return browserVersion; }
    public void setBrowserVersion(String browserVersion) { this.browserVersion = browserVersion; }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (o == null || getClass() != o.getClass())
            return false;
        ExecutionEntity that = (ExecutionEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
