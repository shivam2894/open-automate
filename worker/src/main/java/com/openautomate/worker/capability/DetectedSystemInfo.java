package com.openautomate.worker.capability;

/**
 * System hardware and OS environment detected on the worker node.
 */
public class DetectedSystemInfo {

    private String hostname;
    private String ipAddress;
    private String os;
    private String osVersion;
    private String architecture;
    private int cpuCores;
    private int memoryMb;

    public DetectedSystemInfo() {
    }

    public DetectedSystemInfo(String hostname, String ipAddress, String os, String osVersion,
                              String architecture, int cpuCores, int memoryMb) {
        this.hostname = hostname;
        this.ipAddress = ipAddress;
        this.os = os;
        this.osVersion = osVersion;
        this.architecture = architecture;
        this.cpuCores = cpuCores;
        this.memoryMb = memoryMb;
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

    @Override
    public String toString() {
        return "DetectedSystemInfo{" +
                "hostname='" + hostname + '\'' +
                ", ipAddress='" + ipAddress + '\'' +
                ", os='" + os + ' ' + osVersion + '\'' +
                ", arch='" + architecture + '\'' +
                ", cpuCores=" + cpuCores +
                ", memoryMb=" + memoryMb +
                '}';
    }
}

