package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/**
 * Heartbeat payload sent by an active Grid Worker.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class WorkerHeartbeatRequestDto {

    @NotBlank(message = "workerIncarnationId is required")
    private String workerIncarnationId;

    @Min(value = 0, message = "activeConcurrency cannot be negative")
    private int activeConcurrency = 0;

    private Map<String, Object> metrics;

    public WorkerHeartbeatRequestDto() {
    }

    public WorkerHeartbeatRequestDto(String workerIncarnationId, int activeConcurrency, Map<String, Object> metrics) {
        this.workerIncarnationId = workerIncarnationId;
        this.activeConcurrency = activeConcurrency;
        this.metrics = metrics;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public int getActiveConcurrency() {
        return activeConcurrency;
    }

    public void setActiveConcurrency(int activeConcurrency) {
        this.activeConcurrency = activeConcurrency;
    }

    public Map<String, Object> getMetrics() {
        return metrics;
    }

    public void setMetrics(Map<String, Object> metrics) {
        this.metrics = metrics;
    }
}
