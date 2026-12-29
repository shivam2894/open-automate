package com.openautomate.dto.localagent;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public class LocalAgentRegisterRequest {

    @NotBlank(message = "pairingCode is required")
    private String pairingCode;

    @NotBlank(message = "workerId is required")
    @Size(max = 64)
    private String workerId;

    @NotBlank(message = "workerIncarnationId is required")
    @Size(max = 36)
    private String workerIncarnationId;

    @NotBlank(message = "agentVersion is required")
    private String agentVersion;

    @NotBlank(message = "protocolVersion is required")
    private String protocolVersion;

    @NotBlank(message = "os is required")
    private String os;

    @NotBlank(message = "arch is required")
    private String arch;

    @Size(max = 80)
    private String displayName;

    private List<BrowserCapabilityDto> capabilities;

    public static class BrowserCapabilityDto {
        private String browserEngine;
        private String browserVersion;

        public String getBrowserEngine() { return browserEngine; }
        public void setBrowserEngine(String browserEngine) { this.browserEngine = browserEngine; }
        public String getBrowserVersion() { return browserVersion; }
        public void setBrowserVersion(String browserVersion) { this.browserVersion = browserVersion; }
    }

    public String getPairingCode() { return pairingCode; }
    public void setPairingCode(String pairingCode) { this.pairingCode = pairingCode; }
    public String getWorkerId() { return workerId; }
    public void setWorkerId(String workerId) { this.workerId = workerId; }
    public String getWorkerIncarnationId() { return workerIncarnationId; }
    public void setWorkerIncarnationId(String workerIncarnationId) { this.workerIncarnationId = workerIncarnationId; }
    public String getAgentVersion() { return agentVersion; }
    public void setAgentVersion(String agentVersion) { this.agentVersion = agentVersion; }
    public String getProtocolVersion() { return protocolVersion; }
    public void setProtocolVersion(String protocolVersion) { this.protocolVersion = protocolVersion; }
    public String getOs() { return os; }
    public void setOs(String os) { this.os = os; }
    public String getArch() { return arch; }
    public void setArch(String arch) { this.arch = arch; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public List<BrowserCapabilityDto> getCapabilities() { return capabilities; }
    public void setCapabilities(List<BrowserCapabilityDto> capabilities) { this.capabilities = capabilities; }
}
