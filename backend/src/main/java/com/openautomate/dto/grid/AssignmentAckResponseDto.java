package com.openautomate.dto.grid;

/**
 * Response body for assignment acknowledgment.
 */
public class AssignmentAckResponseDto {

    private boolean acknowledged;
    private String status;

    public AssignmentAckResponseDto() {
    }

    public AssignmentAckResponseDto(boolean acknowledged, String status) {
        this.acknowledged = acknowledged;
        this.status = status;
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
}

