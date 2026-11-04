package com.openautomate.worker.net.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Request payload sent by standalone worker to Control Plane register endpoint.
 */
public class WorkerRegistrationRequest {

    private String workerId;
    private String workerIncarnationId;
    private String hostname;
    private String ipAddress;
    private String os;
    private String osVersion;
    private String architecture;
    private int cpuCores = 1;
    private int memoryMb = 1024;
    private int maxConcurrency = 2;
    private List<String> labels = new ArrayList<>();
    private List<WorkerCapabilityPayload> capabilities = new ArrayList<>();
    private Map<String, Object> metadata;

    public WorkerRegistrationRequest() {
    }

    public String getWorkerId() {
        return workerId;
    }

    public void setWorkerId(String workerId) {
        this.workerId = workerId;
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public String getHostname() {
        return hostname;
    }

    public void setHostname(String hostname) {
        this.hostname = hostname;
    }

    public String getIpAddress() {
        return ipAddress;
    }

    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getOs() {
        return os;
    }

    public void setOs(String os) {
        this.os = os;
    }

    public String getOsVersion() {
        return osVersion;
    }

    public void setOsVersion(String osVersion) {
        this.osVersion = osVersion;
    }

    public String getArchitecture() {
        return architecture;
    }

    public void setArchitecture(String architecture) {
        this.architecture = architecture;
    }

    public int getCpuCores() {
        return cpuCores;
    }

    public void setCpuCores(int cpuCores) {
        this.cpuCores = cpuCores;
    }

    public int getMemoryMb() {
        return memoryMb;
    }

    public void setMemoryMb(int memoryMb) {
        this.memoryMb = memoryMb;
    }

    public int getMaxConcurrency() {
        return maxConcurrency;
    }

    public void setMaxConcurrency(int maxConcurrency) {
        this.maxConcurrency = maxConcurrency;
    }

    public List<String> getLabels() {
        return labels;
    }

    public void setLabels(List<String> labels) {
        this.labels = labels;
    }

    public List<WorkerCapabilityPayload> getCapabilities() {
        return capabilities;
    }

    public void setCapabilities(List<WorkerCapabilityPayload> capabilities) {
        this.capabilities = capabilities;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata;
    }

    public static class WorkerCapabilityPayload {
        private String browserEngine;
        private String browserChannel;
        private String browserVersion;
        private String playwrightRevision;
        private boolean supportsHeadless = true;
        private boolean supportsHeaded = false;
        private String executablePath;

        public WorkerCapabilityPayload() {
        }

        public WorkerCapabilityPayload(String browserEngine, String browserChannel, String browserVersion,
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
}

