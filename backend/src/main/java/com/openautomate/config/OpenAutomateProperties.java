package com.openautomate.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "openautomate")
public class OpenAutomateProperties {

    /**
     * Directory where application data (e.g. projects-registry.json) is persisted.
     */
    private String dataDir = System.getProperty("user.home") + "/.openautomate";

    /**
     * Default parent directory for creating new projects.
     */
    private String defaultWorkspace = System.getProperty("user.home") + "/openautomate-workspace";

    /**
     * Optional whitelist of allowed root directories for project creation.
     * If empty, project creation must still be within a valid, writable path.
     */
    private List<String> allowedWorkspaces = new ArrayList<>();

    public String getDataDir() {
        return dataDir;
    }

    public void setDataDir(String dataDir) {
        this.dataDir = dataDir;
    }

    public String getDefaultWorkspace() {
        return defaultWorkspace;
    }

    public void setDefaultWorkspace(String defaultWorkspace) {
        this.defaultWorkspace = defaultWorkspace;
    }

    public List<String> getAllowedWorkspaces() {
        return allowedWorkspaces;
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
    private StorageProperties storage = new StorageProperties();

    public StorageProperties getStorage() {
        return storage;
    }

    public void setStorage(StorageProperties storage) {
        this.storage = storage;
    }

    public static class StorageProperties {
        private StorageMode mode = null;
        private String artifactsDir = "";

        public StorageMode getMode() {
            return mode;
        }

        public void setMode(StorageMode mode) {
            this.mode = mode;
        }

        public String getArtifactsDir() {
            return artifactsDir;
        }

        public void setArtifactsDir(String artifactsDir) {
            this.artifactsDir = artifactsDir;
        }

        public boolean isCentralizedMode() {
            if (mode != null) {
                return mode == StorageMode.CENTRALIZED;
            }
            return artifactsDir != null && !artifactsDir.trim().isEmpty();
        }

        public Path getArtifactsDirPath() {
            if (artifactsDir == null || artifactsDir.trim().isEmpty()) {
                return Paths.get(System.getProperty("user.home"), ".openautomate", "artifacts").normalize();
            }
            return Paths.get(artifactsDir.trim()).toAbsolutePath().normalize();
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

    public Path getDataDirPath() {
        return Paths.get(dataDir).toAbsolutePath().normalize();
    }

    public Path getDefaultWorkspacePath() {
        return Paths.get(defaultWorkspace).toAbsolutePath().normalize();
    }
}
