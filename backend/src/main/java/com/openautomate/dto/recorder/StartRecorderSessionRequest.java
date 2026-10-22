package com.openautomate.dto.recorder;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Request payload to start a new Web Recorder session.
 */
public class StartRecorderSessionRequest {

    @NotBlank(message = "Target URL must not be blank")
    @Pattern(regexp = "^https?://.*", message = "Target URL must use HTTP or HTTPS protocol")
    private String url;

    private Boolean headless = false;

    public StartRecorderSessionRequest() {}

    public StartRecorderSessionRequest(String url) {
        this.url = url;
    }

    public StartRecorderSessionRequest(String url, Boolean headless) {
        this.url = url;
        this.headless = headless;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public Boolean getHeadless() {
        return headless;
    }

    public void setHeadless(Boolean headless) {
        this.headless = headless;
    }
}
