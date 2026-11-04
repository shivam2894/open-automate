package com.openautomate.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "openautomate")
public class OpenAutomateProperties {

    /**
     * Master base directory for single-node volume-mounted deployments.
     * All operational subdirectories (data, workspaces, artifacts, logs, playwright-browsers)
     * are strictly and immutably derived under this base directory.
     */
    private String baseDir = "";

    private String dataDir = "";
    private String defaultWorkspace = "";
    private List<String> allowedWorkspaces = new ArrayList<>();
    private String playwrightBrowsersPath = "";

    public OpenAutomateProperties() {
        if (this.storage != null) {
            this.storage.setParent(this);
        }
        if (this.logging != null) {
            this.logging.setParent(this);
        }
    }

    @PostConstruct
    public void init() {
        if (this.storage != null) {
            this.storage.setParent(this);
        }
        if (this.logging != null) {
            this.logging.setParent(this);
        }
        configurePlaywrightBrowsersPathIfUnset();
    }

    public void configurePlaywrightBrowsersPathIfUnset() {
        String currentPlaywrightPath = System.getProperty("playwright.browsers.path");
        String configuredPath = getPlaywrightBrowsersPath();

        if (!configuredPath.isEmpty()) {
            if (currentPlaywrightPath == null || currentPlaywrightPath.isBlank()) {
                Path pwBrowsers = Paths.get(configuredPath).toAbsolutePath().normalize();
                System.setProperty("playwright.browsers.path", pwBrowsers.toString());
            }
        } else if (baseDir != null && !baseDir.trim().isEmpty()) {
            if (currentPlaywrightPath == null || currentPlaywrightPath.isBlank()) {
                Path pwBrowsers = Paths.get(baseDir.trim(), "playwright-browsers").toAbsolutePath().normalize();
                System.setProperty("playwright.browsers.path", pwBrowsers.toString());
            }
        }
    }

    public String getBaseDir() {
        if (baseDir != null && !baseDir.trim().isEmpty()) {
            return baseDir.trim();
        }
        return Paths.get(System.getProperty("user.home"), ".openautomate").toString();
    }

    public void setBaseDir(String baseDir) {
        this.baseDir = baseDir;
        if (this.storage != null) {
            this.storage.setParent(this);
        }
        if (this.logging != null) {
            this.logging.setParent(this);
        }
        configurePlaywrightBrowsersPathIfUnset();
    }

    public Path getBaseDirPath() {
        return Paths.get(getBaseDir()).toAbsolutePath().normalize();
    }

    public String getDataDir() {
        if (dataDir != null && !dataDir.trim().isEmpty()) {
            return dataDir.trim();
        }
        return getDataDirPath().toString();
    }

    public void setDataDir(String dataDir) {
        this.dataDir = dataDir;
    }

    public Path getDataDirPath() {
        if (dataDir != null && !dataDir.trim().isEmpty()) {
            return Paths.get(dataDir.trim()).toAbsolutePath().normalize();
        }
        return getBaseDirPath().resolve("data").normalize();
    }

    public String getDefaultWorkspace() {
        if (defaultWorkspace != null && !defaultWorkspace.trim().isEmpty()) {
            return defaultWorkspace.trim();
        }
        return getDefaultWorkspacePath().toString();
    }

    public void setDefaultWorkspace(String defaultWorkspace) {
        this.defaultWorkspace = defaultWorkspace;
    }

    public Path getDefaultWorkspacePath() {
        if (defaultWorkspace != null && !defaultWorkspace.trim().isEmpty()) {
            return Paths.get(defaultWorkspace.trim()).toAbsolutePath().normalize();
        }
        return getBaseDirPath().resolve("workspaces").normalize();
    }

    public List<String> getAllowedWorkspaces() {
        if (allowedWorkspaces != null && !allowedWorkspaces.isEmpty()) {
            List<String> filtered = allowedWorkspaces.stream()
                    .filter(s -> s != null && !s.trim().isEmpty())
                    .map(String::trim)
                    .toList();
            if (!filtered.isEmpty()) {
                return filtered;
            }
        }
        return List.of(getDefaultWorkspacePath().toString());
    }

