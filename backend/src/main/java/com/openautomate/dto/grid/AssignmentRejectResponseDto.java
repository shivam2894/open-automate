package com.openautomate.dto.grid;

/**
 * Response body for assignment rejection.
 */
public class AssignmentRejectResponseDto {

    private boolean rejected;
    private String queueStatus;

    public AssignmentRejectResponseDto() {
    }

    public AssignmentRejectResponseDto(boolean rejected, String queueStatus) {
        this.rejected = rejected;
        this.queueStatus = queueStatus;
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
    }
}

