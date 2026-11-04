package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentAckResponse {

    private String assignmentId;
    private boolean acknowledged;
    private boolean fenced;
    private long currentGeneration;
    private String message;

    public AssignmentAckResponse() {
    }

    public AssignmentAckResponse(String assignmentId, boolean acknowledged, boolean fenced,
                                 long currentGeneration, String message) {
        this.assignmentId = assignmentId;
        this.acknowledged = acknowledged;
        this.fenced = fenced;
        this.currentGeneration = currentGeneration;
        this.message = message;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public boolean isAcknowledged() {
        return acknowledged;
    }

    public void setAcknowledged(boolean acknowledged) {
        this.acknowledged = acknowledged;
    }

    public boolean isFenced() {
        return fenced;
    }

    public void setFenced(boolean fenced) {
        this.fenced = fenced;
    }

    public long getCurrentGeneration() {
        return currentGeneration;
    }

    public void setCurrentGeneration(long currentGeneration) {
        this.currentGeneration = currentGeneration;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}

