package com.openautomate.worker.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.UUID;

/**
 * Authoritative configuration properties for the standalone OpenAutomate Grid
 * Worker.
 * Bound to prefix {@code openautomate.worker}.
 */
@ConfigurationProperties(prefix = "openautomate.worker")
@Validated
public class WorkerProperties {

    /**
     * Unique identifier for this worker instance. If omitted or blank, an
     * identifier
     * will be derived from hostname and a persistent random UUID suffix.
     */
    private String workerId;

    /**
     * Base URL of the OpenAutomate Control Plane (e.g.
     * https://egov-oam.pune.cdac.in or http://localhost:8080).
     */
    private String controlPlaneUrl = "http://localhost:8080";

    /**
     * Bootstrap token (owk_boot_...) used to authenticate against the Control
     * Plane.
     */
    private String bootstrapToken;

    /**
     * Maximum number of concurrent test execution sessions this worker can execute.
     */
    @Min(1)
    @Max(64)
    private int maxConcurrency = 2;

    /**
     * Whether the worker should remain running in a waiting state after successful
     * handshake.
     * Set to false for one-shot validation checks and automated integration tests.
     */
    private boolean keepAlive = true;

    /**
     * HTTP network timeout settings.
     */
    private HttpProperties http = new HttpProperties();

    /**
     * Retry and backoff settings for network calls.
     */
    private RetryProperties retry = new RetryProperties();

    /**
     * TLS/SSL certificate trust and keystore settings.
     */
    private TlsProperties tls = new TlsProperties();

    /**
     * Artifact capture and streaming settings.
     */
    private ArtifactProperties artifacts = new ArtifactProperties();

    /**
     * Custom labels advertised by this worker for execution dispatch targeting.
     */
    private java.util.List<String> labels = new java.util.ArrayList<>();

    /**
     * Heartbeat reporting interval in seconds.
     */
    private int heartbeatIntervalSeconds = 5;

    /**
     * Assignment polling interval in seconds.
     */
    private int pollIntervalSeconds = 2;

    /**
     * Whether assignment polling is enabled.
     */
    private boolean pollEnabled = true;

    /**
     * Local container health-probe heartbeat file written atomically after registration
     * and refreshed strictly on acknowledged Control Plane heartbeats.
     */
    private String heartbeatFilePath = "/tmp/worker-heartbeat.alive";

    public int getPollIntervalSeconds() {
        return pollIntervalSeconds;
    }

    public void setPollIntervalSeconds(int pollIntervalSeconds) {
        this.pollIntervalSeconds = pollIntervalSeconds;
    }

    public boolean isPollEnabled() {
        return pollEnabled;
    }

    public void setPollEnabled(boolean pollEnabled) {
        this.pollEnabled = pollEnabled;
    }

    public String getHeartbeatFilePath() {
        return heartbeatFilePath;
    }

    public void setHeartbeatFilePath(String heartbeatFilePath) {
        this.heartbeatFilePath = (heartbeatFilePath != null && !heartbeatFilePath.isBlank())
                ? heartbeatFilePath.trim()
                : null;
    }

    public WorkerProperties() {
        this.workerId = generateDefaultWorkerId();
    }

    private static String generateDefaultWorkerId() {
        try {
            String host = InetAddress.getLocalHost().getHostName();
            if (host != null && !host.isBlank()) {
                return "worker-" + host.toLowerCase().replaceAll("[^a-z0-9-]", "-") + "-"
                        + UUID.randomUUID().toString().substring(0, 8);
            }
        } catch (UnknownHostException ignored) {
            // Fallback to pure UUID
        }
        return "worker-" + UUID.randomUUID().toString().substring(0, 12);
    }

    public String getWorkerId() {
        return workerId;
    }

    public void setWorkerId(String workerId) {
        if (workerId != null && !workerId.isBlank()) {
            this.workerId = workerId.trim();
        }
    }

    public String getControlPlaneUrl() {
        return controlPlaneUrl;
    }

