package com.openautomate.localagent.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Configuration for the standalone OpenAutomate Local Agent.
 * Enforces frozen Revision 2.6 lifecycle constants (15s heartbeat, 90s lease, 120s recovery).
 */
@Component
@ConfigurationProperties(prefix = "openautomate.local-agent")
public class LocalAgentProperties {

    public static final int FROZEN_HEARTBEAT_INTERVAL_SECONDS = 15;
    public static final int FROZEN_LEASE_TTL_SECONDS = 90;
    public static final int FROZEN_RECOVERY_WINDOW_SECONDS = 120;

    private String serverUrl = "https://egov-oam.pune.cdac.in";
    private String agentId;
    private String agentName;
    private String agentVersion = "1.0.0";
    private String protocolVersion = "1.0";
    private String pairingToken;
    private String credentialStoreMode = "AUTO";
    private String encryptedStorePassphrase;
    private String stateDirectory;
    private String stagingDirectory;

    private long pollIntervalMs = 2000L;
    private int heartbeatIntervalSeconds = FROZEN_HEARTBEAT_INTERVAL_SECONDS;
    private int leaseTtlSeconds = FROZEN_LEASE_TTL_SECONDS;
    private int recoveryWindowSeconds = FROZEN_RECOVERY_WINDOW_SECONDS;
    private int maxConcurrency = 1;
    private boolean headless = false;
    private String browserChannel;
    private String browserExecutablePath;
    private boolean autoInstallBrowsers = true;

    private long connectTimeoutMs = 10000L;
    private long requestTimeoutMs = 30000L;
    private int maxTransientRetries = 3;

    // Preserved Section 14 defaults (do not tighten)
    private boolean allowLoopback = true;
    private boolean allowPrivateNetworks = true;

    // Local zero-TCP IPC server for Desktop GUI management
    private boolean ipcEnabled = true;

    // TLS trust configuration (OS native truststores are always included automatically)
    private boolean allowSelfSignedTls = false;
    private String customCaCertPath;

    @PostConstruct
    public void validate() {
        if (serverUrl == null || serverUrl.isBlank()) {
            throw new IllegalStateException("openautomate.local-agent.server-url must not be blank");
        }
        URI uri;
        try {
            uri = URI.create(serverUrl.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Invalid Control Plane serverUrl: " + serverUrl, e);
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
            throw new IllegalStateException("serverUrl must use http or https scheme: " + serverUrl);
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalStateException("serverUrl must include a valid host: " + serverUrl);
        }
        if (heartbeatIntervalSeconds != FROZEN_HEARTBEAT_INTERVAL_SECONDS) {
            throw new IllegalStateException(
                    "Frozen Revision 2.6 invariant violated: heartbeatIntervalSeconds must be "
                            + FROZEN_HEARTBEAT_INTERVAL_SECONDS);
        }
        if (leaseTtlSeconds != FROZEN_LEASE_TTL_SECONDS) {
            throw new IllegalStateException(
                    "Frozen Revision 2.6 invariant violated: leaseTtlSeconds must be "
                            + FROZEN_LEASE_TTL_SECONDS);
        }
        if (recoveryWindowSeconds != FROZEN_RECOVERY_WINDOW_SECONDS) {
            throw new IllegalStateException(
                    "Frozen Revision 2.6 invariant violated: recoveryWindowSeconds must be "
                            + FROZEN_RECOVERY_WINDOW_SECONDS);
        }
        if (pollIntervalMs < 500L) {
            throw new IllegalStateException("pollIntervalMs must be >= 500ms");
        }
        if (maxConcurrency < 1 || maxConcurrency > 4) {
            throw new IllegalStateException("maxConcurrency must be between 1 and 4");
        }
    }

    public Path resolveStateDirectory() {
        if (stateDirectory != null && !stateDirectory.isBlank()) {
            return Paths.get(stateDirectory.trim()).toAbsolutePath().normalize();
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                return Paths.get(localAppData, "OpenAutomate", "LocalAgent").toAbsolutePath().normalize();
            }
        }
        String userHome = System.getProperty("user.home", ".");
        return Paths.get(userHome, ".openautomate-local-agent").toAbsolutePath().normalize();
    }

    public Path resolveStagingDirectory() {
        if (stagingDirectory != null && !stagingDirectory.isBlank()) {
            return Paths.get(stagingDirectory.trim()).toAbsolutePath().normalize();
        }
        return resolveStateDirectory().resolve("staging");
    }

    public String getServerUrl() {
        return serverUrl != null ? serverUrl.replaceAll("/+$", "") : "";
    }

