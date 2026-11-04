package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class AssignmentProgressResponseDto {

    private boolean accepted;
    private boolean cancellationRequested;
    private String message;

    public AssignmentProgressResponseDto() {
    }

    public AssignmentProgressResponseDto(boolean accepted, boolean cancellationRequested) {
        this.accepted = accepted;
        this.cancellationRequested = cancellationRequested;
    }

    public AssignmentProgressResponseDto(boolean accepted, boolean cancellationRequested, String message) {
        this.accepted = accepted;
        this.cancellationRequested = cancellationRequested;
        this.message = message;
    }

    public boolean isAccepted() {
        return accepted;
    }

    public void setAccepted(boolean accepted) {
        this.accepted = accepted;
    }

    public boolean isCancellationRequested() {
        return cancellationRequested;
    }

    public void setCancellationRequested(boolean cancellationRequested) {
        this.cancellationRequested = cancellationRequested;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}

