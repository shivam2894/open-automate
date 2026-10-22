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

    @Column(name = "triggered_by", length = 64)
    private String triggeredBy;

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
        entity.setSuiteId(model.getSuiteId());
        entity.setSuiteName(model.getSuiteName());
        entity.setStatus(model.getStatus());
        entity.setFailurePolicy(model.getFailurePolicy());
        entity.setBrowserMode(model.getBrowserMode());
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
        entity.setTraceMode(model.getTraceMode());
        return entity;
    }

    public void updateFromModel(SuiteExecutionResult model) {
        if (model == null) return;
        this.suiteId = model.getSuiteId();
        this.suiteName = model.getSuiteName();
        this.status = model.getStatus();
        this.failurePolicy = model.getFailurePolicy();
        this.browserMode = model.getBrowserMode();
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
        this.screenshotAfterStep = model.getScreenshotAfterStep();
        this.fullPageScreenshot = model.getFullPageScreenshot();
        this.traceMode = model.getTraceMode();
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
        model.setScreenshotBeforeStep(this.screenshotBeforeStep);
        model.setScreenshotAfterStep(this.screenshotAfterStep);
        model.setFullPageScreenshot(this.fullPageScreenshot);
        model.setTraceMode(this.traceMode);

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
