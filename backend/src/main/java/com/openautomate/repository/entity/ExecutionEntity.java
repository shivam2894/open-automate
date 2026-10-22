package com.openautomate.repository.entity;

import com.openautomate.model.execution.*;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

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

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "failure_category", length = 64)
    private String failureCategory;

    @Column(name = "failure_target_object_id", length = 64)
    private String failureTargetObjectId;

    @Column(name = "failure_target_object_name", length = 255)
    private String failureTargetObjectName;

    @Column(name = "screenshot_on_failure")
    private Boolean screenshotOnFailure;

    @Column(name = "screenshot_before_step")
    private Boolean screenshotBeforeStep;

    @Column(name = "screenshot_after_step")
    private Boolean screenshotAfterStep;

    @Column(name = "full_page_screenshot")
    private Boolean fullPageScreenshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "trace_mode", length = 32)
    private TraceRecordingMode traceMode;

    @Column(name = "json_report_path", length = 255)
    private String jsonReportPath;

    @Column(name = "html_report_path", length = 255)
    private String htmlReportPath;

    @Column(name = "triggered_by", length = 64)
    private String triggeredBy;

    @OneToMany(mappedBy = "execution", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("stepIndex ASC")
    private List<StepExecutionResultEntity> stepResults = new ArrayList<>();

    @OneToMany(mappedBy = "execution", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private Set<ExecutionArtifactEntity> artifacts = new LinkedHashSet<>();

    public ExecutionEntity() {
    }

    public static ExecutionEntity fromModel(ExecutionResult model, ProjectEntity project) {
        if (model == null) return null;
        ExecutionEntity entity = new ExecutionEntity();
        entity.setId(model.getExecutionId());
        entity.setProject(project);
        entity.setTestCaseId(model.getTestCaseId());
        entity.setTestCaseName(model.getTestCaseName());
        entity.setGitCommitSha(model.getGitCommitSha());
        entity.setStatus(model.getStatus());
        entity.setStartTime(model.getStartTime() != null ? model.getStartTime() : Instant.now());
        entity.setEndTime(model.getEndTime());
        entity.setDurationMs(model.getDurationMs());
        entity.setTotalSteps(model.getTotalSteps());
        entity.setFailedStepIndex(model.getFailedStepIndex());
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
        entity.setJsonReportPath(model.getJsonReportPath());
        entity.setHtmlReportPath(model.getHtmlReportPath());

        return entity;
    }

    public void updateFromModel(ExecutionResult model) {
        if (model == null) return;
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
        this.jsonReportPath = model.getJsonReportPath();
        this.htmlReportPath = model.getHtmlReportPath();
    }

    public ExecutionResult toModel() {
        ExecutionResult model = new ExecutionResult();
        model.setExecutionId(this.id);
        model.setProjectId(this.project != null ? this.project.getId() : null);
        model.setTestCaseId(this.testCaseId);
        model.setTestCaseName(this.testCaseName);
        model.setGitCommitSha(this.gitCommitSha);
        model.setStatus(this.status);
        model.setStartTime(this.startTime);
        model.setEndTime(this.endTime);
        model.setDurationMs(this.durationMs);
        model.setTotalSteps(this.totalSteps);
        model.setFailedStepIndex(this.failedStepIndex);
        model.setErrorMessage(this.errorMessage);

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

        // Map step results
        if (this.stepResults != null) {
            Set<String> seenIds = new HashSet<>();
            List<StepExecutionResult> steps = new ArrayList<>();
            for (StepExecutionResultEntity stepEntity : this.stepResults) {
                if (stepEntity.getId() == null || seenIds.add(stepEntity.getId())) {
                    steps.add(stepEntity.toModel());
                }
            }
            model.setStepResults(steps);
        }

        // Map artifacts
        if (this.artifacts != null) {
            List<ScreenshotArtifact> screenshots = new ArrayList<>();
            for (ExecutionArtifactEntity artifactEntity : this.artifacts) {
                if ("SCREENSHOT".equalsIgnoreCase(artifactEntity.getArtifactType())) {
                    screenshots.add(artifactEntity.toScreenshotModel());
                } else if ("TRACE".equalsIgnoreCase(artifactEntity.getArtifactType())) {
                    model.setTraceArtifact(artifactEntity.toTraceModel());
                }
            }
            model.setScreenshots(screenshots);
        }

        if (model.getTraceArtifact() == null) {
            if (this.traceMode == TraceRecordingMode.OFF || this.traceMode == null) {
                model.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISABLED));
            } else if (this.traceMode == TraceRecordingMode.ON_FAILURE && this.status == ExecutionStatus.PASSED) {
                model.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISCARDED));
            } else {
                model.setTraceArtifact(TraceArtifact.statusOnly(TraceCaptureStatus.DISABLED));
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

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ExecutionEntity that = (ExecutionEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
