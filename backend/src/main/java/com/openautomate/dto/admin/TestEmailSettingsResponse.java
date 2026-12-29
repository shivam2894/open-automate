package com.openautomate.dto.admin;

public class TestEmailSettingsResponse {

    private boolean success;
    private String message;

    public TestEmailSettingsResponse() {}

    public TestEmailSettingsResponse(boolean success, String message) {
        this.success = success;
        this.message = message;
    }

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
}
