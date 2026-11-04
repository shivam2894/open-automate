package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentCompleteResponseDto {

    private boolean finalized;
    private String executionId;
    private String status;
    private String message;

    public AssignmentCompleteResponseDto() {
    }

    public AssignmentCompleteResponseDto(boolean finalized, String executionId, String status) {
        this.finalized = finalized;
        this.executionId = executionId;
        this.status = status;
    }

    public AssignmentCompleteResponseDto(boolean finalized, String executionId, String status, String message) {
        this.finalized = finalized;
        this.executionId = executionId;
        this.status = status;
        this.message = message;
    }

    public boolean isFinalized() {
        return finalized;
    }

    public void setFinalized(boolean finalized) {
        this.finalized = finalized;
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

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}

