package com.openautomate.localagent.net;

import com.openautomate.dto.grid.ArtifactUploadResponseDto;
import com.openautomate.dto.grid.AssignmentCompleteRequestDto;
import com.openautomate.dto.grid.AssignmentCompleteResponseDto;
import com.openautomate.dto.grid.AssignmentProgressRequestDto;
import com.openautomate.dto.grid.AssignmentProgressResponseDto;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.security.SecretMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Outbound HTTPS/HTTP client for the OpenAutomate Control Plane Personal Agent APIs (Phase 2 & 3).
 * Never exposes inbound ports; retries only transient 5xx/network failures with bounded backoff.
 */
@Component
public class LocalAgentControlPlaneClient {

    private static final Logger log = LoggerFactory.getLogger(LocalAgentControlPlaneClient.class);

    private final LocalAgentProperties properties;
    private final ObjectMapper objectMapper;
    private volatile HttpClient httpClient;
    private volatile boolean configuredAllowSelfSigned;
    private volatile String configuredCustomCaPath;

    public LocalAgentControlPlaneClient(LocalAgentProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = buildHttpClient();
    }

    private HttpClient httpClient() {
        boolean allowSelfSigned = properties.isAllowSelfSignedTls();
        String caPath = properties.getCustomCaCertPath();
        String normalizedCa = caPath == null ? "" : caPath.trim();
        if (httpClient == null
                || allowSelfSigned != configuredAllowSelfSigned
                || !normalizedCa.equals(configuredCustomCaPath)) {
            synchronized (this) {
                if (httpClient == null
                        || allowSelfSigned != configuredAllowSelfSigned
                        || !normalizedCa.equals(configuredCustomCaPath)) {
                    this.httpClient = buildHttpClient();
                }
            }
        }
        return httpClient;
    }