    public void setControlPlaneUrl(String controlPlaneUrl) {
        if (controlPlaneUrl != null) {
            String trimmed = controlPlaneUrl.trim();
            while (trimmed.endsWith("/")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            this.controlPlaneUrl = trimmed;
        }
    }

    public String getBootstrapToken() {
        return bootstrapToken;
    }

    public void setBootstrapToken(String bootstrapToken) {
        this.bootstrapToken = bootstrapToken != null ? bootstrapToken.trim() : null;
    }

    public int getMaxConcurrency() {
        return maxConcurrency;
    }

    public void setMaxConcurrency(int maxConcurrency) {
        this.maxConcurrency = maxConcurrency;
    }

    public boolean isKeepAlive() {
        return keepAlive;
    }

    public void setKeepAlive(boolean keepAlive) {
        this.keepAlive = keepAlive;
    }

    public HttpProperties getHttp() {
        return http;
    }

    public void setHttp(HttpProperties http) {
        this.http = http != null ? http : new HttpProperties();
    }

    public RetryProperties getRetry() {
        return retry;
    }

    public void setRetry(RetryProperties retry) {
        this.retry = retry != null ? retry : new RetryProperties();
    }

    public TlsProperties getTls() {
        return tls;
    }

    public void setTls(TlsProperties tls) {
        this.tls = tls != null ? tls : new TlsProperties();
    }

    public ArtifactProperties getArtifacts() {
        return artifacts;
    }

    public void setArtifacts(ArtifactProperties artifacts) {
        this.artifacts = artifacts != null ? artifacts : new ArtifactProperties();
    }

    public java.util.List<String> getLabels() {
        return labels;
    }

    public void setLabels(java.util.List<String> labels) {
        this.labels = labels != null ? labels : new java.util.ArrayList<>();
    }

    public int getHeartbeatIntervalSeconds() {
        return heartbeatIntervalSeconds;
    }

    public void setHeartbeatIntervalSeconds(int heartbeatIntervalSeconds) {
        this.heartbeatIntervalSeconds = Math.max(1, heartbeatIntervalSeconds);
    }

    /**
     * Returns a safely masked representation of the bootstrap token for operational
     * logs.
     * Never exposes secrets in plain text.
     */
    public String getMaskedBootstrapToken() {
        return maskSecret(bootstrapToken);
    }

    public static String maskSecret(String secret) {
        if (secret == null || secret.isBlank()) {
            return "[NOT SET]";
        }
        int len = secret.length();
        if (len <= 8) {
            return "********";
        }
        String prefix = secret.substring(0, Math.min(9, len));
        String suffix = secret.substring(Math.max(0, len - 4));
        return prefix + "..." + suffix + " (len=" + len + ")";
    }

    @Override
    public String toString() {
        return "WorkerProperties{" +
                "workerId='" + workerId + '\'' +
                ", controlPlaneUrl='" + controlPlaneUrl + '\'' +
                ", bootstrapToken='" + getMaskedBootstrapToken() + '\'' +
                ", maxConcurrency=" + maxConcurrency +
                ", http=" + http +
                ", retry=" + retry +
                ", tls=" + tls +
                '}';
    }

    public static class HttpProperties {
        private int connectTimeoutSeconds = 10;
        private int readTimeoutSeconds = 30;

        public int getConnectTimeoutSeconds() {
            return connectTimeoutSeconds;
        }

        public void setConnectTimeoutSeconds(int connectTimeoutSeconds) {
            this.connectTimeoutSeconds = connectTimeoutSeconds;
        }

        public int getReadTimeoutSeconds() {
            return readTimeoutSeconds;
        }

        public void setReadTimeoutSeconds(int readTimeoutSeconds) {
            this.readTimeoutSeconds = readTimeoutSeconds;
        }

        @Override
        public String toString() {
            return "HttpProperties{" +
                    "connectTimeoutSeconds=" + connectTimeoutSeconds +
                    ", readTimeoutSeconds=" + readTimeoutSeconds +
                    '}';
        }
    }

    public static class RetryProperties {
        private int maxAttempts = 5;
        private long initialIntervalMs = 1000L;
        private long maxIntervalMs = 10000L;
        private double multiplier = 2.0;
        private double jitterFactor = 0.2;

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public long getInitialIntervalMs() {
            return initialIntervalMs;
        }

        public void setInitialIntervalMs(long initialIntervalMs) {
            this.initialIntervalMs = initialIntervalMs;
        }

        public long getMaxIntervalMs() {
            return maxIntervalMs;
        }

        public void setMaxIntervalMs(long maxIntervalMs) {
            this.maxIntervalMs = maxIntervalMs;
        }

        public double getMultiplier() {
            return multiplier;
        }

        public void setMultiplier(double multiplier) {
            this.multiplier = multiplier;
        }

        public double getJitterFactor() {
            return jitterFactor;
        }

        public void setJitterFactor(double jitterFactor) {
            this.jitterFactor = jitterFactor;
        }

        @Override
        public String toString() {
            return "RetryProperties{" +
                    "maxAttempts=" + maxAttempts +
                    ", initialIntervalMs=" + initialIntervalMs +
                    ", maxIntervalMs=" + maxIntervalMs +
                    ", multiplier=" + multiplier +
                    ", jitterFactor=" + jitterFactor +
                    '}';
        }
    }

    public static class TlsProperties {
        private boolean trustAllCertificates = false;
        private String trustStorePath;
        private String trustStorePassword;

        public boolean isTrustAllCertificates() {
            return trustAllCertificates;
        }

        public void setTrustAllCertificates(boolean trustAllCertificates) {
            this.trustAllCertificates = trustAllCertificates;
        }

        public String getTrustStorePath() {
            return trustStorePath;
        }

        public void setTrustStorePath(String trustStorePath) {
            this.trustStorePath = trustStorePath;
        }

        public String getTrustStorePassword() {
            return trustStorePassword;
        }

        public void setTrustStorePassword(String trustStorePassword) {
            this.trustStorePassword = trustStorePassword;
        }

        @Override
        public String toString() {
            return "TlsProperties{" +
                    "trustAllCertificates=" + trustAllCertificates +
                    ", trustStorePath='" + trustStorePath + '\'' +
                    ", trustStorePassword='" + (trustStorePassword != null ? "********" : "null") + '\'' +
                    '}';
        }
    }

    public static class ArtifactProperties {
        private boolean traceEnabled = true;
        private boolean screenshotsEnabled = true;
        private boolean consoleLogsEnabled = true;

        public boolean isTraceEnabled() {
            return traceEnabled;
        }

        public void setTraceEnabled(boolean traceEnabled) {
            this.traceEnabled = traceEnabled;
        }

        public boolean isScreenshotsEnabled() {
            return screenshotsEnabled;
        }

        public void setScreenshotsEnabled(boolean screenshotsEnabled) {
            this.screenshotsEnabled = screenshotsEnabled;
        }

        public boolean isConsoleLogsEnabled() {
            return consoleLogsEnabled;
        }

        public void setConsoleLogsEnabled(boolean consoleLogsEnabled) {
            this.consoleLogsEnabled = consoleLogsEnabled;
        }
    }
}
