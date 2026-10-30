package com.openautomate.dto.metrics;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Consolidated telemetry and health payload for the OpenAutomate Admin System Metrics Dashboard.
 * Models Spring Boot Actuator, Micrometer, JVM runtime, HikariCP, storage, and HTTP traffic metrics.
 */
public class SystemTelemetryResponse {

    private Instant timestamp;
    private String overallStatus; // UP, DEGRADED, DOWN
    private long uptimeSeconds;
    private Instant startTime;
    private String javaVersion;
    private String jvmVendor;
    private String springBootVersion;

    private NodeInfoDto node;
    private List<SubsystemHealthDto> subsystems;
    private MemoryTelemetryDto heap;
    private MemoryTelemetryDto nonHeap;
    private CpuTelemetryDto cpu;
    private ThreadsTelemetryDto threads;
    private GcTelemetryDto gc;
    private HikariPoolTelemetryDto database;
    private List<StorageTelemetryDto> storage;
    private HttpTrafficTelemetryDto http;
    private List<TelemetryTimeseriesPoint> history;

    public SystemTelemetryResponse() {
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public String getOverallStatus() {
        return overallStatus;
    }

    public void setOverallStatus(String overallStatus) {
        this.overallStatus = overallStatus;
    }

    public long getUptimeSeconds() {
        return uptimeSeconds;
    }

    public void setUptimeSeconds(long uptimeSeconds) {
        this.uptimeSeconds = uptimeSeconds;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public void setStartTime(Instant startTime) {
        this.startTime = startTime;
    }

    public String getJavaVersion() {
        return javaVersion;
    }

    public void setJavaVersion(String javaVersion) {
        this.javaVersion = javaVersion;
    }

    public String getJvmVendor() {
        return jvmVendor;
    }

    public void setJvmVendor(String jvmVendor) {
        this.jvmVendor = jvmVendor;
    }

    public String getSpringBootVersion() {
        return springBootVersion;
    }

    public void setSpringBootVersion(String springBootVersion) {
        this.springBootVersion = springBootVersion;
    }

    public NodeInfoDto getNode() {
        return node;
    }

    public void setNode(NodeInfoDto node) {
        this.node = node;
    }

    public List<SubsystemHealthDto> getSubsystems() {
        return subsystems;
    }

    public void setSubsystems(List<SubsystemHealthDto> subsystems) {
        this.subsystems = subsystems;
    }

    public MemoryTelemetryDto getHeap() {
        return heap;
    }

    public void setHeap(MemoryTelemetryDto heap) {
        this.heap = heap;
    }

    public MemoryTelemetryDto getNonHeap() {
        return nonHeap;
    }

    public void setNonHeap(MemoryTelemetryDto nonHeap) {
        this.nonHeap = nonHeap;
    }

    public CpuTelemetryDto getCpu() {
        return cpu;
    }

    public void setCpu(CpuTelemetryDto cpu) {
        this.cpu = cpu;
    }

    public ThreadsTelemetryDto getThreads() {
        return threads;
    }

    public void setThreads(ThreadsTelemetryDto threads) {
        this.threads = threads;
    }

    public GcTelemetryDto getGc() {
        return gc;
    }

    public void setGc(GcTelemetryDto gc) {
        this.gc = gc;
    }

    public HikariPoolTelemetryDto getDatabase() {
        return database;
    }

    public void setDatabase(HikariPoolTelemetryDto database) {
        this.database = database;
    }

    public List<StorageTelemetryDto> getStorage() {
        return storage;
    }

    public void setStorage(List<StorageTelemetryDto> storage) {
        this.storage = storage;
    }

    public HttpTrafficTelemetryDto getHttp() {
        return http;
    }

    public void setHttp(HttpTrafficTelemetryDto http) {
        this.http = http;
    }

    public List<TelemetryTimeseriesPoint> getHistory() {
        return history;
    }

    public void setHistory(List<TelemetryTimeseriesPoint> history) {
        this.history = history;
    }

    // --- Sub-DTOs ---

    public static class NodeInfoDto {
        private String nodeId;
        private String hostname;
        private String ipAddress;
        private int port;
        private String incarnationId;
        private int clusterActiveNodes;

        public NodeInfoDto() {}

        public NodeInfoDto(String nodeId, String hostname, String ipAddress, int port, String incarnationId, int clusterActiveNodes) {
            this.nodeId = nodeId;
            this.hostname = hostname;
            this.ipAddress = ipAddress;
            this.port = port;
            this.incarnationId = incarnationId;
            this.clusterActiveNodes = clusterActiveNodes;
        }

        public String getNodeId() { return nodeId; }
        public void setNodeId(String nodeId) { this.nodeId = nodeId; }
        public String getHostname() { return hostname; }
        public void setHostname(String hostname) { this.hostname = hostname; }
        public String getIpAddress() { return ipAddress; }
        public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
        public String getIncarnationId() { return incarnationId; }
        public void setIncarnationId(String incarnationId) { this.incarnationId = incarnationId; }
        public int getClusterActiveNodes() { return clusterActiveNodes; }
        public void setClusterActiveNodes(int clusterActiveNodes) { this.clusterActiveNodes = clusterActiveNodes; }
    }

    public static class SubsystemHealthDto {
        private String name;
        private String status; // UP, DEGRADED, DOWN
        private String description;
        private Long latencyMs;
        private Map<String, Object> details;

        public SubsystemHealthDto() {}

        public SubsystemHealthDto(String name, String status, String description, Long latencyMs, Map<String, Object> details) {
            this.name = name;
            this.status = status;
            this.description = description;
            this.latencyMs = latencyMs;
            this.details = details;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public Long getLatencyMs() { return latencyMs; }
        public void setLatencyMs(Long latencyMs) { this.latencyMs = latencyMs; }
        public Map<String, Object> getDetails() { return details; }
        public void setDetails(Map<String, Object> details) { this.details = details; }
    }

    public static class MemoryTelemetryDto {
        private long usedBytes;
        private long committedBytes;
        private long maxBytes;
        private double usedPercent;

        public MemoryTelemetryDto() {}

        public MemoryTelemetryDto(long usedBytes, long committedBytes, long maxBytes, double usedPercent) {
            this.usedBytes = usedBytes;
            this.committedBytes = committedBytes;
            this.maxBytes = maxBytes;
            this.usedPercent = usedPercent;
        }

        public long getUsedBytes() { return usedBytes; }
        public void setUsedBytes(long usedBytes) { this.usedBytes = usedBytes; }
        public long getCommittedBytes() { return committedBytes; }
        public void setCommittedBytes(long committedBytes) { this.committedBytes = committedBytes; }
        public long getMaxBytes() { return maxBytes; }
        public void setMaxBytes(long maxBytes) { this.maxBytes = maxBytes; }
        public double getUsedPercent() { return usedPercent; }
        public void setUsedPercent(double usedPercent) { this.usedPercent = usedPercent; }
    }

    public static class CpuTelemetryDto {
        private double processCpuPercent;
        private double systemCpuPercent;
        private int availableProcessors;
        private double systemLoadAverage;

        public CpuTelemetryDto() {}

        public CpuTelemetryDto(double processCpuPercent, double systemCpuPercent, int availableProcessors, double systemLoadAverage) {
            this.processCpuPercent = processCpuPercent;
            this.systemCpuPercent = systemCpuPercent;
            this.availableProcessors = availableProcessors;
            this.systemLoadAverage = systemLoadAverage;
        }

        public double getProcessCpuPercent() { return processCpuPercent; }
        public void setProcessCpuPercent(double processCpuPercent) { this.processCpuPercent = processCpuPercent; }
        public double getSystemCpuPercent() { return systemCpuPercent; }
        public void setSystemCpuPercent(double systemCpuPercent) { this.systemCpuPercent = systemCpuPercent; }
        public int getAvailableProcessors() { return availableProcessors; }
        public void setAvailableProcessors(int availableProcessors) { this.availableProcessors = availableProcessors; }
        public double getSystemLoadAverage() { return systemLoadAverage; }
        public void setSystemLoadAverage(double systemLoadAverage) { this.systemLoadAverage = systemLoadAverage; }
    }

    public static class ThreadsTelemetryDto {
        private int liveThreads;
        private int peakThreads;
        private int daemonThreads;
        private Map<String, Integer> states;

        public ThreadsTelemetryDto() {}

        public ThreadsTelemetryDto(int liveThreads, int peakThreads, int daemonThreads, Map<String, Integer> states) {
            this.liveThreads = liveThreads;
            this.peakThreads = peakThreads;
            this.daemonThreads = daemonThreads;
            this.states = states;
        }

        public int getLiveThreads() { return liveThreads; }
        public void setLiveThreads(int liveThreads) { this.liveThreads = liveThreads; }
        public int getPeakThreads() { return peakThreads; }
        public void setPeakThreads(int peakThreads) { this.peakThreads = peakThreads; }
        public int getDaemonThreads() { return daemonThreads; }
        public void setDaemonThreads(int daemonThreads) { this.daemonThreads = daemonThreads; }
        public Map<String, Integer> getStates() { return states; }
        public void setStates(Map<String, Integer> states) { this.states = states; }
    }

    public static class GcTelemetryDto {
        private long collectionCount;
        private long collectionTimeMs;
        private long memoryAllocatedBytes;

        public GcTelemetryDto() {}

        public GcTelemetryDto(long collectionCount, long collectionTimeMs, long memoryAllocatedBytes) {
            this.collectionCount = collectionCount;
            this.collectionTimeMs = collectionTimeMs;
            this.memoryAllocatedBytes = memoryAllocatedBytes;
        }

        public long getCollectionCount() { return collectionCount; }
        public void setCollectionCount(long collectionCount) { this.collectionCount = collectionCount; }
        public long getCollectionTimeMs() { return collectionTimeMs; }
        public void setCollectionTimeMs(long collectionTimeMs) { this.collectionTimeMs = collectionTimeMs; }
        public long getMemoryAllocatedBytes() { return memoryAllocatedBytes; }
        public void setMemoryAllocatedBytes(long memoryAllocatedBytes) { this.memoryAllocatedBytes = memoryAllocatedBytes; }
    }

    public static class HikariPoolTelemetryDto {
        private String poolName;
        private int activeConnections;
        private int idleConnections;
        private int totalConnections;
        private int maxPoolSize;
        private int minIdleConnections;
        private int threadsAwaitingConnection;
        private double poolSaturationPercent;
        private Long validationLatencyMs;

        public HikariPoolTelemetryDto() {}

        public String getPoolName() { return poolName; }
        public void setPoolName(String poolName) { this.poolName = poolName; }
        public int getActiveConnections() { return activeConnections; }
        public void setActiveConnections(int activeConnections) { this.activeConnections = activeConnections; }
        public int getIdleConnections() { return idleConnections; }
        public void setIdleConnections(int idleConnections) { this.idleConnections = idleConnections; }
        public int getTotalConnections() { return totalConnections; }
        public void setTotalConnections(int totalConnections) { this.totalConnections = totalConnections; }
        public int getMaxPoolSize() { return maxPoolSize; }
        public void setMaxPoolSize(int maxPoolSize) { this.maxPoolSize = maxPoolSize; }
        public int getMinIdleConnections() { return minIdleConnections; }
        public void setMinIdleConnections(int minIdleConnections) { this.minIdleConnections = minIdleConnections; }
        public int getThreadsAwaitingConnection() { return threadsAwaitingConnection; }
        public void setThreadsAwaitingConnection(int threadsAwaitingConnection) { this.threadsAwaitingConnection = threadsAwaitingConnection; }
        public double getPoolSaturationPercent() { return poolSaturationPercent; }
        public void setPoolSaturationPercent(double poolSaturationPercent) { this.poolSaturationPercent = poolSaturationPercent; }
        public Long getValidationLatencyMs() { return validationLatencyMs; }
        public void setValidationLatencyMs(Long validationLatencyMs) { this.validationLatencyMs = validationLatencyMs; }
    }

    public static class StorageTelemetryDto {
        private String name;
        private String path;
        private long totalBytes;
        private long freeBytes;
        private long usableBytes;
        private long usedBytes;
        private double usedPercent;
        private String status; // UP, DEGRADED, DOWN

        public StorageTelemetryDto() {}

        public StorageTelemetryDto(String name, String path, long totalBytes, long freeBytes, long usableBytes, long usedBytes, double usedPercent, String status) {
            this.name = name;
            this.path = path;
            this.totalBytes = totalBytes;
            this.freeBytes = freeBytes;
            this.usableBytes = usableBytes;
            this.usedBytes = usedBytes;
            this.usedPercent = usedPercent;
            this.status = status;
        }

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getPath() { return path; }
        public void setPath(String path) { this.path = path; }
        public long getTotalBytes() { return totalBytes; }
        public void setTotalBytes(long totalBytes) { this.totalBytes = totalBytes; }
        public long getFreeBytes() { return freeBytes; }
        public void setFreeBytes(long freeBytes) { this.freeBytes = freeBytes; }
        public long getUsableBytes() { return usableBytes; }
        public void setUsableBytes(long usableBytes) { this.usableBytes = usableBytes; }
        public long getUsedBytes() { return usedBytes; }
        public void setUsedBytes(long usedBytes) { this.usedBytes = usedBytes; }
        public double getUsedPercent() { return usedPercent; }
        public void setUsedPercent(double usedPercent) { this.usedPercent = usedPercent; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    public static class HttpTrafficTelemetryDto {
        private long totalRequests;
        private double qps;
        private long status2xx;
        private long status3xx;
        private long status4xx;
        private long status5xx;
        private double avgLatencyMs;
        private double maxLatencyMs;
        private double p95LatencyMs;
        private List<EndpointMetricDto> topEndpoints;

        public HttpTrafficTelemetryDto() {}

        public long getTotalRequests() { return totalRequests; }
        public void setTotalRequests(long totalRequests) { this.totalRequests = totalRequests; }
        public double getQps() { return qps; }
        public void setQps(double qps) { this.qps = qps; }
        public long getStatus2xx() { return status2xx; }
        public void setStatus2xx(long status2xx) { this.status2xx = status2xx; }
        public long getStatus3xx() { return status3xx; }
        public void setStatus3xx(long status3xx) { this.status3xx = status3xx; }
        public long getStatus4xx() { return status4xx; }
        public void setStatus4xx(long status4xx) { this.status4xx = status4xx; }
        public long getStatus5xx() { return status5xx; }
        public void setStatus5xx(long status5xx) { this.status5xx = status5xx; }
        public double getAvgLatencyMs() { return avgLatencyMs; }
        public void setAvgLatencyMs(double avgLatencyMs) { this.avgLatencyMs = avgLatencyMs; }
        public double getMaxLatencyMs() { return maxLatencyMs; }
        public void setMaxLatencyMs(double maxLatencyMs) { this.maxLatencyMs = maxLatencyMs; }
        public double getP95LatencyMs() { return p95LatencyMs; }
        public void setP95LatencyMs(double p95LatencyMs) { this.p95LatencyMs = p95LatencyMs; }
        public List<EndpointMetricDto> getTopEndpoints() { return topEndpoints; }
        public void setTopEndpoints(List<EndpointMetricDto> topEndpoints) { this.topEndpoints = topEndpoints; }
    }

    public static class EndpointMetricDto {
        private String uri;
        private String method;
        private long count;
        private double avgDurationMs;

        public EndpointMetricDto() {}

        public EndpointMetricDto(String uri, String method, long count, double avgDurationMs) {
            this.uri = uri;
            this.method = method;
            this.count = count;
            this.avgDurationMs = avgDurationMs;
        }

        public String getUri() { return uri; }
        public void setUri(String uri) { this.uri = uri; }
        public String getMethod() { return method; }
        public void setMethod(String method) { this.method = method; }
        public long getCount() { return count; }
        public void setCount(long count) { this.count = count; }
        public double getAvgDurationMs() { return avgDurationMs; }
        public void setAvgDurationMs(double avgDurationMs) { this.avgDurationMs = avgDurationMs; }
    }

    public static class TelemetryTimeseriesPoint {
        private long timestamp;
        private String timeLabel;
        private double processCpu;
        private double systemCpu;
        private double heapUsedPercent;
        private int activeConnections;
        private int liveThreads;
        private double qps;

        public TelemetryTimeseriesPoint() {}

        public TelemetryTimeseriesPoint(long timestamp, String timeLabel, double processCpu, double systemCpu, double heapUsedPercent, int activeConnections, int liveThreads, double qps) {
            this.timestamp = timestamp;
            this.timeLabel = timeLabel;
            this.processCpu = processCpu;
            this.systemCpu = systemCpu;
            this.heapUsedPercent = heapUsedPercent;
            this.activeConnections = activeConnections;
            this.liveThreads = liveThreads;
            this.qps = qps;
        }

        public long getTimestamp() { return timestamp; }
        public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
        public String getTimeLabel() { return timeLabel; }
        public void setTimeLabel(String timeLabel) { this.timeLabel = timeLabel; }
        public double getProcessCpu() { return processCpu; }
        public void setProcessCpu(double processCpu) { this.processCpu = processCpu; }
        public double getSystemCpu() { return systemCpu; }
        public void setSystemCpu(double systemCpu) { this.systemCpu = systemCpu; }
        public double getHeapUsedPercent() { return heapUsedPercent; }
        public void setHeapUsedPercent(double heapUsedPercent) { this.heapUsedPercent = heapUsedPercent; }
        public int getActiveConnections() { return activeConnections; }
        public void setActiveConnections(int activeConnections) { this.activeConnections = activeConnections; }
        public int getLiveThreads() { return liveThreads; }
        public void setLiveThreads(int liveThreads) { this.liveThreads = liveThreads; }
        public double getQps() { return qps; }
        public void setQps(double qps) { this.qps = qps; }
    }
}

