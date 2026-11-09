package com.openautomate.dto.execution;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Ephemeral execution progress snapshot stored in Redis State (24h TTL)
 * and returned by fast-path control plane endpoints.
 */
public class ExecutionProgressSnapshotDto {

    @JsonProperty("execution_id")
    private String executionId;

    @JsonProperty("project_id")
    private String projectId;

    @JsonProperty("status")
    private String status;

    @JsonProperty("current_step_index")
    private int currentStepIndex;

    @JsonProperty("total_steps")
    private int totalSteps;

    @JsonProperty("last_step_name")
    private String lastStepName;

    @JsonProperty("last_step_status")
    private String lastStepStatus;

    @JsonProperty("last_step_duration_ms")
    private long lastStepDurationMs;

    @JsonProperty("start_time")
    private long startTime;

    @JsonProperty("updated_at")
    private long updatedAt;

    @JsonProperty("sequence_watermark")
    private long sequenceWatermark;

    public ExecutionProgressSnapshotDto() {
    }

    public ExecutionProgressSnapshotDto(String executionId, String projectId, String status,
                                      int currentStepIndex, int totalSteps, String lastStepName,
                                      String lastStepStatus, long lastStepDurationMs,
                                      long startTime, long updatedAt, long sequenceWatermark) {
        this.executionId = executionId;
        this.projectId = projectId;
        this.status = status;
        this.currentStepIndex = currentStepIndex;
        this.totalSteps = totalSteps;
        this.lastStepName = lastStepName;
        this.lastStepStatus = lastStepStatus;
        this.lastStepDurationMs = lastStepDurationMs;
        this.startTime = startTime;
        this.updatedAt = updatedAt;
        this.sequenceWatermark = sequenceWatermark;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getCurrentStepIndex() {
        return currentStepIndex;
    }

    public void setCurrentStepIndex(int currentStepIndex) {
        this.currentStepIndex = currentStepIndex;
    }

    public int getTotalSteps() {
        return totalSteps;
    }

    public void setTotalSteps(int totalSteps) {
        this.totalSteps = totalSteps;
    }

    public String getLastStepName() {
        return lastStepName;
    }

    public void setLastStepName(String lastStepName) {
        this.lastStepName = lastStepName;
    }

    public String getLastStepStatus() {
        return lastStepStatus;
    }

    public void setLastStepStatus(String lastStepStatus) {
        this.lastStepStatus = lastStepStatus;
    }

    public long getLastStepDurationMs() {
        return lastStepDurationMs;
    }

    public void setLastStepDurationMs(long lastStepDurationMs) {
        this.lastStepDurationMs = lastStepDurationMs;
    }

    public long getStartTime() {
        return startTime;
    }

    public void setStartTime(long startTime) {
        this.startTime = startTime;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public long getSequenceWatermark() {
        return sequenceWatermark;
    }

    public void setSequenceWatermark(long sequenceWatermark) {
        this.sequenceWatermark = sequenceWatermark;
    }
}
