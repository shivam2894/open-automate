package com.openautomate.dto.grid;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Registration payload sent by a Grid Worker during startup.
 */
public class WorkerRegistrationRequestDto {

    @NotBlank(message = "workerId is required")
    @Pattern(regexp = "^[a-zA-Z0-9_-]{1,64}$", message = "workerId must be 1-64 characters and contain only alphanumeric, dashes, or underscores")
    private String workerId;

    @NotBlank(message = "workerIncarnationId is required")
    private String workerIncarnationId;

    @NotBlank(message = "hostname is required")
    private String hostname;

    private String ipAddress;

    @NotBlank(message = "os is required")
    private String os;

    private String osVersion;

    @NotBlank(message = "architecture is required")
    private String architecture;

    @Min(value = 1, message = "cpuCores must be at least 1")
    private int cpuCores = 1;

    @Min(value = 128, message = "memoryMb must be at least 128")
    private int memoryMb = 1024;

    @Min(value = 1, message = "maxConcurrency must be at least 1")
    @Max(value = 64, message = "maxConcurrency cannot exceed 64")
    private int maxConcurrency = 2;

    private List<String> labels = new ArrayList<>();

    @Valid
    private List<WorkerCapabilityDto> capabilities = new ArrayList<>();

    private Map<String, Object> metadata;

    public WorkerRegistrationRequestDto() {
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

    public List<WorkerCapabilityDto> getCapabilities() {
        return capabilities;
    }

    public void setCapabilities(List<WorkerCapabilityDto> capabilities) {
        this.capabilities = capabilities;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public void setMetadata(Map<String, Object> metadata) {
        this.metadata = metadata;
    }
}

