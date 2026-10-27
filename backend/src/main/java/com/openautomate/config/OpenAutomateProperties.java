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
     * When configured (e.g. /mnt/openautomate or via OPENAUTOMATE_BASE_DIR),
     * dataDir, workspaces, artifacts (CENTRALIZED mode), logs, and playwright-browsers
     * are automatically derived under this base directory unless explicitly overridden.
     */
    private String baseDir = "";

    /**
     * Directory where application data (e.g. projects-registry.json) is persisted.
     */
    private String dataDir = "";

    /**
     * Default parent directory for creating new projects.
     */
    private String defaultWorkspace = "";

    /**
     * Optional whitelist of allowed root directories for project creation.
     * If empty, project creation defaults to the default workspace under baseDir or user home.
     */
    private List<String> allowedWorkspaces = new ArrayList<>();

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
        if (baseDir != null && !baseDir.trim().isEmpty()) {
            String currentPlaywrightPath = System.getProperty("playwright.browsers.path");
            String envPlaywrightPath = System.getenv("PLAYWRIGHT_BROWSERS_PATH");
            if ((currentPlaywrightPath == null || currentPlaywrightPath.isBlank())
                    && (envPlaywrightPath == null || envPlaywrightPath.isBlank())) {
                Path pwBrowsers = Paths.get(baseDir.trim(), "playwright-browsers").toAbsolutePath().normalize();
                System.setProperty("playwright.browsers.path", pwBrowsers.toString());
            }
        }
    }

    public String getBaseDir() {
        return baseDir != null ? baseDir.trim() : "";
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
        String effective = getBaseDir();
        return !effective.isEmpty() ? Paths.get(effective).toAbsolutePath().normalize() : null;
    }

    public String getDataDir() {
        if (dataDir != null && !dataDir.trim().isEmpty()) {
            return dataDir.trim();
        }
        String base = getBaseDir();
        if (!base.isEmpty()) {
            return Paths.get(base, "data").toString();
        }
        return Paths.get(System.getProperty("user.home"), ".openautomate").toString();
    }

    public void setDataDir(String dataDir) {
        this.dataDir = dataDir;
    }

    public String getDefaultWorkspace() {
        if (defaultWorkspace != null && !defaultWorkspace.trim().isEmpty()) {
            return defaultWorkspace.trim();
        }
        String base = getBaseDir();
        if (!base.isEmpty()) {
            return Paths.get(base, "workspaces").toString();
        }
        return Paths.get(System.getProperty("user.home"), "openautomate-workspace").toString();
    }

    public void setDefaultWorkspace(String defaultWorkspace) {
        this.defaultWorkspace = defaultWorkspace;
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
        String base = getBaseDir();
        if (!base.isEmpty()) {
            return List.of(getDefaultWorkspacePath().toString());
        }
        return List.of(
                Paths.get(System.getProperty("user.home"), "openautomate-workspace").toString(),
                Paths.get(System.getProperty("user.home"), "Desktop", "openautomate-workspace").toString()
        );
    }

    public void setAllowedWorkspaces(List<String> allowedWorkspaces) {
        this.allowedWorkspaces = allowedWorkspaces;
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
            if (parent != null && !parent.getBaseDir().isEmpty()) {
                return Paths.get(parent.getBaseDir(), "artifacts").toString();
            }
            return "";
        }

        public void setArtifactsDir(String artifactsDir) {
            this.artifactsDir = artifactsDir;
        }

        public boolean isCentralizedMode() {
            if (mode != null) {
                return mode == StorageMode.CENTRALIZED;
            }
            String effectiveDir = getArtifactsDir();
            return effectiveDir != null && !effectiveDir.trim().isEmpty();
        }

        public Path getArtifactsDirPath() {
            String effectiveDir = getArtifactsDir();
            if (effectiveDir == null || effectiveDir.trim().isEmpty()) {
                return Paths.get(System.getProperty("user.home"), ".openautomate", "artifacts").normalize();
            }
            return Paths.get(effectiveDir.trim()).toAbsolutePath().normalize();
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
            if (parent != null && !parent.getBaseDir().isEmpty()) {
                return Paths.get(parent.getBaseDir(), "logs").toString();
            }
            return "";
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

    public Path getDataDirPath() {
        return Paths.get(getDataDir()).toAbsolutePath().normalize();
    }

    public Path getDefaultWorkspacePath() {
        return Paths.get(getDefaultWorkspace()).toAbsolutePath().normalize();
    }
}

