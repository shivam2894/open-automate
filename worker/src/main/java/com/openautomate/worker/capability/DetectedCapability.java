package com.openautomate.worker.capability;

/**
 * Representation of a detected browser capability on the worker node.
 */
public class DetectedCapability {

    private String browserEngine;
    private String browserChannel;
    private String browserVersion;
    private String playwrightRevision;
    private boolean supportsHeadless = true;
    private boolean supportsHeaded = false;
    private String executablePath;

    public DetectedCapability() {
    }

    public DetectedCapability(String browserEngine, String browserChannel, String browserVersion,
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

    @Override
    public String toString() {
        return "DetectedCapability{" +
                "engine='" + browserEngine + '\'' +
                ", channel='" + browserChannel + '\'' +
                ", version='" + browserVersion + '\'' +
                ", revision='" + playwrightRevision + '\'' +
                ", headless=" + supportsHeadless +
                ", headed=" + supportsHeaded +
                '}';
    }
}