    public void setAllowedWorkspaces(List<String> allowedWorkspaces) {
        this.allowedWorkspaces = allowedWorkspaces;
    }

    public String getPlaywrightBrowsersPath() {
        if (playwrightBrowsersPath != null && !playwrightBrowsersPath.trim().isEmpty()) {
            return playwrightBrowsersPath.trim();
        }
        return getBaseDirPath().resolve("playwright-browsers").toString();
    }

    public void setPlaywrightBrowsersPath(String playwrightBrowsersPath) {
        this.playwrightBrowsersPath = playwrightBrowsersPath;
        configurePlaywrightBrowsersPathIfUnset();
    }

    /**
     * Storage mode for execution evidence artifacts:
     * - LOCAL: Local project workspace containment under <projectPath>/reports/executions/
     * - CENTRALIZED: External centralized storage under <configuredStorageRoot>/<projectId>/executions/
     */
    public enum StorageMode {
        LOCAL,
        CENTRALIZED
    }

    /**
     * Storage properties for persistent local filesystem artifacts.
     */
    private StorageProperties storage = new StorageProperties(this);

    public StorageProperties getStorage() {
        if (storage != null && storage.parent == null) {
            storage.setParent(this);
        }
        return storage;
    }

    public void setStorage(StorageProperties storage) {
        this.storage = storage != null ? storage : new StorageProperties(this);
        this.storage.setParent(this);
    }

    public static class StorageProperties {
        private StorageMode mode = null;
        private String artifactsDir = "";
        private OpenAutomateProperties parent;

        public StorageProperties() {}

        public StorageProperties(OpenAutomateProperties parent) {
            this.parent = parent;
        }

        public void setParent(OpenAutomateProperties parent) {
            this.parent = parent;
        }

        public StorageMode getMode() {
            return mode;
        }

        public void setMode(StorageMode mode) {
            this.mode = mode;
        }

        public String getArtifactsDir() {
            if (artifactsDir != null && !artifactsDir.trim().isEmpty()) {
                return artifactsDir.trim();
            }
            if (parent != null) {
                return parent.getBaseDirPath().resolve("artifacts").toString();
            }
            return Paths.get(System.getProperty("user.home"), ".openautomate", "artifacts").toString();
        }

        public void setArtifactsDir(String artifactsDir) {
            this.artifactsDir = artifactsDir;
        }

        public boolean isCentralizedMode() {
            if (mode != null) {
                return mode == StorageMode.CENTRALIZED;
            }
            return true;
        }

        public Path getArtifactsDirPath() {
            return Paths.get(getArtifactsDir()).toAbsolutePath().normalize();
        }
    }

    /**
     * Execution properties for Stage 9 multi-worker parallel execution and concurrency bounding.
     */
    private ExecutionProperties execution = new ExecutionProperties();

    public ExecutionProperties getExecution() {
        return execution;
    }

    public void setExecution(ExecutionProperties execution) {
        this.execution = execution != null ? execution : new ExecutionProperties();
    }

    public static class ExecutionProperties {
        private int maxGlobalWorkers = 16;
        private int maxProjectWorkers = 8;
        private int leaseTtlSeconds = 300; // 5-minute TTL
        private long heartbeatIntervalMs = 20000; // 20-second heartbeat
        private long recoveryIntervalMs = 30000; // 30-second recovery sweep

        public int getMaxGlobalWorkers() {
            return maxGlobalWorkers;
        }

        public void setMaxGlobalWorkers(int maxGlobalWorkers) {
            this.maxGlobalWorkers = Math.max(2, maxGlobalWorkers);
        }

        public int getMaxProjectWorkers() {
            return maxProjectWorkers;
        }

        public void setMaxProjectWorkers(int maxProjectWorkers) {
            this.maxProjectWorkers = Math.max(1, maxProjectWorkers);
        }

        public int getLeaseTtlSeconds() {
            return leaseTtlSeconds;
        }

        public void setLeaseTtlSeconds(int leaseTtlSeconds) {
            this.leaseTtlSeconds = Math.max(10, leaseTtlSeconds);
        }

        public long getHeartbeatIntervalMs() {
            return heartbeatIntervalMs;
        }

