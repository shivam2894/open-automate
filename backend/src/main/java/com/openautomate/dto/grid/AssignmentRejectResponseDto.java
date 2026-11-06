package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Response body for assignment rejection.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AssignmentRejectResponseDto {

    private boolean rejected;
    private String queueStatus;
    private String assignmentId;
    private boolean requeued;
    private String message;

    public AssignmentRejectResponseDto() {
    }

    public AssignmentRejectResponseDto(boolean rejected, String queueStatus) {
        this.rejected = rejected;
        this.queueStatus = queueStatus;
        this.requeued = "QUEUED".equalsIgnoreCase(queueStatus);
    }

    public boolean isRejected() {
        return rejected;
    }

    public void setRejected(boolean rejected) {
        this.rejected = rejected;
    }

    public String getQueueStatus() {
        return queueStatus;
    }

    public void setQueueStatus(String queueStatus) {
        this.queueStatus = queueStatus;
        this.requeued = "QUEUED".equalsIgnoreCase(queueStatus);
    }

    @JsonProperty("requeued")
    public boolean isRequeued() {
        return requeued;
    }

    @JsonProperty("requeued")
    public void setRequeued(boolean requeued) {
        this.requeued = requeued;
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
