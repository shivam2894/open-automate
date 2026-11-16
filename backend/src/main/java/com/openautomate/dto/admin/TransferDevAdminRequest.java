package com.openautomate.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class TransferDevAdminRequest {

    @NotBlank(message = "Reason for DEV_ADMIN ownership transfer is required")
    @Size(min = 5, max = 500, message = "Reason must be between 5 and 500 characters")
    private String reason;

    public TransferDevAdminRequest() {
    }

    public TransferDevAdminRequest(String reason) {
        this.reason = reason;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
