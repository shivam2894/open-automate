package com.openautomate.worker.net.dto;

import java.util.Map;

/**
 * Payload sent during worker heartbeat.
 */
public class WorkerHeartbeatRequest {

    private String workerIncarnationId;
    private int activeConcurrency;
    private Map<String, Object> metrics;

    public WorkerHeartbeatRequest() {
    }

    public WorkerHeartbeatRequest(String workerIncarnationId, int activeConcurrency, Map<String, Object> metrics) {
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

