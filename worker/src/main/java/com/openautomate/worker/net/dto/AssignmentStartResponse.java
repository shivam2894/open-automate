package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Worker-side response DTO for execution start confirmation.
 * Conforms strictly to Phase 06 Revision 06M (§4.2, §4.3).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentStartResponse {

    private boolean confirmed;
    private String correlationId;
    private String executionId;
    private String assignmentId;
    private Instant startedAt;
    private String message;

    public AssignmentStartResponse() {
    }

    public AssignmentStartResponse(boolean confirmed, String message) {
        this(confirmed, null, null, null, Instant.now(), message);
    }

    public AssignmentStartResponse(boolean confirmed, String correlationId, String executionId,
                                   String assignmentId, Instant startedAt, String message) {
        this.confirmed = confirmed;
        this.correlationId = correlationId;
        this.executionId = executionId;
        this.assignmentId = assignmentId;
        this.startedAt = startedAt;
        this.message = message;
    }

    public boolean isConfirmed() {
        return confirmed;
    }

    public void setConfirmed(boolean confirmed) {
        this.confirmed = confirmed;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}

