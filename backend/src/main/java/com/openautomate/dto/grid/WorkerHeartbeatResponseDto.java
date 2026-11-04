package com.openautomate.dto.grid;

import java.time.Instant;

/**
 * Control plane acknowledgment to a worker heartbeat.
 */
public class WorkerHeartbeatResponseDto {

    private String workerId;
    private String workerIncarnationId;
    private String status;
    private Instant acknowledgedAt;
    private Instant sessionTokenExpiresAt;
    private boolean drainRequested = false;

    public WorkerHeartbeatResponseDto() {
    }

    public WorkerHeartbeatResponseDto(String workerId, String workerIncarnationId, String status,
                                     Instant acknowledgedAt, Instant sessionTokenExpiresAt, boolean drainRequested) {
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.status = status;
        this.acknowledgedAt = acknowledgedAt;
        this.sessionTokenExpiresAt = sessionTokenExpiresAt;
        this.drainRequested = drainRequested;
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