        public void setHeartbeatIntervalMs(long heartbeatIntervalMs) {
            this.heartbeatIntervalMs = Math.max(1000, heartbeatIntervalMs);
        }

        public long getRecoveryIntervalMs() {
            return recoveryIntervalMs;
        }

        public void setRecoveryIntervalMs(long recoveryIntervalMs) {
            this.recoveryIntervalMs = Math.max(1000, recoveryIntervalMs);
        }
    }

    private ScheduleProperties schedule = new ScheduleProperties();

    public ScheduleProperties getSchedule() {
        return schedule;
    }

    public void setSchedule(ScheduleProperties schedule) {
        this.schedule = schedule;
    }

    public static class ScheduleProperties {
        private boolean enabled = true;
        private long pollIntervalMs = 5000;
        private int threadPoolSize = 4;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public long getPollIntervalMs() {
            return pollIntervalMs;
        }

        public void setPollIntervalMs(long pollIntervalMs) {
            this.pollIntervalMs = Math.max(1000, pollIntervalMs);
        }

        public int getThreadPoolSize() {
            return threadPoolSize;
        }

        public void setThreadPoolSize(int threadPoolSize) {
            this.threadPoolSize = Math.max(1, threadPoolSize);
        }
    }

    /**
     * Logging properties for enterprise file logging, node identification, and rolling policies.
     */
    private LoggingProperties logging = new LoggingProperties(this);

    /**
     * Clustered coordination and node identity properties.
     */
    private ClusterProperties cluster = new ClusterProperties();

    public ClusterProperties getCluster() {
        return cluster;
    }

    public void setCluster(ClusterProperties cluster) {
        this.cluster = cluster != null ? cluster : new ClusterProperties();
    }

    public static class ClusterProperties {
        private String nodeId;
        private long heartbeatIntervalMs = 10000L;
        private long retentionDays = 7L;
        private boolean leaderElectionEnabled = true;
        private long standbyPollIntervalMs = 5000L;
        private long keepaliveProbeIntervalMs = 2000L;
        private int keepaliveValidationTimeoutSeconds = 2;
        private long failClosedTimeoutSeconds = 5L;

        public String getNodeId() {
            return nodeId;
        }

        public void setNodeId(String nodeId) {
            this.nodeId = nodeId;
        }

        public long getHeartbeatIntervalMs() {
            return heartbeatIntervalMs;
        }

        public void setHeartbeatIntervalMs(long heartbeatIntervalMs) {
            this.heartbeatIntervalMs = heartbeatIntervalMs;
        }

        public long getRetentionDays() {
            return retentionDays;
        }

        public void setRetentionDays(long retentionDays) {
            this.retentionDays = retentionDays;
        }

        public boolean isLeaderElectionEnabled() {
            return leaderElectionEnabled;
        }

        public void setLeaderElectionEnabled(boolean leaderElectionEnabled) {
            this.leaderElectionEnabled = leaderElectionEnabled;
        }

        public long getStandbyPollIntervalMs() {
            return standbyPollIntervalMs;
        }

        public void setStandbyPollIntervalMs(long standbyPollIntervalMs) {
            this.standbyPollIntervalMs = standbyPollIntervalMs;
        }

        public long getKeepaliveProbeIntervalMs() {
            return keepaliveProbeIntervalMs;
        }

        public void setKeepaliveProbeIntervalMs(long keepaliveProbeIntervalMs) {
            this.keepaliveProbeIntervalMs = keepaliveProbeIntervalMs;
        }

        public int getKeepaliveValidationTimeoutSeconds() {
            return keepaliveValidationTimeoutSeconds;
        }

        public void setKeepaliveValidationTimeoutSeconds(int keepaliveValidationTimeoutSeconds) {
            this.keepaliveValidationTimeoutSeconds = keepaliveValidationTimeoutSeconds;
        }

        public long getFailClosedTimeoutSeconds() {
            return failClosedTimeoutSeconds;
        }

        public void setFailClosedTimeoutSeconds(long failClosedTimeoutSeconds) {
            this.failClosedTimeoutSeconds = failClosedTimeoutSeconds;
        }
    }

