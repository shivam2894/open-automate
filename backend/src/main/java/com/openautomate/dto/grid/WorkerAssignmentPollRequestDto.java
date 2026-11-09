package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonSetter;
import tools.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
    private List<String> labels = new ArrayList<>();

    private int timeoutSeconds = 20;

    @com.fasterxml.jackson.annotation.JsonCreator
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

    @JsonProperty("supportedEngines")
    public List<String> getSupportedEngines() {
        return supportedEngines != null ? supportedEngines : Collections.emptyList();
    }

    @JsonProperty("supportedEngines")
    public void setSupportedEngines(List<String> supportedEngines) {
        this.supportedEngines = supportedEngines;
    }

    @JsonProperty("supportedBrowsers")
    public void setSupportedBrowsers(List<String> supportedBrowsers) {
        if (this.supportedEngines == null || this.supportedEngines.isEmpty()) {
            this.supportedEngines = supportedBrowsers;
        }
    }

    public List<String> getSupportedChannels() {
        return supportedChannels != null ? supportedChannels : Collections.emptyList();
    }

    public void setSupportedChannels(List<String> supportedChannels) {
        this.supportedChannels = supportedChannels;
    }

    public List<String> getLabels() {
        return labels != null ? labels : Collections.emptyList();
    }

    public void setLabels(List<String> labels) {
        this.labels = labels != null ? labels : new ArrayList<>();
    }

    @JsonSetter("labels")
    public void setLabelsFromJson(JsonNode node) {
        if (node == null || node.isNull()) {
            this.labels = new ArrayList<>();
        } else if (node.isArray()) {
            List<String> list = new ArrayList<>();
            node.forEach(item -> list.add(item.asText()));
            this.labels = list;
        } else if (node.isObject()) {
            List<String> list = new ArrayList<>();
            node.properties().forEach(entry -> list.add(entry.getKey() + "=" + entry.getValue().asText()));
            this.labels = list;
        } else if (node.isTextual()) {
            this.labels = new ArrayList<>(List.of(node.asText()));
        }
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    public void setTimeoutSeconds(int timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }
}
