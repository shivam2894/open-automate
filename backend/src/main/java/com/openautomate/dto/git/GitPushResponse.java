package com.openautomate.dto.git;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitPushResponse {

    public enum PushStatus {
        SUCCESS,
        UP_TO_DATE,
        REJECTED_NON_FAST_FORWARD,
        ERROR
    }

    private boolean success;
    private PushStatus status;
    private String message;
    private String remoteRef;
    private boolean rejectedNonFastForward;

    public GitPushResponse() {
    }

    public GitPushResponse(PushStatus status, String message, String remoteRef) {
        this.status = status;
        this.success = status == PushStatus.SUCCESS || status == PushStatus.UP_TO_DATE;
        this.message = message;
        this.remoteRef = remoteRef;
        this.rejectedNonFastForward = status == PushStatus.REJECTED_NON_FAST_FORWARD;
    }

    public GitPushResponse(boolean success, String message, String remoteRef, boolean rejectedNonFastForward) {
        this.success = success;
        this.message = message;
        this.remoteRef = remoteRef;
        this.rejectedNonFastForward = rejectedNonFastForward;
        if (rejectedNonFastForward) {
            this.status = PushStatus.REJECTED_NON_FAST_FORWARD;
        } else if (success) {
            this.status = PushStatus.SUCCESS;
        } else {
            this.status = PushStatus.ERROR;
        }
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public PushStatus getStatus() {
        return status;
    }

    public void setStatus(PushStatus status) {
        this.status = status;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getRemoteRef() {
        return remoteRef;
    }

    public void setRemoteRef(String remoteRef) {
        this.remoteRef = remoteRef;
    }

    public boolean isRejectedNonFastForward() {
        return rejectedNonFastForward;
    }

    public void setRejectedNonFastForward(boolean rejectedNonFastForward) {
        this.rejectedNonFastForward = rejectedNonFastForward;
    }
}
