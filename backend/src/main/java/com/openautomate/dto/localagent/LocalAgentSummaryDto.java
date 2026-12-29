package com.openautomate.dto.localagent;

import java.util.List;

public class LocalAgentSummaryDto {

    private String workerId;
    private String displayName;
    private String status;
    private String os;
    private String arch;
    private String agentVersion;
    private List<LocalAgentRegisterRequest.BrowserCapabilityDto> browserCapabilities;
    private String lastHeartbeatAt;
    private String pairedAt;
    private String serverTime;

    public String getWorkerId() { return workerId; }
    public void setWorkerId(String workerId) { this.workerId = workerId; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getOs() { return os; }
    public void setOs(String os) { this.os = os; }
    public String getArch() { return arch; }
    public void setArch(String arch) { this.arch = arch; }
    public String getAgentVersion() { return agentVersion; }
    public void setAgentVersion(String agentVersion) { this.agentVersion = agentVersion; }
    public List<LocalAgentRegisterRequest.BrowserCapabilityDto> getBrowserCapabilities() { return browserCapabilities; }
    public void setBrowserCapabilities(List<LocalAgentRegisterRequest.BrowserCapabilityDto> browserCapabilities) { this.browserCapabilities = browserCapabilities; }
    public String getLastHeartbeatAt() { return lastHeartbeatAt; }
    public void setLastHeartbeatAt(String lastHeartbeatAt) { this.lastHeartbeatAt = lastHeartbeatAt; }
    public String getPairedAt() { return pairedAt; }
    public void setPairedAt(String pairedAt) { this.pairedAt = pairedAt; }
    public String getServerTime() { return serverTime; }
    public void setServerTime(String serverTime) { this.serverTime = serverTime; }
}
