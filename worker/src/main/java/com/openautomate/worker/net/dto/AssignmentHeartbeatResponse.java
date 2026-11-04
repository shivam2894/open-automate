package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentHeartbeatResponse {

    private String assignmentId;
    private boolean acknowledged;
    private boolean fenced;
    private boolean cancelled;
    private String cancellationReason;
    private Instant leaseExpiresAt;
    private long currentGeneration;
    private String message;

    public AssignmentHeartbeatResponse() {
    }

    public AssignmentHeartbeatResponse(String assignmentId, boolean acknowledged, boolean fenced,
                                       boolean cancelled, String cancellationReason, Instant leaseExpiresAt,
                                       long currentGeneration, String message) {
        this.assignmentId = assignmentId;
        this.acknowledged = acknowledged;
        this.fenced = fenced;
        this.cancelled = cancelled;
        this.cancellationReason = cancellationReason;
        this.leaseExpiresAt = leaseExpiresAt;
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

    public boolean isCancelled() {
        return cancelled;
    }

    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public Instant getLeaseExpiresAt() {
        return leaseExpiresAt;
    }

    public void setLeaseExpiresAt(Instant leaseExpiresAt) {
        this.leaseExpiresAt = leaseExpiresAt;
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

