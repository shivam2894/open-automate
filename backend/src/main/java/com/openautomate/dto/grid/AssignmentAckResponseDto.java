package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Response body for assignment acknowledgment.
 * Supports dual field names for compatibility across Control Plane and Grid Worker daemons.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentAckResponseDto {

    private boolean acknowledged;
    private String status;
    private boolean fenced;
    private long currentGeneration;
    private String assignmentId;
    private String message;

    public AssignmentAckResponseDto() {
    }

    public AssignmentAckResponseDto(boolean acknowledged, String status) {
        this.acknowledged = acknowledged;
        this.status = status;
    }

    public AssignmentAckResponseDto(boolean acknowledged, String status, boolean fenced,
                                   long currentGeneration, String assignmentId, String message) {
        this.acknowledged = acknowledged;
        this.status = status;
        this.fenced = fenced;
        this.currentGeneration = currentGeneration;
        this.assignmentId = assignmentId;
        this.message = message;
    }

    public boolean isAcknowledged() {
        return acknowledged;
    }

    public void setAcknowledged(boolean acknowledged) {
        this.acknowledged = acknowledged;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    @JsonProperty("fenced")
    public boolean isFenced() {
        return fenced;
    }

    @JsonProperty("fenced")
    public void setFenced(boolean fenced) {
        this.fenced = fenced;
    }

    @JsonProperty("currentGeneration")
    public long getCurrentGeneration() {
        return currentGeneration;
    }

    @JsonProperty("currentGeneration")
    public void setCurrentGeneration(long currentGeneration) {
        this.currentGeneration = currentGeneration;
    }

    @JsonProperty("assignmentId")
    public String getAssignmentId() {
        return assignmentId;
    }

    @JsonProperty("assignmentId")
    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    @JsonProperty("message")
    public String getMessage() {
        return message;
    }

    @JsonProperty("message")
    public void setMessage(String message) {
        this.message = message;
    }
}
