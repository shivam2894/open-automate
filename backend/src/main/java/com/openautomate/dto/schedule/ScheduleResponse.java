package com.openautomate.dto.schedule;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.schedule.MisfirePolicy;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.repository.entity.SuiteScheduleEntity;

import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class ScheduleResponse {

    private String id;
    private String projectId;
    private String suiteId;
    private String name;
    private String description;
    private String cronExpression;
    private String timeZone;
    private boolean enabled;
    private int parallelWorkers;
    private boolean headless;
    private SuiteBrowserMode browserMode;
    private FailurePolicy failurePolicy;
    private String gitRevision;
    private MisfirePolicy misfirePolicy;
    private UUID createdByUserId;
    private UUID serviceAccountId;
    private Instant createdAt;
    private Instant updatedAt;
    private Instant lastRunAt;
    private String lastRunStatus;
    private Instant nextRunAt;

    public ScheduleResponse() {
    }

    public static ScheduleResponse fromEntity(SuiteScheduleEntity entity) {
        if (entity == null) return null;
        ScheduleResponse response = new ScheduleResponse();
        response.setId(entity.getId());
        response.setProjectId(entity.getProject() != null ? entity.getProject().getId() : null);
        response.setSuiteId(entity.getSuiteId());
        response.setName(entity.getName());
        response.setDescription(entity.getDescription());
        response.setCronExpression(entity.getCronExpression());
        response.setTimeZone(entity.getTimeZone());
        response.setEnabled(entity.isEnabled());
        response.setParallelWorkers(entity.getParallelWorkers());
        response.setHeadless(entity.isHeadless());
        response.setBrowserMode(entity.getBrowserMode());
        response.setFailurePolicy(entity.getFailurePolicy());
        response.setGitRevision(entity.getGitRevision());
        response.setMisfirePolicy(entity.getMisfirePolicy());
        response.setCreatedByUserId(entity.getCreatedByUserId());
        response.setServiceAccountId(entity.getServiceAccountId());
        response.setCreatedAt(entity.getCreatedAt());
        response.setUpdatedAt(entity.getUpdatedAt());
        response.setLastRunAt(entity.getLastRunAt());
        response.setLastRunStatus(entity.getLastRunStatus());
        response.setNextRunAt(entity.getNextRunAt());
        return response;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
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

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getParallelWorkers() {
        return parallelWorkers;
    }

    public void setParallelWorkers(int parallelWorkers) {
        this.parallelWorkers = parallelWorkers;
    }

    public boolean isHeadless() {
        return headless;
    }

    public void setHeadless(boolean headless) {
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

    public UUID getCreatedByUserId() {
        return createdByUserId;
    }

    public void setCreatedByUserId(UUID createdByUserId) {
        this.createdByUserId = createdByUserId;
    }

    public UUID getServiceAccountId() {
        return serviceAccountId;
    }

    public void setServiceAccountId(UUID serviceAccountId) {
        this.serviceAccountId = serviceAccountId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Instant getLastRunAt() {
        return lastRunAt;
    }

    public void setLastRunAt(Instant lastRunAt) {
        this.lastRunAt = lastRunAt;
    }

    public String getLastRunStatus() {
        return lastRunStatus;
    }

    public void setLastRunStatus(String lastRunStatus) {
        this.lastRunStatus = lastRunStatus;
    }

    public Instant getNextRunAt() {
        return nextRunAt;
    }

    public void setNextRunAt(Instant nextRunAt) {
        this.nextRunAt = nextRunAt;
    }
}
