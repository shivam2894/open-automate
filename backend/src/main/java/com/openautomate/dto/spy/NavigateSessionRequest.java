package com.openautomate.dto.spy;

import jakarta.validation.constraints.NotBlank;

public class NavigateSessionRequest {

    @NotBlank(message = "Navigation URL is required")
    private String url;

    public NavigateSessionRequest() {
    }

    public NavigateSessionRequest(String url) {
        this.url = url;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }
}
