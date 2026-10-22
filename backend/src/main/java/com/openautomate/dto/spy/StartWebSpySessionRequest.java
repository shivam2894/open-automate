package com.openautomate.dto.spy;

import jakarta.validation.constraints.NotBlank;

public class StartWebSpySessionRequest {

    @NotBlank(message = "URL is required to launch inspection session")
    private String url;

    private Boolean headless;

    public StartWebSpySessionRequest() {
    }

    public StartWebSpySessionRequest(String url, Boolean headless) {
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
