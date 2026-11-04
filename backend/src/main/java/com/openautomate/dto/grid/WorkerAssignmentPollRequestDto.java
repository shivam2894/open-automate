package com.openautomate.dto.grid;

import jakarta.validation.constraints.NotBlank;

import java.util.Collections;
import java.util.List;

/**
 * Request body for worker assignment polling (long-polling or immediate claim).
 */
public class WorkerAssignmentPollRequestDto {

    @NotBlank(message = "workerIncarnationId is required")
    private String workerIncarnationId;

    private int availableCapacity = 1;

    private List<String> supportedEngines;

    private int timeoutSeconds = 20;

    public WorkerAssignmentPollRequestDto() {
    }

    public WorkerAssignmentPollRequestDto(String workerIncarnationId, int availableCapacity, List<String> supportedEngines, int timeoutSeconds) {
        this.workerIncarnationId = workerIncarnationId;
        this.availableCapacity = availableCapacity;
        this.supportedEngines = supportedEngines;
        this.timeoutSeconds = timeoutSeconds;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public int getAvailableCapacity() {
        return availableCapacity;
    }

    public void setAvailableCapacity(int availableCapacity) {
        this.availableCapacity = availableCapacity;
    }

    public List<String> getSupportedEngines() {
        return supportedEngines != null ? supportedEngines : Collections.emptyList();
    }

    public void setSupportedEngines(List<String> supportedEngines) {
        this.supportedEngines = supportedEngines;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }
}

