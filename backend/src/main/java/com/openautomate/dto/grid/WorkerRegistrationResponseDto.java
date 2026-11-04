package com.openautomate.dto.grid;

import java.time.Instant;

/**
 * Registration confirmation returned to a Grid Worker, containing its ephemeral session token.
 */
public class WorkerRegistrationResponseDto {

    private String workerId;
    private String workerIncarnationId;
    private String sessionToken;
    private Instant sessionTokenExpiresAt;
    private int heartbeatIntervalSeconds;
    private String status;
    private Instant registeredAt;

    public WorkerRegistrationResponseDto() {
    }

    public WorkerRegistrationResponseDto(String workerId, String workerIncarnationId, String sessionToken,
                                        Instant sessionTokenExpiresAt, int heartbeatIntervalSeconds,
                                        String status, Instant registeredAt) {
        this.workerId = workerId;
        this.workerIncarnationId = workerIncarnationId;
        this.sessionToken = sessionToken;
        this.sessionTokenExpiresAt = sessionTokenExpiresAt;
        this.heartbeatIntervalSeconds = heartbeatIntervalSeconds;
        this.status = status;
        this.registeredAt = registeredAt;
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

    public String getSessionToken() {
        return sessionToken;
    }

    public void setSessionToken(String sessionToken) {
        this.sessionToken = sessionToken;
    }

    public Instant getSessionTokenExpiresAt() {
        return sessionTokenExpiresAt;
    }

    public void setSessionTokenExpiresAt(Instant sessionTokenExpiresAt) {
        this.sessionTokenExpiresAt = sessionTokenExpiresAt;
    }

    public int getHeartbeatIntervalSeconds() {
        return heartbeatIntervalSeconds;
    }

    public void setHeartbeatIntervalSeconds(int heartbeatIntervalSeconds) {
        this.heartbeatIntervalSeconds = heartbeatIntervalSeconds;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    public void setRegisteredAt(Instant registeredAt) {
        this.registeredAt = registeredAt;
    }
}

