package com.openautomate.dto.localagent;

public class PersonalAgentHeartbeatRequestDto {
    private String workerIncarnationId;
    private String status;
    private Integer activeConcurrency;
    private String agentVersion;
    private String protocolVersion;

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public void setWorkerIncarnationId(String workerIncarnationId) {
        this.workerIncarnationId = workerIncarnationId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getActiveConcurrency() {
        return activeConcurrency;
    }

    public void setActiveConcurrency(Integer activeConcurrency) {
        this.activeConcurrency = activeConcurrency;
    }

    public String getAgentVersion() {
        return agentVersion;
    }

    public void setAgentVersion(String agentVersion) {
        this.agentVersion = agentVersion;
    }

    public String getProtocolVersion() {
        return protocolVersion;
    }

    public void setProtocolVersion(String protocolVersion) {
        this.protocolVersion = protocolVersion;
    }
}
