package com.openautomate.dto.schedule;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.schedule.MisfirePolicy;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class UpdateScheduleRequest {

    @Size(max = 64, message = "suiteId cannot exceed 64 characters")
    private String suiteId;

    @Size(max = 255, message = "Schedule name cannot exceed 255 characters")
    private String name;

    private String description;

    @Size(max = 64, message = "cronExpression cannot exceed 64 characters")
    private String cronExpression;

    @Size(max = 64, message = "timeZone cannot exceed 64 characters")
    private String timeZone;

    private Boolean enabled;

    @Min(value = 1, message = "parallelWorkers must be at least 1")
    @Max(value = 8, message = "parallelWorkers cannot exceed 8")
    private Integer parallelWorkers;

    private Boolean headless;

    private SuiteBrowserMode browserMode;

    private FailurePolicy failurePolicy;

    @Size(max = 64, message = "gitRevision cannot exceed 64 characters")
    private String gitRevision;

    private MisfirePolicy misfirePolicy;

    public UpdateScheduleRequest() {
    }

    public String getSuiteId() {
        return suiteId;
    }

    public void setSuiteId(String suiteId) {
        this.suiteId = suiteId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCronExpression() {
        return cronExpression;
    }

    public void setCronExpression(String cronExpression) {
        this.cronExpression = cronExpression;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public void setTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public Integer getParallelWorkers() {
        return parallelWorkers;
    }

    public void setParallelWorkers(Integer parallelWorkers) {
        this.parallelWorkers = parallelWorkers;
    }

    public Boolean getHeadless() {
        return headless;
    }

    public void setHeadless(Boolean headless) {
        this.headless = headless;
    }

    public SuiteBrowserMode getBrowserMode() {
        return browserMode;
    }

    public void setBrowserMode(SuiteBrowserMode browserMode) {
        this.browserMode = browserMode;
    }

    public FailurePolicy getFailurePolicy() {
        return failurePolicy;
    }

    public void setFailurePolicy(FailurePolicy failurePolicy) {
        this.failurePolicy = failurePolicy;
    }

    public String getGitRevision() {
        return gitRevision;
    }

    public void setGitRevision(String gitRevision) {
        this.gitRevision = gitRevision;
    }

    public MisfirePolicy getMisfirePolicy() {
        return misfirePolicy;
    }

    public void setMisfirePolicy(MisfirePolicy misfirePolicy) {
        this.misfirePolicy = misfirePolicy;
    }
}
