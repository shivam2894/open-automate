package com.openautomate.dto.grid;

import jakarta.validation.constraints.NotBlank;

/**
 * DTO representing an advertised browser capability of a grid worker.
 */
public class WorkerCapabilityDto {

    @NotBlank(message = "browserEngine is required")
    private String browserEngine;

    private String browserChannel;

    @NotBlank(message = "browserVersion is required")
    private String browserVersion;

    @NotBlank(message = "playwrightRevision is required")
    private String playwrightRevision;

    private boolean supportsHeadless = true;
    private boolean supportsHeaded = false;
    private String executablePath;

    public WorkerCapabilityDto() {
    }

    public WorkerCapabilityDto(String browserEngine, String browserChannel, String browserVersion,
                               String playwrightRevision, boolean supportsHeadless, boolean supportsHeaded,
                               String executablePath) {
        this.browserEngine = browserEngine;
        this.browserChannel = browserChannel;
        this.browserVersion = browserVersion;
        this.playwrightRevision = playwrightRevision;
        this.supportsHeadless = supportsHeadless;
        this.supportsHeaded = supportsHeaded;
        this.executablePath = executablePath;
    }

    public String getBrowserEngine() {
        return browserEngine;
    }

    public void setBrowserEngine(String browserEngine) {
        this.browserEngine = browserEngine;
    }

    public String getBrowserChannel() {
        return browserChannel;
    }

    public void setBrowserChannel(String browserChannel) {
        this.browserChannel = browserChannel;
    }

    public String getBrowserVersion() {
        return browserVersion;
    }

    public void setBrowserVersion(String browserVersion) {
        this.browserVersion = browserVersion;
    }

    public String getPlaywrightRevision() {
        return playwrightRevision;
    }

    public void setPlaywrightRevision(String playwrightRevision) {
        this.playwrightRevision = playwrightRevision;
    }

    public boolean isSupportsHeadless() {
        return supportsHeadless;
    }

    public void setSupportsHeadless(boolean supportsHeadless) {
        this.supportsHeadless = supportsHeadless;
    }

    public boolean isSupportsHeaded() {
        return supportsHeaded;
    }

    public void setSupportsHeaded(boolean supportsHeaded) {
        this.supportsHeaded = supportsHeaded;
    }

    public String getExecutablePath() {
        return executablePath;
    }

    public void setExecutablePath(String executablePath) {
        this.executablePath = executablePath;
    }
}

