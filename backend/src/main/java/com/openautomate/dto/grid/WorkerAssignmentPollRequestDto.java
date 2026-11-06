package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Request body for worker assignment polling (long-polling or immediate claim).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkerAssignmentPollRequestDto {

    private String workerId;

    @NotBlank(message = "workerIncarnationId is required")
    private String workerIncarnationId;

    private int availableCapacity = 1;

    private List<String> supportedEngines;
    private List<String> supportedChannels;
    private Map<String, String> labels;

    private int timeoutSeconds = 20;

    public WorkerAssignmentPollRequestDto() {
    }

    public WorkerAssignmentPollRequestDto(String workerIncarnationId, int availableCapacity, List<String> supportedEngines, int timeoutSeconds) {
        this.workerIncarnationId = workerIncarnationId;
        this.availableCapacity = availableCapacity;
        this.supportedEngines = supportedEngines;
        this.timeoutSeconds = timeoutSeconds;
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

    public List<String> getSupportedChannels() {
        return supportedChannels != null ? supportedChannels : Collections.emptyList();
    }

    public void setSupportedChannels(List<String> supportedChannels) {
        this.supportedChannels = supportedChannels;
    }

    public Map<String, String> getLabels() {
        return labels;
    }

    public void setLabels(Map<String, String> labels) {
        this.labels = labels;
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }
}