    private HttpClient buildHttpClient() {
        boolean allowSelfSigned = properties.isAllowSelfSignedTls();
        String caPath = properties.getCustomCaCertPath();
        String normalizedCa = caPath == null ? "" : caPath.trim();
        this.configuredAllowSelfSigned = allowSelfSigned;
        this.configuredCustomCaPath = normalizedCa;
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()))
                .sslContext(LocalAgentSslContextFactory.buildSslContext(allowSelfSigned, normalizedCa))
                .build();
    }

    public Map<String, Object> registerAgent(Map<String, Object> registerPayload) {
        return postJson("/api/v1/local-agents/register", registerPayload, null, null, null, Map.class, false);
    }

    public Map<String, Object> establishSession(
            String agentCredential,
            String workerId,
            Map<String, Object> sessionPayload) {
        return postJson("/api/v1/local-agents/auth/session", sessionPayload, agentCredential,
                workerId, null, Map.class, true);
    }

    public Map<String, Object> heartbeat(
            String workerId,
            String incarnationId,
            String sessionToken,
            Map<String, Object> body) {
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/heartbeat",
                body, sessionToken, workerId, incarnationId, Map.class, true);
    }

    public void deregister(
            String workerId,
            String incarnationId,
            String sessionToken,
            Map<String, Object> body) {
        postJson("/api/v1/local-agents/runtime/" + workerId + "/deregister",
                body, sessionToken, workerId, incarnationId, Map.class, false);
    }

    public void unpair(
            String workerId,
            String incarnationId,
            String sessionToken) {
        postJson("/api/v1/local-agents/runtime/" + workerId + "/unpair",
                Map.of("workerIncarnationId", incarnationId),
                sessionToken, workerId, incarnationId, Map.class, false);
    }

    public PollResponse pollAssignments(
            String workerId,
            String incarnationId,
            String sessionToken,
            List<String> supportedEngines) {
        Map<String, Object> body = Map.of(
                "workerIncarnationId", incarnationId,
                "supportedBrowserEngines", supportedEngines
        );
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/assignments/poll",
                body, sessionToken, workerId, incarnationId, PollResponse.class, false);
    }

    public Map<String, Object> acknowledgeAssignment(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            String executionId,
            long claimGeneration) {
        Map<String, Object> body = Map.of(
                "workerIncarnationId", incarnationId,
                "executionId", executionId,
                "claimGeneration", claimGeneration
        );
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/assignments/" + assignmentId + "/ack",
                body, sessionToken, workerId, incarnationId, Map.class, true);
    }

    public StartResponse startAssignment(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            String executionId,
            long claimGeneration,
            String correlationId) {
        Map<String, Object> body = Map.of(
                "workerIncarnationId", incarnationId,
                "executionId", executionId,
                "claimGeneration", claimGeneration,
                "correlationId", correlationId
        );
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/assignments/" + assignmentId + "/start",
                body, sessionToken, workerId, incarnationId, StartResponse.class, true);
    }

    public AssignmentLeaseResponse renewAssignmentLease(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            String executionId,
            long claimGeneration) {
        Map<String, Object> body = Map.of(
                "workerIncarnationId", incarnationId,
                "executionId", executionId,
                "claimGeneration", claimGeneration
        );
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/assignments/" + assignmentId + "/heartbeat",
                body, sessionToken, workerId, incarnationId, AssignmentLeaseResponse.class, false);
    }

    public AssignmentProgressResponseDto reportProgress(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            AssignmentProgressRequestDto request) {
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/assignments/" + assignmentId + "/progress",
                request, sessionToken, workerId, incarnationId, AssignmentProgressResponseDto.class, true);
    }

    public com.openautomate.dto.grid.RemoteHealingProposalResponseDto publishHealingProposal(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            com.openautomate.dto.grid.RemoteHealingProposalRequestDto request) {
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/assignments/" + assignmentId + "/healing-proposals",
                request, sessionToken, workerId, incarnationId,
                com.openautomate.dto.grid.RemoteHealingProposalResponseDto.class, true);
    }

    public AssignmentCompleteResponseDto completeAssignment(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            AssignmentCompleteRequestDto request) {
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/assignments/" + assignmentId + "/complete",
                request, sessionToken, workerId, incarnationId, AssignmentCompleteResponseDto.class, true);
    }

    public Map<String, Object> rejectAssignment(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            String executionId,
            long claimGeneration,
            String reason,
            boolean retryable) {
        Map<String, Object> body = Map.of(
                "workerIncarnationId", incarnationId,
                "executionId", executionId,
                "claimGeneration", claimGeneration,
                "reason", reason != null ? reason : "Rejected",
                "retryable", retryable
        );
        return postJson("/api/v1/local-agents/runtime/" + workerId + "/assignments/" + assignmentId + "/reject",
                body, sessionToken, workerId, incarnationId, Map.class, true);
    }

    public Map<String, Object> cancelAck(
            String workerId,
            String incarnationId,
            String sessionToken,
            String cancelAckToken,
            String assignmentId,
            String executionId,
            long claimGeneration,
            String cleanupStatus,
            String terminalOutcome) {
        Map<String, Object> body = Map.of(
                "workerIncarnationId", incarnationId,
                "executionId", executionId,
                "claimGeneration", claimGeneration,
                "cleanupStatus", cleanupStatus != null ? cleanupStatus : "CLEANED",
                "terminalOutcome", terminalOutcome != null ? terminalOutcome : "CANCELLED"
        );
        String url = properties.getServerUrl() + "/api/v1/local-agents/runtime/"
                + workerId + "/assignments/" + assignmentId + "/cancel-ack";
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(properties.getRequestTimeoutMs()))
                .header("Content-Type", "application/json")
                .header("X-Worker-Id", workerId)
                .header("X-Worker-Incarnation-Id", incarnationId);
        if (cancelAckToken != null && !cancelAckToken.isBlank()) {
            builder.header("X-Cancel-Ack-Token", cancelAckToken);
        }
        if (sessionToken != null && !sessionToken.isBlank()) {
            builder.header("Authorization", "Bearer " + sessionToken);
        }
        return executeWithRetry(builder, serializeJson(body), Map.class, true);
    }

    public ArtifactUploadResponseDto uploadArtifact(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            String uploadToken,
            String artifactType,
            String idempotencyKey,
            Path filePath,
            Integer stepIndex,
            Integer dataIterationIndex,
            String phase,
            String invocationId) throws IOException {
        String boundary = "----OpenAutomateBoundary" + UUID.randomUUID().toString().replace("-", "");
        byte[] multipartBody = buildMultipart(boundary, artifactType, idempotencyKey,
                filePath, stepIndex, dataIterationIndex, phase, invocationId);

        String url = properties.getServerUrl() + "/api/v1/local-agents/runtime/"
                + workerId + "/assignments/" + assignmentId + "/artifacts";
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(Math.max(properties.getRequestTimeoutMs(), 60000L)))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .header("X-Worker-Incarnation-Id", incarnationId)
                .header("X-Artifact-Upload-Token", uploadToken)
                .POST(HttpRequest.BodyPublishers.ofByteArray(multipartBody));

        return executeRawWithRetry(builder, ArtifactUploadResponseDto.class, true);
    }

    public byte[] downloadResource(
            String workerId,
            String incarnationId,
            String sessionToken,
            String assignmentId,
            String resourcePath) {
        String encoded = URLEncoder.encode(resourcePath, StandardCharsets.UTF_8);
        String url = properties.getServerUrl() + "/api/v1/local-agents/runtime/"
                + workerId + "/assignments/" + assignmentId + "/resources?path=" + encoded;
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(properties.getRequestTimeoutMs()))
                .header("Authorization", "Bearer " + sessionToken)
                .header("X-Worker-Id", workerId)
                .header("X-Worker-Incarnation-Id", incarnationId)
                .GET()
                .build();
        try {
            HttpResponse<byte[]> resp = httpClient().send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                return resp.body();
            }
            throw mapHttpError(resp.statusCode(), new String(resp.body(), StandardCharsets.UTF_8));
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new ControlPlaneException("Failed to download resource " + resourcePath, e);
        }
    }

    private <T> T postJson(
            String path,
            Object bodyObj,
            String bearerToken,
            String workerId,
            String incarnationId,
            Class<T> responseType,
            boolean retryOnTransient) {
        String url = properties.getServerUrl() + path;
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(properties.getRequestTimeoutMs()))
                .header("Content-Type", "application/json");
        if (bearerToken != null && !bearerToken.isBlank()) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        if (workerId != null && !workerId.isBlank()) {
            builder.header("X-Worker-Id", workerId);
        }
        if (incarnationId != null && !incarnationId.isBlank()) {
            builder.header("X-Worker-Incarnation-Id", incarnationId);
        }
        return executeWithRetry(builder, serializeJson(bodyObj), responseType, retryOnTransient);
    }

    private <T> T executeWithRetry(
            HttpRequest.Builder builder,
            String jsonBody,
            Class<T> responseType,
            boolean retryOnTransient) {
        builder.POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        return executeRawWithRetry(builder, responseType, retryOnTransient);
    }

    private <T> T executeRawWithRetry(
            HttpRequest.Builder builder,
            Class<T> responseType,
            boolean retryOnTransient) {
        int maxAttempts = retryOnTransient ? Math.max(1, properties.getMaxTransientRetries()) : 1;
        long backoffMs = 500L;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpResponse<String> resp = httpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
                int code = resp.statusCode();
                if (code >= 200 && code < 300) {
                    if (resp.body() == null || resp.body().isBlank()) {
                        return null;
                    }
                    return objectMapper.readValue(resp.body(), responseType);
                }
                ControlPlaneException err = mapHttpError(code, resp.body());
                if (code < 500 || attempt == maxAttempts) {
                    throw err;
                }
                log.warn("Transient HTTP {} from Control Plane (attempt {}/{}), retrying in {}ms",
                        code, attempt, maxAttempts, backoffMs);
            } catch (ControlPlaneException cpe) {
                throw cpe;
            } catch (IOException e) {
                if (attempt == maxAttempts) {
                    throw new ControlPlaneException("Control Plane I/O error: " + e.getMessage(), e);
                }
                log.warn("Network I/O error contacting Control Plane (attempt {}/{}): {}",
                        attempt, maxAttempts, SecretMasker.mask(e.getMessage()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ControlPlaneException("Control Plane call interrupted", e);
            }
            try {
                Thread.sleep(backoffMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new ControlPlaneException("Retry sleep interrupted", ie);
            }
            backoffMs = Math.min(backoffMs * 2L, 4000L);
        }
        throw new ControlPlaneException("Exhausted Control Plane retries", null);
    }

    private ControlPlaneException mapHttpError(int statusCode, String body) {
        boolean authInvalid = (statusCode == 401 || statusCode == 403);
        boolean fenced = (statusCode == 409 && body != null && body.contains("FENCED"));
        String safeMsg = "Control Plane HTTP " + statusCode + (body != null && !body.isBlank()
                ? ": " + SecretMasker.mask(body) : "");
        return new ControlPlaneException(statusCode, safeMsg, authInvalid, fenced);
    }

    private String serializeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj != null ? obj : Map.of());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize JSON payload", e);
        }
    }

    private byte[] buildMultipart(
            String boundary,
            String artifactType,
            String idempotencyKey,
            Path filePath,
            Integer stepIndex,
            Integer dataIterationIndex,
            String phase,
            String invocationId) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeTextPart(out, boundary, "artifactType", artifactType != null ? artifactType : "OTHER");
        if (idempotencyKey != null) {
            writeTextPart(out, boundary, "idempotencyKey", idempotencyKey);
        }
        if (stepIndex != null) {
            writeTextPart(out, boundary, "stepIndex", String.valueOf(stepIndex));
        }
        if (dataIterationIndex != null) {
            writeTextPart(out, boundary, "dataIterationIndex", String.valueOf(dataIterationIndex));
        }
        if (phase != null) {
            writeTextPart(out, boundary, "phase", phase);
        }
        if (invocationId != null) {
            writeTextPart(out, boundary, "invocationId", invocationId);
        }
        String filename = filePath.getFileName().toString();
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write("Content-Type: application/octet-stream\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(Files.readAllBytes(filePath));
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private void writeTextPart(ByteArrayOutputStream out, String boundary, String name, String value) throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
    }

    public static class PollResponse {
        private boolean assignmentAvailable;
        private ExecutionAssignmentPackage assignment;
        private int recommendedPollDelaySeconds = 2;
        private boolean workerDraining;

        public boolean isAssignmentAvailable() {
            return assignmentAvailable;
        }

        public void setAssignmentAvailable(boolean assignmentAvailable) {
            this.assignmentAvailable = assignmentAvailable;
        }

        public void setHasAssignment(boolean hasAssignment) {
            this.assignmentAvailable = hasAssignment;
        }

        public void setRetryAfterSeconds(Integer retryAfterSeconds) {
            if (retryAfterSeconds != null) {
                this.recommendedPollDelaySeconds = retryAfterSeconds;
            }
        }

        public void setDrainRequested(boolean drainRequested) {
            this.workerDraining = drainRequested;
        }

        public ExecutionAssignmentPackage getAssignment() {
            return assignment;
        }

        public void setAssignment(ExecutionAssignmentPackage assignment) {
            this.assignment = assignment;
        }

        public int getRecommendedPollDelaySeconds() {
            return recommendedPollDelaySeconds;
        }

        public void setRecommendedPollDelaySeconds(int recommendedPollDelaySeconds) {
            this.recommendedPollDelaySeconds = recommendedPollDelaySeconds;
        }

        public boolean isWorkerDraining() {
            return workerDraining;
        }

        public void setWorkerDraining(boolean workerDraining) {
            this.workerDraining = workerDraining;
        }
    }

    public static class StartResponse {
        private boolean confirmed;
        private String correlationId;
        private String executionId;
        private String assignmentId;
        private Instant startedAt;
        private String message;

        public boolean isConfirmed() {
            return confirmed;
        }

        public void setConfirmed(boolean confirmed) {
            this.confirmed = confirmed;
        }

        public String getCorrelationId() {
            return correlationId;
        }

        public void setCorrelationId(String correlationId) {
            this.correlationId = correlationId;
        }

        public String getExecutionId() {
            return executionId;
        }

        public void setExecutionId(String executionId) {
            this.executionId = executionId;
        }

        public String getAssignmentId() {
            return assignmentId;
        }

        public void setAssignmentId(String assignmentId) {
            this.assignmentId = assignmentId;
        }

        public Instant getStartedAt() {
            return startedAt;
        }

        public void setStartedAt(Instant startedAt) {
            this.startedAt = startedAt;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }
    }

    public static class AssignmentLeaseResponse {
        private boolean leaseExtended;
        private Instant leaseExpiresAt;
        private boolean cancellationRequested;
        private String assignmentId;
        private long currentGeneration;
        private boolean resumeRequested;
        private boolean resumeExpired;
        private String message;

        public boolean isLeaseExtended() {
            return leaseExtended;
        }

        public void setLeaseExtended(boolean leaseExtended) {
            this.leaseExtended = leaseExtended;
        }

        public Instant getLeaseExpiresAt() {
            return leaseExpiresAt;
        }

        public void setLeaseExpiresAt(Instant leaseExpiresAt) {
            this.leaseExpiresAt = leaseExpiresAt;
        }

        public boolean isCancellationRequested() {
            return cancellationRequested;
        }

        public void setCancellationRequested(boolean cancellationRequested) {
            this.cancellationRequested = cancellationRequested;
        }

        public String getAssignmentId() {
            return assignmentId;
        }

        public void setAssignmentId(String assignmentId) {
            this.assignmentId = assignmentId;
        }

        public long getCurrentGeneration() {
            return currentGeneration;
        }

        public void setCurrentGeneration(long currentGeneration) {
            this.currentGeneration = currentGeneration;
        }

        public boolean isResumeRequested() {
            return resumeRequested;
        }

        public void setResumeRequested(boolean resumeRequested) {
            this.resumeRequested = resumeRequested;
        }

        public boolean isResumeExpired() {
            return resumeExpired;
        }

        public void setResumeExpired(boolean resumeExpired) {
            this.resumeExpired = resumeExpired;
        }

        public String getMessage() {
            return message;
        }

        public void setMessage(String message) {
            this.message = message;
        }
    }
}