    public LoggingProperties getLogging() {
        if (logging != null && logging.parent == null) {
            logging.setParent(this);
        }
        return logging;
    }

    public void setLogging(LoggingProperties logging) {
        this.logging = logging != null ? logging : new LoggingProperties(this);
        this.logging.setParent(this);
    }

    public static class LoggingProperties {
        private String dir = "";
        private String nodeId = "node-1";
        private String maxFileSize = "50MB";
        private String maxHistory = "30d";
        private String totalSizeCap = "2GB";
        private OpenAutomateProperties parent;

        public LoggingProperties() {}

        public LoggingProperties(OpenAutomateProperties parent) {
            this.parent = parent;
        }

        public void setParent(OpenAutomateProperties parent) {
            this.parent = parent;
        }

        public String getDir() {
            if (dir != null && !dir.trim().isEmpty()) {
                return dir.trim();
            }
            if (parent != null) {
                return parent.getBaseDirPath().resolve("logs").toString();
            }
            return Paths.get(System.getProperty("user.home"), ".openautomate", "logs").toString();
        }

        public void setDir(String dir) {
            this.dir = dir;
        }

        public String getNodeId() {
            return nodeId;
        }

        public void setNodeId(String nodeId) {
            this.nodeId = nodeId;
        }

        public String getMaxFileSize() {
            return maxFileSize;
        }

        public void setMaxFileSize(String maxFileSize) {
            this.maxFileSize = maxFileSize;
        }

        public String getMaxHistory() {
            return maxHistory;
        }

        public void setMaxHistory(String maxHistory) {
            this.maxHistory = maxHistory;
        }

        public String getTotalSizeCap() {
            return totalSizeCap;
        }

        public void setTotalSizeCap(String totalSizeCap) {
            this.totalSizeCap = totalSizeCap;
        }

        public Path getLogDirPath(String defaultDataDir) {
            String effectiveDir = getDir();
            if (effectiveDir != null && !effectiveDir.trim().isEmpty()) {
                return Paths.get(effectiveDir.trim()).toAbsolutePath().normalize();
            }
            return Paths.get(defaultDataDir, "logs").toAbsolutePath().normalize();
        }
    }

    private ExtensionProperties extension = new ExtensionProperties();

    public ExtensionProperties getExtension() {
        return extension;
    }

    public void setExtension(ExtensionProperties extension) {
        this.extension = extension != null ? extension : new ExtensionProperties();
    }

    public static class ExtensionProperties {
        private String zipPath = "";
        private String artifactPath = "";

        public String getZipPath() {
            if (zipPath != null && !zipPath.trim().isEmpty()) {
                return zipPath.trim();
            }
            return artifactPath != null ? artifactPath.trim() : "";
        }

        public void setZipPath(String zipPath) {
            this.zipPath = zipPath;
        }

        public String getArtifactPath() {
            return getZipPath();
        }

        public void setArtifactPath(String artifactPath) {
            this.artifactPath = artifactPath;
        }
    }

    private GridProperties grid = new GridProperties();

    public GridProperties getGrid() {
        return grid;
    }

    public void setGrid(GridProperties grid) {
        this.grid = grid != null ? grid : new GridProperties();
    }

    public static class GridProperties {
        private boolean enabled = true;
        private String bootstrapToken = "";
        private int sessionTokenTtlSeconds = 30;
        private int heartbeatIntervalSeconds = 5;
        private int workerOfflineThresholdSeconds = 15;
        private long maxTraceSizeBytes = 100 * 1024 * 1024L;
        private long maxScreenshotSizeBytes = 10 * 1024 * 1024L;
        private long maxConsoleLogSizeBytes = 10 * 1024 * 1024L;
        private int uploadGracePeriodSeconds = 300;
        private int maxConcurrentUploadsPerWorker = 2;
        private long recoveryIntervalMs = 10000;
        private int recoveryBatchSize = 50;
        private int leaseGracePeriodSeconds = 0;
        private int maxRetryAttempts = 3;
        private int tempArtifactRetentionMinutes = 60;
        private int workerPruneRetentionDays = 7;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getBootstrapToken() {
            return bootstrapToken != null ? bootstrapToken.trim() : "";
        }

