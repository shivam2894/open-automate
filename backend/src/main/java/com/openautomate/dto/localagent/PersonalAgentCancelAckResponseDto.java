package com.openautomate.dto.localagent;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class PersonalAgentCancelAckResponseDto {
    private boolean acknowledged;
    private boolean idempotentReplay;
    private String assignmentId;
    private String executionId;
    private String status;
    private Instant consumedAt;
    private String message;

    public PersonalAgentCancelAckResponseDto() {
    }

    public PersonalAgentCancelAckResponseDto(boolean acknowledged, boolean idempotentReplay,
                                             String assignmentId, String executionId,
                                             String status, Instant consumedAt, String message) {
        this.acknowledged = acknowledged;
        this.idempotentReplay = idempotentReplay;
        this.assignmentId = assignmentId;
        this.executionId = executionId;
        this.status = status;
        this.consumedAt = consumedAt;
        this.message = message;
    }

    public boolean isAcknowledged() {
        return acknowledged;
    }

    public void setAcknowledged(boolean acknowledged) {
        this.acknowledged = acknowledged;
    }

    public boolean isIdempotentReplay() {
        return idempotentReplay;
    }

    public void setIdempotentReplay(boolean idempotentReplay) {
        this.idempotentReplay = idempotentReplay;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public void setConsumedAt(Instant consumedAt) {
        this.consumedAt = consumedAt;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
