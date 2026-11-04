package com.openautomate.worker.net;

import java.util.Collections;
import java.util.Map;

/**
 * Result of a Worker-to-Control-Plane handshake attempt.
 */
public class HandshakeResult {

    private final HandshakeStatus status;
    private final int httpStatusCode;
    private final String message;
    private final String controlPlaneVersion;
    private final String authenticatedWorkerId;
    private final long latencyMs;
    private final Map<String, Object> rawPayload;

    private HandshakeResult(Builder builder) {
        this.status = builder.status;
        this.httpStatusCode = builder.httpStatusCode;
        this.message = builder.message;
        this.controlPlaneVersion = builder.controlPlaneVersion;
        this.authenticatedWorkerId = builder.authenticatedWorkerId;
        this.latencyMs = builder.latencyMs;
        this.rawPayload = builder.rawPayload != null ? Collections.unmodifiableMap(builder.rawPayload) : Collections.emptyMap();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static HandshakeResult success(String version, String workerId, long latencyMs, Map<String, Object> raw) {
        return builder()
                .status(HandshakeStatus.SUCCESS)
                .httpStatusCode(200)
                .controlPlaneVersion(version)
                .authenticatedWorkerId(workerId)
                .latencyMs(latencyMs)
                .message("Handshake validated successfully")
                .rawPayload(raw)
                .build();
    }

    public static HandshakeResult failure(HandshakeStatus status, int httpStatusCode, String message) {
        return builder()
                .status(status)
                .httpStatusCode(httpStatusCode)
                .message(message)
                .build();
    }

    public boolean isSuccess() {
        return status == HandshakeStatus.SUCCESS;
    }

    public HandshakeStatus getStatus() {
        return status;
    }

    public int getHttpStatusCode() {
        return httpStatusCode;
    }

    public String getMessage() {
        return message;
    }

    public String getControlPlaneVersion() {
        return controlPlaneVersion;
    }

    public String getAuthenticatedWorkerId() {
        return authenticatedWorkerId;
    }

    public long getLatencyMs() {
        return latencyMs;
    }

    public Map<String, Object> getRawPayload() {
        return rawPayload;
    }

    @Override
    public String toString() {
        return "HandshakeResult{" +
                "status=" + status +
                ", httpStatusCode=" + httpStatusCode +
                ", message='" + message + '\'' +
                ", controlPlaneVersion='" + controlPlaneVersion + '\'' +
                ", authenticatedWorkerId='" + authenticatedWorkerId + '\'' +
                ", latencyMs=" + latencyMs +
                '}';
    }

    public static class Builder {
        private HandshakeStatus status;
        private int httpStatusCode;
        private String message;
        private String controlPlaneVersion;
        private String authenticatedWorkerId;
        private long latencyMs;
        private Map<String, Object> rawPayload;

        public Builder status(HandshakeStatus status) {
            this.status = status;
            return this;
        }

        public Builder httpStatusCode(int httpStatusCode) {
            this.httpStatusCode = httpStatusCode;
            return this;
        }

        public Builder message(String message) {
            this.message = message;
            return this;
        }

        public Builder controlPlaneVersion(String controlPlaneVersion) {
            this.controlPlaneVersion = controlPlaneVersion;
            return this;
        }

        public Builder authenticatedWorkerId(String authenticatedWorkerId) {
            this.authenticatedWorkerId = authenticatedWorkerId;
            return this;
        }

        public Builder latencyMs(long latencyMs) {
            this.latencyMs = latencyMs;
            return this;
        }

        public Builder rawPayload(Map<String, Object> rawPayload) {
            this.rawPayload = rawPayload;
            return this;
        }

        public HandshakeResult build() {
            if (status == null) {
                throw new IllegalStateException("HandshakeStatus is required");
            }
            return new HandshakeResult(this);
        }
    }
}

