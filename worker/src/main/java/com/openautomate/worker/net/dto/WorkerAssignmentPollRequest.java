package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Collections;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class WorkerAssignmentPollRequest {

    private String workerId;
    private String workerIncarnationId;
    private int availableCapacity;
    private List<String> supportedBrowsers;
    private List<String> supportedChannels;
    private List<String> labels;

    public WorkerAssignmentPollRequest() {
    }

    public WorkerAssignmentPollRequest(String workerId, String workerIncarnationId, int availableCapacity,
                                       List<String> supportedBrowsers, List<String> supportedChannels, List<String> labels) {
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.availableCapacity = availableCapacity;
        this.supportedBrowsers = supportedBrowsers;
        this.supportedChannels = supportedChannels;
        this.labels = labels;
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

    public List<String> getSupportedBrowsers() {
        return supportedBrowsers != null ? supportedBrowsers : Collections.emptyList();
    }

    public void setSupportedBrowsers(List<String> supportedBrowsers) {
        this.supportedBrowsers = supportedBrowsers;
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
        this.labels = labels;
    }
}

