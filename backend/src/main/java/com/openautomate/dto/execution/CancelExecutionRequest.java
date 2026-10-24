package com.openautomate.dto.execution;

/**
 * Request payload for cancelling an execution or suite execution.
 */
public class CancelExecutionRequest {

    private String reason;

    public CancelExecutionRequest() {
    }

    public CancelExecutionRequest(String reason) {
        this.reason = reason;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
