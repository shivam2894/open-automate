package com.openautomate.worker.net.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentRejectResponse {

    private String assignmentId;
    private boolean rejected;
    private boolean requeued;
    private String message;

    public AssignmentRejectResponse() {
    }

    public AssignmentRejectResponse(String assignmentId, boolean rejected, boolean requeued, String message) {
        this.assignmentId = assignmentId;
        this.rejected = rejected;
        this.requeued = requeued;
        this.message = message;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public void setAssignmentId(String assignmentId) {
        this.assignmentId = assignmentId;
    }

    public boolean isRejected() {
        return rejected;
    }

    public void setRejected(boolean rejected) {
        this.rejected = rejected;
    }

    public boolean isRequeued() {
        return requeued;
    }

    public void setRequeued(boolean requeued) {
        this.requeued = requeued;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}

