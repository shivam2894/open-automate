package com.openautomate.worker.net.dto;

import java.time.Instant;

/**
 * Acknowledgment response from Control Plane for worker heartbeat.
 */
public class WorkerHeartbeatResponse {

    private String workerId;
    private String workerIncarnationId;
    private String status;
    private Instant acknowledgedAt;
    private Instant sessionTokenExpiresAt;
    private boolean drainRequested = false;

    public WorkerHeartbeatResponse() {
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

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public void setAcknowledgedAt(Instant acknowledgedAt) {
        this.acknowledgedAt = acknowledgedAt;
    }

    public Instant getSessionTokenExpiresAt() {
        return sessionTokenExpiresAt;
    }

    public void setSessionTokenExpiresAt(Instant sessionTokenExpiresAt) {
        this.sessionTokenExpiresAt = sessionTokenExpiresAt;
    }

    public boolean isDrainRequested() {
        return drainRequested;
    }

    public void setDrainRequested(boolean drainRequested) {
        this.drainRequested = drainRequested;
    }
}