        public void setBootstrapToken(String bootstrapToken) {
            this.bootstrapToken = bootstrapToken;
        }

        public int getSessionTokenTtlSeconds() {
            return sessionTokenTtlSeconds;
        }

        public void setSessionTokenTtlSeconds(int sessionTokenTtlSeconds) {
            this.sessionTokenTtlSeconds = sessionTokenTtlSeconds;
        }

        public int getHeartbeatIntervalSeconds() {
            return heartbeatIntervalSeconds;
        }

        public void setHeartbeatIntervalSeconds(int heartbeatIntervalSeconds) {
            this.heartbeatIntervalSeconds = heartbeatIntervalSeconds;
        }

        public int getWorkerOfflineThresholdSeconds() {
            return workerOfflineThresholdSeconds;
        }

        public void setWorkerOfflineThresholdSeconds(int workerOfflineThresholdSeconds) {
            this.workerOfflineThresholdSeconds = workerOfflineThresholdSeconds;
        }

        public long getMaxTraceSizeBytes() {
            return maxTraceSizeBytes;
        }

        public void setMaxTraceSizeBytes(long maxTraceSizeBytes) {
            this.maxTraceSizeBytes = maxTraceSizeBytes;
        }

        public long getMaxScreenshotSizeBytes() {
            return maxScreenshotSizeBytes;
        }

        public void setMaxScreenshotSizeBytes(long maxScreenshotSizeBytes) {
            this.maxScreenshotSizeBytes = maxScreenshotSizeBytes;
        }

        public long getMaxConsoleLogSizeBytes() {
            return maxConsoleLogSizeBytes;
        }

        public void setMaxConsoleLogSizeBytes(long maxConsoleLogSizeBytes) {
            this.maxConsoleLogSizeBytes = maxConsoleLogSizeBytes;
        }

        public int getUploadGracePeriodSeconds() {
            return uploadGracePeriodSeconds;
        }

        public void setUploadGracePeriodSeconds(int uploadGracePeriodSeconds) {
            this.uploadGracePeriodSeconds = uploadGracePeriodSeconds;
        }

        public int getMaxConcurrentUploadsPerWorker() {
            return maxConcurrentUploadsPerWorker;
        }

        public void setMaxConcurrentUploadsPerWorker(int maxConcurrentUploadsPerWorker) {
            this.maxConcurrentUploadsPerWorker = maxConcurrentUploadsPerWorker;
        }

        public long getRecoveryIntervalMs() {
            return recoveryIntervalMs;
        }

        public void setRecoveryIntervalMs(long recoveryIntervalMs) {
            this.recoveryIntervalMs = Math.max(500, recoveryIntervalMs);
        }

        public int getRecoveryBatchSize() {
            return recoveryBatchSize;
        }

        public void setRecoveryBatchSize(int recoveryBatchSize) {
            this.recoveryBatchSize = Math.max(1, recoveryBatchSize);
        }

        public int getLeaseGracePeriodSeconds() {
            return leaseGracePeriodSeconds;
        }

        public void setLeaseGracePeriodSeconds(int leaseGracePeriodSeconds) {
            this.leaseGracePeriodSeconds = Math.max(0, leaseGracePeriodSeconds);
        }

        public int getMaxRetryAttempts() {
            return maxRetryAttempts;
        }

        public void setMaxRetryAttempts(int maxRetryAttempts) {
            this.maxRetryAttempts = Math.max(1, maxRetryAttempts);
        }

        public int getTempArtifactRetentionMinutes() {
            return tempArtifactRetentionMinutes;
        }

        public void setTempArtifactRetentionMinutes(int tempArtifactRetentionMinutes) {
            this.tempArtifactRetentionMinutes = Math.max(1, tempArtifactRetentionMinutes);
        }

        public int getWorkerPruneRetentionDays() {
            return workerPruneRetentionDays;
        }

        public void setWorkerPruneRetentionDays(int workerPruneRetentionDays) {
            this.workerPruneRetentionDays = Math.max(1, workerPruneRetentionDays);
        }
    }
}

