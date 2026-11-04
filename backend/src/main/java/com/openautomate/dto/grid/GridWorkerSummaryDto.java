package com.openautomate.dto.grid;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Summary DTO used by administrative endpoints to inspect registered grid workers.
 */
public class GridWorkerSummaryDto {

    private String workerId;
    private String workerIncarnationId;
    private String hostname;
    private String ipAddress;
    private String os;
    private String osVersion;
    private String architecture;
    private int cpuCores;
    private int memoryMb;
    private int maxConcurrency;
    private int activeConcurrency;
    private String status;
    private Instant registeredAt;
    private Instant lastHeartbeatAt;
    private List<String> labels = new ArrayList<>();
    private List<WorkerCapabilityDto> capabilities = new ArrayList<>();

    public GridWorkerSummaryDto() {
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

    public int getActiveConcurrency() {
        return activeConcurrency;
    }

    public void setActiveConcurrency(int activeConcurrency) {
        this.activeConcurrency = activeConcurrency;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    public void setRegisteredAt(Instant registeredAt) {
        this.registeredAt = registeredAt;
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt;
    }

    public void setLastHeartbeatAt(Instant lastHeartbeatAt) {
        this.lastHeartbeatAt = lastHeartbeatAt;
    }

    public List<String> getLabels() {
        return labels;
    }

    public void setLabels(List<String> labels) {
        this.labels = labels;
    }

    public List<WorkerCapabilityDto> getCapabilities() {
        return capabilities;
    }

    public void setCapabilities(List<WorkerCapabilityDto> capabilities) {
        this.capabilities = capabilities;
    }
}

