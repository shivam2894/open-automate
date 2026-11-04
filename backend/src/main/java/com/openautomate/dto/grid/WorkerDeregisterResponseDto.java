package com.openautomate.dto.grid;

import java.time.Instant;

/**
 * Response returned when a worker gracefully deregisters from the Control Plane.
 */
public class WorkerDeregisterResponseDto {

    private String workerId;
    private String workerIncarnationId;
    private String status;
    private Instant deregisteredAt;

    public WorkerDeregisterResponseDto() {
    }

    public WorkerDeregisterResponseDto(String workerId, String workerIncarnationId, String status, Instant deregisteredAt) {
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.status = status;
        this.deregisteredAt = deregisteredAt;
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

    public Instant getDeregisteredAt() {
        return deregisteredAt;
    }

    public void setDeregisteredAt(Instant deregisteredAt) {
        this.deregisteredAt = deregisteredAt;
    }
}