    public void setServerUrl(String serverUrl) {
        this.serverUrl = serverUrl;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getAgentName() {
        return agentName;
    }

    public void setAgentName(String agentName) {
        this.agentName = agentName;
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

    public String getPairingToken() {
        return pairingToken;
    }

    public void setPairingToken(String pairingToken) {
        this.pairingToken = pairingToken;
    }

    public String getCredentialStoreMode() {
        return credentialStoreMode;
    }

    public void setCredentialStoreMode(String credentialStoreMode) {
        this.credentialStoreMode = credentialStoreMode;
    }

    public String getEncryptedStorePassphrase() {
        return encryptedStorePassphrase;
    }

    public void setEncryptedStorePassphrase(String encryptedStorePassphrase) {
        this.encryptedStorePassphrase = encryptedStorePassphrase;
    }

    public String getStateDirectory() {
        return stateDirectory;
    }

    public void setStateDirectory(String stateDirectory) {
        this.stateDirectory = stateDirectory;
    }

    public String getStagingDirectory() {
        return stagingDirectory;
    }

    public void setStagingDirectory(String stagingDirectory) {
        this.stagingDirectory = stagingDirectory;
    }

    public long getPollIntervalMs() {
        return pollIntervalMs;
    }

    public void setPollIntervalMs(long pollIntervalMs) {
        this.pollIntervalMs = pollIntervalMs;
    }

    public int getHeartbeatIntervalSeconds() {
        return heartbeatIntervalSeconds;
    }

    public void setHeartbeatIntervalSeconds(int heartbeatIntervalSeconds) {
        this.heartbeatIntervalSeconds = heartbeatIntervalSeconds;
    }

    public int getLeaseTtlSeconds() {
        return leaseTtlSeconds;
    }

    public void setLeaseTtlSeconds(int leaseTtlSeconds) {
        this.leaseTtlSeconds = leaseTtlSeconds;
    }

    public int getRecoveryWindowSeconds() {
        return recoveryWindowSeconds;
    }

    public void setRecoveryWindowSeconds(int recoveryWindowSeconds) {
        this.recoveryWindowSeconds = recoveryWindowSeconds;
    }

    public int getMaxConcurrency() {
        return maxConcurrency;
    }

    public void setMaxConcurrency(int maxConcurrency) {
        this.maxConcurrency = maxConcurrency;
    }

    public boolean isHeadless() {
        return headless;
    }

    public void setHeadless(boolean headless) {
        this.headless = headless;
    }

    public String getBrowserChannel() {
        return browserChannel;
    }

    public void setBrowserChannel(String browserChannel) {
        this.browserChannel = browserChannel;
    }

    public String getBrowserExecutablePath() {
        return browserExecutablePath;
    }

    public void setBrowserExecutablePath(String browserExecutablePath) {
        this.browserExecutablePath = browserExecutablePath;
    }

    public long getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(long connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public long getRequestTimeoutMs() {
        return requestTimeoutMs;
    }

    public void setRequestTimeoutMs(long requestTimeoutMs) {
        this.requestTimeoutMs = requestTimeoutMs;
    }

    public int getMaxTransientRetries() {
        return maxTransientRetries;
    }

    public void setMaxTransientRetries(int maxTransientRetries) {
        this.maxTransientRetries = maxTransientRetries;
    }

    public boolean isAllowLoopback() {
        return allowLoopback;
    }

    public void setAllowLoopback(boolean allowLoopback) {
        this.allowLoopback = allowLoopback;
    }

    public boolean isAllowPrivateNetworks() {
        return allowPrivateNetworks;
    }

    public void setAllowPrivateNetworks(boolean allowPrivateNetworks) {
        this.allowPrivateNetworks = allowPrivateNetworks;
    }

    public boolean isAutoInstallBrowsers() {
        return autoInstallBrowsers;
    }

    public void setAutoInstallBrowsers(boolean autoInstallBrowsers) {
        this.autoInstallBrowsers = autoInstallBrowsers;
    }

    public boolean isIpcEnabled() {
        return ipcEnabled;
    }

    public void setIpcEnabled(boolean ipcEnabled) {
        this.ipcEnabled = ipcEnabled;
    }

    public boolean isAllowSelfSignedTls() {
        return allowSelfSignedTls;
    }

    public void setAllowSelfSignedTls(boolean allowSelfSignedTls) {
        this.allowSelfSignedTls = allowSelfSignedTls;
    }

    public String getCustomCaCertPath() {
        return customCaCertPath;
    }

    public void setCustomCaCertPath(String customCaCertPath) {
        this.customCaCertPath = customCaCertPath;
    }
}
