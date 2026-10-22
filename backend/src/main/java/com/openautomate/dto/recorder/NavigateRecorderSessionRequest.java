package com.openautomate.dto.recorder;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Request payload to explicitly navigate to a new URL during an active recording session.
 */
public class NavigateRecorderSessionRequest {

    @NotBlank(message = "Navigation URL must not be blank")
    @Pattern(regexp = "^https?://.*", message = "Navigation URL must use HTTP or HTTPS protocol")
    private String url;

    public NavigateRecorderSessionRequest() {}

    public NavigateRecorderSessionRequest(String url) {
        this.url = url;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }
}
