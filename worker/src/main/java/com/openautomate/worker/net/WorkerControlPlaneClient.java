package com.openautomate.worker.net;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.openautomate.dto.grid.ArtifactUploadResponseDto;
import com.openautomate.dto.grid.AssignmentCompleteRequestDto;
import com.openautomate.dto.grid.AssignmentCompleteResponseDto;
import com.openautomate.dto.grid.AssignmentProgressRequestDto;
import com.openautomate.dto.grid.AssignmentProgressResponseDto;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.dto.WorkerHeartbeatRequest;
import com.openautomate.worker.net.dto.WorkerHeartbeatResponse;
import com.openautomate.worker.net.dto.WorkerRegistrationRequest;
import com.openautomate.worker.net.dto.WorkerRegistrationResponse;
import com.openautomate.worker.net.dto.WorkerAssignmentPollRequest;
import com.openautomate.worker.net.dto.WorkerAssignmentPollResponse;
import com.openautomate.worker.net.dto.AssignmentAckRequest;
import com.openautomate.worker.net.dto.AssignmentAckResponse;
import com.openautomate.worker.net.dto.AssignmentStartRequest;
import com.openautomate.worker.net.dto.AssignmentStartResponse;
import com.openautomate.worker.net.dto.AssignmentHeartbeatRequest;
import com.openautomate.worker.net.dto.AssignmentHeartbeatResponse;
import com.openautomate.worker.net.dto.AssignmentRejectRequest;
import com.openautomate.worker.net.dto.AssignmentRejectResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Handles outbound HTTP/HTTPS communication between the standalone Worker and
 * the Control Plane.
 * Manages authentication headers, TLS verification, retry loops with backoff,
 * and response parsing.
 */
public class WorkerControlPlaneClient {

    private static final Logger log = LoggerFactory.getLogger(WorkerControlPlaneClient.class);
    private static final String USER_AGENT = "OpenAutomate-Worker/0.1.0";
    private static final ThreadLocal<String> ACTIVE_TRACEPARENT = new ThreadLocal<>();

    public static void setActiveTraceparent(String traceparent) {
        if (com.openautomate.telemetry.W3cTraceContext.isValid(traceparent)) {
            ACTIVE_TRACEPARENT.set(traceparent.trim());
        } else {
            ACTIVE_TRACEPARENT.remove();
        }
    }

    public static void clearActiveTraceparent() {
        ACTIVE_TRACEPARENT.remove();
    }

    private static HttpRequest.Builder newRequestBuilder() {
        HttpRequest.Builder builder = HttpRequest.newBuilder();
        String tp = ACTIVE_TRACEPARENT.get();
        if (tp == null) {
            io.opentelemetry.api.trace.SpanContext sc = io.opentelemetry.api.trace.Span.current().getSpanContext();
            if (sc.isValid()) {
                tp = com.openautomate.telemetry.W3cTraceContext.format(sc.getTraceId(), sc.getSpanId(), sc.isSampled());
            }
        }
        if (com.openautomate.telemetry.W3cTraceContext.isValid(tp)) {
            builder.header(com.openautomate.telemetry.W3cTraceContext.HEADER_NAME, tp);
        }
        return builder;
    }

    private final WorkerProperties properties;
    private final RetryPolicy retryPolicy;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    private volatile String sessionToken;

    public WorkerControlPlaneClient(WorkerProperties properties) {
        this(properties, JsonMapper.builder()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false)
                .build());
    }

    public WorkerControlPlaneClient(WorkerProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.retryPolicy = new RetryPolicy(properties.getRetry());
        this.objectMapper = objectMapper != null ? objectMapper
                : JsonMapper.builder()
                        .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                        .configure(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, false)
                        .build();
        this.httpClient = buildHttpClient(properties);
    }

    public String getSessionToken() {
        return sessionToken;
    }

    public void setSessionToken(String sessionToken) {
        this.sessionToken = sessionToken;
    }

    public boolean hasActiveSession() {
        return sessionToken != null && !sessionToken.isBlank();
    }

    public void clearSession() {
        this.sessionToken = null;
    }

    /**
     * Executes the bootstrap validation handshake against the Control Plane.
     * Retries transient network/server errors according to configured retry policy.
     * Fails fast on 401, 403, 404, TLS validation errors, or invalid configuration.
     *
     * @return HandshakeResult containing status and parsed metadata
     */
    public HandshakeResult validateBootstrap() {
        String token = properties.getBootstrapToken();
        if (token == null || token.isBlank()) {
            String errorMsg = "Bootstrap token is missing or empty. Please set OPENAUTOMATE_WORKER_BOOTSTRAP_TOKEN.";
            log.error("Bootstrap configuration error: {}", errorMsg);
            return HandshakeResult.failure(HandshakeStatus.INVALID_CONFIG, 0, errorMsg);
        }

        String baseUrl = properties.getControlPlaneUrl();
        if (baseUrl == null || baseUrl.isBlank()) {
            String errorMsg = "Control plane URL is missing or empty. Please set OPENAUTOMATE_WORKER_CONTROL_PLANE_URL.";
            log.error("Bootstrap configuration error: {}", errorMsg);
            return HandshakeResult.failure(HandshakeStatus.INVALID_CONFIG, 0, errorMsg);
        }

        URI handshakeUri;
        try {
            handshakeUri = URI.create(baseUrl + "/api/v1/grid/handshake");
        } catch (IllegalArgumentException e) {
            String errorMsg = "Invalid Control Plane URL syntax: " + baseUrl;
            log.error("Bootstrap configuration error: {}", errorMsg, e);
            return HandshakeResult.failure(HandshakeStatus.INVALID_CONFIG, 0, errorMsg);
        }

        log.info("Initiating handshake with Control Plane at {} (WorkerId: {}, Token: {})",
                handshakeUri, properties.getWorkerId(), properties.getMaskedBootstrapToken());

        int maxAttempts = retryPolicy.getMaxAttempts();
        HandshakeResult lastResult = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            long startTime = System.currentTimeMillis();
            try {
                HttpRequest request = newRequestBuilder()
                        .uri(handshakeUri)
                        .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                        .header("Authorization", "Bearer " + token)
                        .header("Accept", "application/json")
                        .header("User-Agent", USER_AGENT)
                        .header("X-Worker-Id", properties.getWorkerId())
                        .GET()
                        .build();

                HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                long latencyMs = System.currentTimeMillis() - startTime;
                int statusCode = response.statusCode();

                log.debug("Handshake attempt {}/{} returned HTTP {} in {} ms", attempt, maxAttempts, statusCode,
                        latencyMs);

                if (statusCode == 200) {
                    Map<String, Object> body = objectMapper.readValue(response.body(), new TypeReference<>() {
                    });
                    String version = String.valueOf(body.getOrDefault("controlPlaneVersion", "unknown"));
                    String remoteWorkerId = String.valueOf(body.getOrDefault("workerId", properties.getWorkerId()));

                    log.info(
                            "Handshake verified successfully with Control Plane (version: {}, remoteWorkerId: {}, latency: {} ms)",
                            version, remoteWorkerId, latencyMs);
                    return HandshakeResult.success(version, remoteWorkerId, latencyMs, body);
                }

                if (statusCode == 401) {
                    String msg = "Bootstrap token authentication failed (HTTP 401 Unauthorized). The token is invalid or rejected by Control Plane.";
                    log.error("Permanent bootstrap failure: {}", msg);
                    return HandshakeResult.failure(HandshakeStatus.UNAUTHORIZED, 401, msg);
                }

                if (statusCode == 403) {
                    String msg = "Control plane rejected worker authentication (HTTP 403 Forbidden). Grid feature may be disabled (openautomate.grid.enabled=false).";
                    log.error("Permanent bootstrap failure: {}", msg);
                    return HandshakeResult.failure(HandshakeStatus.FORBIDDEN, 403, msg);
                }

                if (statusCode == 404) {
                    String msg = "Handshake endpoint not found (HTTP 404). Verify control plane URL: " + baseUrl;
                    log.error("Permanent bootstrap failure: {}", msg);
                    return HandshakeResult.failure(HandshakeStatus.NOT_FOUND, 404, msg);
                }

                if (statusCode >= 500) {
                    String msg = "Control plane internal error (HTTP " + statusCode + "): " + response.body();
                    log.warn("Transient handshake failure (attempt {}/{}): {}", attempt, maxAttempts, msg);
                    lastResult = HandshakeResult.failure(HandshakeStatus.SERVER_ERROR, statusCode, msg);
                } else {
                    String msg = "Unexpected HTTP " + statusCode + " response from Control Plane: " + response.body();
                    log.error("Unexpected handshake response: {}", msg);
                    return HandshakeResult.failure(HandshakeStatus.UNEXPECTED_RESPONSE, statusCode, msg);
                }

            } catch (SSLException e) {
                String msg = "TLS/SSL handshake failure connecting to Control Plane: " + e.getMessage();
                log.error("TLS failure (non-retryable): {}", msg, e);
                return HandshakeResult.failure(HandshakeStatus.TLS_ERROR, 0, msg);
            } catch (HttpConnectTimeoutException | ConnectException e) {
                String msg = "Connection to Control Plane failed: " + e.getMessage();
                log.warn("Connection failure (attempt {}/{}): {}", attempt, maxAttempts, msg);
                lastResult = HandshakeResult.failure(HandshakeStatus.CONNECTION_FAILED, 0, msg);
            } catch (HttpTimeoutException e) {
                String msg = "Read timeout waiting for Control Plane response: " + e.getMessage();
                log.warn("Timeout failure (attempt {}/{}): {}", attempt, maxAttempts, msg);
                lastResult = HandshakeResult.failure(HandshakeStatus.TIMEOUT, 0, msg);
            } catch (IOException e) {
                String msg = "I/O error communicating with Control Plane: " + e.getMessage();
                log.warn("I/O failure (attempt {}/{}): {}", attempt, maxAttempts, msg);
                lastResult = HandshakeResult.failure(HandshakeStatus.CONNECTION_FAILED, 0, msg);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                String msg = "Handshake interrupted while waiting for response";
                log.warn("Handshake thread interrupted: {}", msg);
                return HandshakeResult.failure(HandshakeStatus.CONNECTION_FAILED, 0, msg);
            }

            if (attempt < maxAttempts) {
                try {
                    retryPolicy.backoff(attempt);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    String msg = "Handshake interrupted during retry backoff";
                    log.warn("Handshake retry backoff interrupted: {}", msg);
                    return HandshakeResult.failure(HandshakeStatus.CONNECTION_FAILED, 0, msg);
                }
            }
        }

        log.error("Handshake exhausted all {} retry attempts. Final status: {}", maxAttempts,
                lastResult != null ? lastResult.getStatus() : "UNKNOWN");
        return lastResult != null ? lastResult
                : HandshakeResult.failure(HandshakeStatus.CONNECTION_FAILED, 0, "All handshake retry attempts failed");
    }

    /**
     * Registers the worker process incarnation and hardware/browser capabilities
     * with the Control Plane.
     * Uses bootstrap credentials. On 201 Created, stores the issued dynamic session
     * token.
     */
    public WorkerRegistrationResponse register(WorkerRegistrationRequest registrationRequest) {
        String baseUrl = properties.getControlPlaneUrl();
        URI registerUri = URI.create(baseUrl + "/api/v1/grid/workers/register");
        String token = properties.getBootstrapToken();

        log.info("Registering worker incarnation [{}] with Control Plane at {}",
                registrationRequest.getWorkerIncarnationId(), registerUri);

        try {
            String jsonPayload = objectMapper.writeValueAsString(registrationRequest);
            HttpRequest request = newRequestBuilder()
                    .uri(registerUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int statusCode = response.statusCode();

            if (statusCode == 201) {
                WorkerRegistrationResponse resp = objectMapper.readValue(
                        response.body(), WorkerRegistrationResponse.class);
                this.sessionToken = resp.getSessionToken();
                log.info("Worker registration successful! Status: {}. Session lease until: {}",
                        resp.getStatus(), resp.getSessionTokenExpiresAt());
                return resp;
            }

            log.error("Worker registration failed with HTTP {}: {}", statusCode, response.body());
            throw new IllegalStateException("Worker registration rejected by Control Plane (HTTP " +
                    statusCode + "): " + response.body());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Worker registration interrupted", e);
        } catch (IOException e) {
            throw new IllegalStateException("Network error during worker registration: " + e.getMessage(), e);
        }
    }

    /**
     * Sends periodic heartbeat using the dynamic session token.
     */
    public WorkerHeartbeatResponse sendHeartbeat(WorkerHeartbeatRequest heartbeatRequest) {
        if (sessionToken == null || sessionToken.isBlank()) {
            throw new IllegalStateException("Cannot send heartbeat: worker has no active session token.");
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI heartbeatUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/heartbeat");

        try {
            String jsonPayload = objectMapper.writeValueAsString(heartbeatRequest);
            HttpRequest request = newRequestBuilder()
                    .uri(heartbeatUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            int statusCode = response.statusCode();

            if (statusCode == 200) {
                return objectMapper.readValue(response.body(), WorkerHeartbeatResponse.class);
            }

            if (statusCode == 401 || statusCode == 409) {
                log.warn("Heartbeat rejected (HTTP {}). Worker session expired, terminated, or fenced.", statusCode);
                this.sessionToken = null; // Session invalidated
                return null;
            }

            log.warn("Heartbeat returned non-200 status {}: {}", statusCode, response.body());
            return null;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Heartbeat interrupted: {}", e.getMessage());
            return null;
        } catch (IOException e) {
            log.warn("Transient network error during heartbeat: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Gracefully terminates this worker incarnation on the Control Plane.
     */
    public void deregister(String incarnationId) {
        if (sessionToken == null || sessionToken.isBlank()) {
            return;
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI deregisterUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/deregister");

        try {
            HttpRequest request = newRequestBuilder()
                    .uri(deregisterUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            log.info("Deregistered worker [{}] incarnation [{}] with Control Plane (HTTP {})",
                    properties.getWorkerId(), incarnationId, response.statusCode());
        } catch (Exception e) {
            log.warn("Error deregistering worker with Control Plane: {}", e.getMessage());
        } finally {
            this.sessionToken = null;
        }
    }

    /**
     * Polls the Control Plane for next eligible execution assignment matching
     * worker capabilities.
     */
    public WorkerAssignmentPollResponse pollAssignment(WorkerAssignmentPollRequest req) {
        if (sessionToken == null || sessionToken.isBlank()) {
            return new WorkerAssignmentPollResponse("ERROR", null, 5, "Worker session is not active");
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI pollUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/poll");

        try {
            String jsonPayload = objectMapper.writeValueAsString(req != null ? req : new WorkerAssignmentPollRequest());
            HttpRequest request = newRequestBuilder()
                    .uri(pollUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), WorkerAssignmentPollResponse.class);
            } else if (response.statusCode() == 409 || response.statusCode() == 403) {
                log.warn("Poll rejected with HTTP {}: {}", response.statusCode(), response.body());
                return new WorkerAssignmentPollResponse("DRAINING", null, 15, "Session or worker fenced");
            } else {
                log.warn("Poll returned unexpected HTTP {}: {}", response.statusCode(), response.body());
                return new WorkerAssignmentPollResponse("ERROR", null, 5, "HTTP " + response.statusCode());
            }
        } catch (Exception e) {
            log.warn("Transient error polling assignment: {}", e.getMessage());
            return new WorkerAssignmentPollResponse("ERROR", null, 5, e.getMessage());
        }
    }

    /**
     * Acknowledges an assignment to transition it to RUNNING on the Control Plane.
     */
    public AssignmentAckResponse acknowledgeAssignment(String assignmentId, AssignmentAckRequest req) {
        if (sessionToken == null || sessionToken.isBlank()) {
            return new AssignmentAckResponse(assignmentId, false, false, 0, "No active session");
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI ackUri = URI.create(
                baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/" + assignmentId + "/ack");

        try {
            String jsonPayload = objectMapper.writeValueAsString(req != null ? req : new AssignmentAckRequest());
            HttpRequest request = newRequestBuilder()
                    .uri(ackUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), AssignmentAckResponse.class);
            } else if (response.statusCode() == 409) {
                log.warn("Assignment ack fenced with HTTP 409: {}", response.body());
                AssignmentAckResponse r = new AssignmentAckResponse();
                r.setAssignmentId(assignmentId);
                r.setAcknowledged(false);
                r.setFenced(true);
                return r;
            } else {
                log.warn("Assignment ack returned HTTP {}: {}", response.statusCode(), response.body());
                return new AssignmentAckResponse(assignmentId, false, false, 0, "HTTP " + response.statusCode());
            }
        } catch (Exception e) {
            log.warn("Error acknowledging assignment: {}", e.getMessage());
            return new AssignmentAckResponse(assignmentId, false, false, 0, e.getMessage());
        }
    }

    /**
     * Confirms execution start with the Control Plane immediately prior to Step 1
     * (§4.2, §4.3).
     *
     * @param assignmentId assignment identity
     * @param req          start request containing correlationId, executionId,
     *                     incarnationId, claimGeneration
     * @return AssignmentStartResponse indicating whether start is confirmed
     */
    public AssignmentStartResponse confirmStart(String assignmentId, AssignmentStartRequest req) {
        return confirmStart(assignmentId, req, Duration.ofSeconds(10));
    }

    /**
     * Correlated execution-start confirmation request with dynamic
     * remaining-deadline timeout.
     * Enforces that pending HTTP requests are cancelled if the deadline expires.
     */
    public AssignmentStartResponse confirmStart(String assignmentId, AssignmentStartRequest req, Duration timeout) {
        if (sessionToken == null || sessionToken.isBlank()) {
            AssignmentStartResponse r = new AssignmentStartResponse();
            r.setAssignmentId(assignmentId);
            r.setConfirmed(false);
            r.setMessage("No active session");
            return r;
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI startUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/"
                + assignmentId + "/start");
        Duration requestTimeout = (timeout != null && !timeout.isNegative() && !timeout.isZero()) ? timeout
                : Duration.ofSeconds(10);

        try {
            String jsonPayload = objectMapper.writeValueAsString(req != null ? req : new AssignmentStartRequest());
            HttpRequest request = newRequestBuilder()
                    .uri(startUri)
                    .timeout(requestTimeout)
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            CompletableFuture<HttpResponse<String>> future = httpClient.sendAsync(request,
                    HttpResponse.BodyHandlers.ofString());
            HttpResponse<String> response;
            try {
                response = future.get(requestTimeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException te) {
                future.cancel(true);
                log.warn(
                        "Execution start confirmation HTTP request timed out after {}ms for assignment [{}]; request cancelled",
                        requestTimeout.toMillis(), assignmentId);
                AssignmentStartResponse r = new AssignmentStartResponse();
                r.setAssignmentId(assignmentId);
                r.setConfirmed(false);
                r.setMessage("REQUEST_TIMEOUT: " + te.getMessage());
                return r;
            } catch (Exception e) {
                future.cancel(true);
                throw e;
            }

            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), AssignmentStartResponse.class);
            } else if (response.statusCode() == 409 || response.statusCode() == 403) {
                log.warn("Execution start confirmation rejected with HTTP {}: {}", response.statusCode(),
                        response.body());
                AssignmentStartResponse r = new AssignmentStartResponse();
                r.setAssignmentId(assignmentId);
                r.setConfirmed(false);
                r.setMessage("REJECTED: HTTP " + response.statusCode());
                return r;
            } else {
                log.warn("Execution start confirmation returned HTTP {}: {}", response.statusCode(), response.body());
                AssignmentStartResponse r = new AssignmentStartResponse();
                r.setAssignmentId(assignmentId);
                r.setConfirmed(false);
                r.setMessage("HTTP " + response.statusCode());
                return r;
            }
        } catch (Exception e) {
            log.warn("Error confirming execution start for assignment [{}]: {}", assignmentId, e.getMessage());
            AssignmentStartResponse r = new AssignmentStartResponse();
            r.setAssignmentId(assignmentId);
            r.setConfirmed(false);
            r.setMessage(e.getMessage());
            return r;
        }
    }

    /**
     * Renews execution claim lease via assignment heartbeat.
     */
    public AssignmentHeartbeatResponse sendAssignmentHeartbeat(String assignmentId, AssignmentHeartbeatRequest req) {
        if (sessionToken == null || sessionToken.isBlank()) {
            AssignmentHeartbeatResponse r = new AssignmentHeartbeatResponse();
            r.setAssignmentId(assignmentId);
            r.setFenced(true);
            return r;
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI hbUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/"
                + assignmentId + "/heartbeat");

        try {
            String jsonPayload = objectMapper.writeValueAsString(req != null ? req : new AssignmentHeartbeatRequest());
            HttpRequest request = newRequestBuilder()
                    .uri(hbUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), AssignmentHeartbeatResponse.class);
            } else if (response.statusCode() == 409) {
                log.warn("Assignment heartbeat fenced with HTTP 409: {}", response.body());
                AssignmentHeartbeatResponse r = new AssignmentHeartbeatResponse();
                r.setAssignmentId(assignmentId);
                r.setFenced(true);
                return r;
            } else {
                log.warn("Assignment heartbeat returned HTTP {}: {}", response.statusCode(), response.body());
                return null;
            }
        } catch (Exception e) {
            log.warn("Error sending assignment heartbeat: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Notifies Control Plane that the assignment has paused at a PAUSE_FOR_USER checkpoint.
     */
    public AssignmentHeartbeatResponse pauseAssignment(String assignmentId, String executionId,
                                                       String workerIncarnationId,
                                                       long claimGeneration, int stepIndex,
                                                       String instruction, String outputVariable,
                                                       int timeoutSeconds) {
        if (sessionToken == null || sessionToken.isBlank()) {
            AssignmentHeartbeatResponse r = new AssignmentHeartbeatResponse();
            r.setAssignmentId(assignmentId);
            r.setFenced(true);
            return r;
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI pauseUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/"
                + assignmentId + "/pause");

        try {
            java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("executionId", executionId);
            body.put("workerIncarnationId", workerIncarnationId);
            body.put("claimGeneration", claimGeneration);
            body.put("stepIndex", stepIndex);
            body.put("instruction", instruction);
            body.put("outputVariable", outputVariable);
            body.put("timeoutSeconds", timeoutSeconds);

            String jsonPayload = objectMapper.writeValueAsString(body);
            HttpRequest request = newRequestBuilder()
                    .uri(pauseUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), AssignmentHeartbeatResponse.class);
            } else if (response.statusCode() == 409) {
                AssignmentHeartbeatResponse r = new AssignmentHeartbeatResponse();
                r.setAssignmentId(assignmentId);
                r.setFenced(true);
                return r;
            } else {
                log.warn("Pause assignment returned HTTP {}: {}", response.statusCode(), response.body());
                return null;
            }
        } catch (Exception e) {
            log.warn("Error sending pause assignment request: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Downloads the user-uploaded resume file for a paused assignment into destinationFile.
     */
    public boolean downloadResumeFile(String assignmentId, java.nio.file.Path destinationFile) {
        if (sessionToken == null || sessionToken.isBlank()) {
            throw new IllegalStateException("No active session token to download resume file");
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI uri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/"
                + assignmentId + "/resume-file");

        try {
            if (destinationFile.getParent() != null) {
                java.nio.file.Files.createDirectories(destinationFile.getParent());
            }
            HttpRequest request = newRequestBuilder()
                    .uri(uri)
                    .timeout(Duration.ofSeconds(Math.max(30, properties.getHttp().getReadTimeoutSeconds())))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .GET()
                    .build();

            HttpResponse<java.nio.file.Path> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofFile(destinationFile));
            if (response.statusCode() == 200) {
                return true;
            }
            log.warn("Download resume file returned HTTP {}", response.statusCode());
            java.nio.file.Files.deleteIfExists(destinationFile);
            return false;
        } catch (Exception e) {
            log.warn("Error downloading resume file: {}", e.getMessage());
            try {
                java.nio.file.Files.deleteIfExists(destinationFile);
            } catch (Exception ignored) {
            }
            return false;
        }
    }

    /**
     * Rejects an assignment on failure or inability to execute.
     */
    public AssignmentRejectResponse rejectAssignment(String assignmentId, AssignmentRejectRequest req) {
        if (sessionToken == null || sessionToken.isBlank()) {
            return new AssignmentRejectResponse(assignmentId, false, false, "No active session");
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI rejectUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/"
                + assignmentId + "/reject");

        try {
            String jsonPayload = objectMapper.writeValueAsString(req != null ? req : new AssignmentRejectRequest());
            HttpRequest request = newRequestBuilder()
                    .uri(rejectUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), AssignmentRejectResponse.class);
            } else {
                return new AssignmentRejectResponse(assignmentId, false, false, "HTTP " + response.statusCode());
            }
        } catch (Exception e) {
            log.warn("Error rejecting assignment: {}", e.getMessage());
            return new AssignmentRejectResponse(assignmentId, false, false, e.getMessage());
        }
    }

    /**
     * Reports step-level progress telemetry from an executing worker.
     */
    public AssignmentProgressResponseDto reportAssignmentProgress(String assignmentId,
            AssignmentProgressRequestDto req) {
        if (sessionToken == null || sessionToken.isBlank()) {
            return new AssignmentProgressResponseDto(false, false, "No active session");
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI progressUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/"
                + assignmentId + "/progress");

        try {
            String jsonPayload = objectMapper
                    .writeValueAsString(req != null ? req : new AssignmentProgressRequestDto());
            HttpRequest request = newRequestBuilder()
                    .uri(progressUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), AssignmentProgressResponseDto.class);
            } else if (response.statusCode() == 409) {
                log.warn("Assignment progress update fenced with HTTP 409: {}", response.body());
                return new AssignmentProgressResponseDto(false, false, "FENCED");
            } else {
                log.warn("Assignment progress returned HTTP {}: {}", response.statusCode(), response.body());
                return new AssignmentProgressResponseDto(false, false, "HTTP " + response.statusCode());
            }
        } catch (Exception e) {
            log.warn("Error reporting assignment progress: {}", e.getMessage());
            return new AssignmentProgressResponseDto(false, false, e.getMessage());
        }
    }

    /**
     * Publishes a Self-Healing proposal through the authenticated Control Plane Grid channel.
     */
    public com.openautomate.dto.grid.RemoteHealingProposalResponseDto publishHealingProposal(
            String assignmentId,
            com.openautomate.dto.grid.RemoteHealingProposalRequestDto req) {
        if (sessionToken == null || sessionToken.isBlank()) {
            return new com.openautomate.dto.grid.RemoteHealingProposalResponseDto(false, null, "NO_SESSION", "No active session");
        }
        String baseUrl = properties.getControlPlaneUrl();
        URI uri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId()
                + "/assignments/" + assignmentId + "/healing-proposals");
        try {
            String jsonPayload = objectMapper.writeValueAsString(req);
            HttpRequest.Builder builder = newRequestBuilder()
                    .uri(uri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId());
            if (req != null && req.getIdempotencyKey() != null && !req.getIdempotencyKey().isBlank()) {
                builder.header("Idempotency-Key", req.getIdempotencyKey());
            }
            HttpRequest request = builder.POST(HttpRequest.BodyPublishers.ofString(jsonPayload)).build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 || response.statusCode() == 201) {
                return objectMapper.readValue(response.body(), com.openautomate.dto.grid.RemoteHealingProposalResponseDto.class);
            }
            return new com.openautomate.dto.grid.RemoteHealingProposalResponseDto(
                    false, null, "HTTP_" + response.statusCode(), response.body());
        } catch (Exception e) {
            log.warn("Error publishing healing proposal for assignment [{}]: {}", assignmentId, e.getMessage());
            return new com.openautomate.dto.grid.RemoteHealingProposalResponseDto(
                    false, null, "TRANSPORT_ERROR", e.getMessage());
        }
    }

    /**
     * Downloads an authorized project resource for an assignment from the Control
     * Plane into destinationFile.
     * Streams the response directly to disk without intermediate buffering in
     * memory.
     */
    public boolean downloadAssignmentResource(String assignmentId, String relativePath,
            java.nio.file.Path destinationFile) {
        if (sessionToken == null || sessionToken.isBlank()) {
            throw new IllegalStateException("No active session token to download assignment resource");
        }

        String baseUrl = properties.getControlPlaneUrl();
        String encodedPath = java.net.URLEncoder.encode(relativePath, java.nio.charset.StandardCharsets.UTF_8);
        URI resourceUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId()
                + "/assignments/" + assignmentId + "/resources?path=" + encodedPath);

        try {
            HttpRequest request = newRequestBuilder()
                    .uri(resourceUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .GET()
                    .build();

            if (destinationFile.getParent() != null) {
                java.nio.file.Files.createDirectories(destinationFile.getParent());
            }

            // Stream into a unique .part file first to prevent partial/truncated downloads
            // from being consumed
            java.nio.file.Path partFile = destinationFile
                    .resolveSibling(destinationFile.getFileName().toString() + ".part." + java.util.UUID.randomUUID());

            try {
                HttpResponse<java.nio.file.Path> response = httpClient.send(
                        request,
                        HttpResponse.BodyHandlers.ofFile(partFile,
                                java.nio.file.StandardOpenOption.CREATE_NEW,
                                java.nio.file.StandardOpenOption.WRITE));

                if (response.statusCode() == 200) {
                    try {
                        java.nio.file.Files.move(partFile, destinationFile,
                                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    } catch (java.io.IOException moveEx) {
                        // Fallback to non-atomic replace if atomic move is not supported across
                        // filesystem boundaries
                        java.nio.file.Files.move(partFile, destinationFile,
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                    log.info("Downloaded assignment resource '{}' to '{}'", relativePath, destinationFile);
                    return true;
                } else {
                    log.warn("Failed to download assignment resource '{}', HTTP status: {}", relativePath,
                            response.statusCode());
                    try {
                        java.nio.file.Files.deleteIfExists(partFile);
                        java.nio.file.Files.deleteIfExists(destinationFile);
                    } catch (Exception ignored) {
                    }
                    return false;
                }
            } catch (Exception streamEx) {
                try {
                    java.nio.file.Files.deleteIfExists(partFile);
                    java.nio.file.Files.deleteIfExists(destinationFile);
                } catch (Exception ignored) {
                }
                throw streamEx;
            }
        } catch (Exception e) {
            log.error("Error downloading assignment resource '{}': {}", relativePath, e.getMessage(), e);
            try {
                java.nio.file.Files.deleteIfExists(destinationFile);
            } catch (Exception ignored) {
            }
            return false;
        }
    }

    /**
     * Finalizes execution completion from a worker, reporting final status and step
     * outcomes.
     */
    public AssignmentCompleteResponseDto completeAssignment(String assignmentId, AssignmentCompleteRequestDto req) {
        if (sessionToken == null || sessionToken.isBlank()) {
            return new AssignmentCompleteResponseDto(false, req != null ? req.getExecutionId() : null, "ERROR",
                    "No active session");
        }

        String baseUrl = properties.getControlPlaneUrl();
        URI completeUri = URI.create(baseUrl + "/api/v1/grid/workers/" + properties.getWorkerId() + "/assignments/"
                + assignmentId + "/complete");

        try {
            String jsonPayload = objectMapper
                    .writeValueAsString(req != null ? req : new AssignmentCompleteRequestDto());
            HttpRequest request = newRequestBuilder()
                    .uri(completeUri)
                    .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                    .header("Authorization", "Bearer " + sessionToken)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .header("X-Worker-Id", properties.getWorkerId())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                return objectMapper.readValue(response.body(), AssignmentCompleteResponseDto.class);
            } else if (response.statusCode() == 409) {
                log.warn("Assignment complete submission fenced with HTTP 409: {}", response.body());
                return new AssignmentCompleteResponseDto(false, req != null ? req.getExecutionId() : null, "FENCED",
                        "Execution claim is fenced");
            } else {
                log.warn("Assignment complete returned HTTP {}: {}", response.statusCode(), response.body());
                return new AssignmentCompleteResponseDto(false, req != null ? req.getExecutionId() : null, "ERROR",
                        "HTTP " + response.statusCode());
            }
        } catch (Exception e) {
            log.warn("Error submitting assignment completion: {}", e.getMessage());
            return new AssignmentCompleteResponseDto(false, req != null ? req.getExecutionId() : null, "ERROR",
                    e.getMessage());
        }
    }

    /**
     * Streams an execution artifact to the Control Plane using multipart form-data.
     * The file payload is streamed via NIO channels without buffering into heap
     * memory.
     */
    public ArtifactUploadResponseDto uploadArtifact(String assignmentId,
            String uploadToken,
            String artifactType,
            String idempotencyKey,
            String filename,
            String contentType,
            java.nio.file.Path file,
            String expectedSha256,
            Integer stepIndex,
            Integer dataIterationIndex,
            String phase) {
        return uploadArtifact(assignmentId, uploadToken, artifactType, idempotencyKey, filename,
                contentType, file, expectedSha256, stepIndex, dataIterationIndex, phase, null);
    }

    public ArtifactUploadResponseDto uploadArtifact(String assignmentId,
            String uploadToken,
            String artifactType,
            String idempotencyKey,
            String filename,
            String contentType,
            java.nio.file.Path file,
            String expectedSha256,
            Integer stepIndex,
            Integer dataIterationIndex,
            String phase,
            String invocationId) {
        if (uploadToken == null || uploadToken.isBlank()) {
            log.warn("Cannot upload artifact for assignment [{}]: upload token is missing", assignmentId);
            ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
            res.setAssignmentId(assignmentId);
            res.setArtifactType(artifactType);
            res.setUploadStatus("FAILED");
            res.setMessage("Missing upload token");
            return res;
        }

        if (file == null || !java.nio.file.Files.isRegularFile(file)) {
            log.warn("Cannot upload artifact for assignment [{}]: file does not exist at {}", assignmentId, file);
            ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
            res.setAssignmentId(assignmentId);
            res.setArtifactType(artifactType);
            res.setUploadStatus("FAILED");
            res.setMessage("File does not exist: " + file);
            return res;
        }

        String baseUrl = properties.getControlPlaneUrl();
        StringBuilder uriBuilder = new StringBuilder(baseUrl)
                .append("/api/v1/grid/workers/")
                .append(properties.getWorkerId())
                .append("/assignments/")
                .append(assignmentId)
                .append("/artifacts?artifactType=")
                .append(java.net.URLEncoder.encode(artifactType != null ? artifactType : "OTHER",
                        java.nio.charset.StandardCharsets.UTF_8));

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            uriBuilder.append("&idempotencyKey=")
                    .append(java.net.URLEncoder.encode(idempotencyKey, java.nio.charset.StandardCharsets.UTF_8));
        }
        if (expectedSha256 != null && !expectedSha256.isBlank()) {
            uriBuilder.append("&sha256=")
                    .append(java.net.URLEncoder.encode(expectedSha256, java.nio.charset.StandardCharsets.UTF_8));
        }
        if (stepIndex != null) {
            uriBuilder.append("&stepIndex=").append(stepIndex);
        }
        if (dataIterationIndex != null) {
            uriBuilder.append("&dataIterationIndex=").append(dataIterationIndex);
        }
        if (phase != null && !phase.isBlank()) {
            uriBuilder.append("&phase=")
                    .append(java.net.URLEncoder.encode(phase, java.nio.charset.StandardCharsets.UTF_8));
        }
        if (invocationId != null && !invocationId.isBlank()) {
            uriBuilder.append("&invocationId=")
                    .append(java.net.URLEncoder.encode(invocationId, java.nio.charset.StandardCharsets.UTF_8));
        }

        URI uploadUri = URI.create(uriBuilder.toString());
        String safeFilename = (filename != null && !filename.isBlank()) ? filename : file.getFileName().toString();
        String safeContentType = (contentType != null && !contentType.isBlank()) ? contentType
                : "application/octet-stream";

        int maxRetries = 3;
        long initialIntervalMs = properties.getRetry() != null ? properties.getRetry().getInitialIntervalMs() : 1000L;
        ArtifactUploadResponseDto lastFailure = null;

        for (int attempt = 1; attempt <= 1 + maxRetries; attempt++) {
            String boundary = "----OpenAutomateBoundary" + java.util.UUID.randomUUID().toString().replace("-", "");
            String prefix = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + safeFilename + "\"\r\n"
                    + "Content-Type: " + safeContentType + "\r\n\r\n";
            String suffix = "\r\n--" + boundary + "--\r\n";

            try {
                HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.concat(
                        HttpRequest.BodyPublishers
                                .ofByteArray(prefix.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                        HttpRequest.BodyPublishers.ofFile(file),
                        HttpRequest.BodyPublishers
                                .ofByteArray(suffix.getBytes(java.nio.charset.StandardCharsets.UTF_8)));

                HttpRequest.Builder reqBuilder = newRequestBuilder()
                        .uri(uploadUri)
                        .timeout(Duration.ofSeconds(properties.getHttp().getReadTimeoutSeconds()))
                        .header("X-Artifact-Upload-Token", uploadToken)
                        .header("X-Worker-Id", properties.getWorkerId())
                        .header("User-Agent", USER_AGENT)
                        .header("Accept", "application/json")
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(bodyPublisher);

                if (sessionToken != null && !sessionToken.isBlank()) {
                    reqBuilder.header("Authorization", "Bearer " + sessionToken);
                }

                HttpResponse<String> response = httpClient.send(reqBuilder.build(),
                        HttpResponse.BodyHandlers.ofString());
                int sc = response.statusCode();

                if (sc == 200 || sc == 201) {
                    return objectMapper.readValue(response.body(), ArtifactUploadResponseDto.class);
                }

                if (sc == 409) {
                    log.warn("Artifact upload returned HTTP 409 (Conflict/Fenced) for assignment [{}]: {}",
                            assignmentId, response.body());
                    ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
                    res.setAssignmentId(assignmentId);
                    res.setArtifactType(artifactType);
                    res.setUploadStatus("FAILED");
                    res.setMessage("HTTP 409: " + response.body());
                    return res;
                }

                if (sc == 401 || sc == 403 || sc == 404 || sc == 413 || sc == 422) {
                    log.warn("Artifact upload non-retryable client error HTTP {} for assignment [{}]: {}", sc,
                            assignmentId, response.body());
                    ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
                    res.setAssignmentId(assignmentId);
                    res.setArtifactType(artifactType);
                    res.setUploadStatus("FAILED");
                    res.setMessage("HTTP " + sc + ": " + response.body());
                    return res;
                }

                if (sc >= 500) {
                    String msg = "HTTP " + sc + ": " + response.body();
                    log.warn("Transient artifact upload failure (attempt {}/{}) for assignment [{}]: {}",
                            attempt, 1 + maxRetries, assignmentId, msg);
                    ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
                    res.setAssignmentId(assignmentId);
                    res.setArtifactType(artifactType);
                    res.setUploadStatus("FAILED");
                    res.setMessage(msg);
                    lastFailure = res;
                } else {
                    String msg = "Unexpected HTTP " + sc + ": " + response.body();
                    log.warn("Unexpected artifact upload response HTTP {} for assignment [{}]: {}", sc, assignmentId,
                            response.body());
                    ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
                    res.setAssignmentId(assignmentId);
                    res.setArtifactType(artifactType);
                    res.setUploadStatus("FAILED");
                    res.setMessage(msg);
                    return res;
                }
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                log.warn("Artifact upload interrupted for assignment [{}]", assignmentId);
                ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
                res.setAssignmentId(assignmentId);
                res.setArtifactType(artifactType);
                res.setUploadStatus("FAILED");
                res.setMessage("Upload interrupted");
                return res;
            } catch (Exception e) {
                log.warn("Transient artifact upload exception (attempt {}/{}) for assignment [{}]: {}",
                        attempt, 1 + maxRetries, assignmentId, e.getMessage());
                ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
                res.setAssignmentId(assignmentId);
                res.setArtifactType(artifactType);
                res.setUploadStatus("FAILED");
                res.setMessage(e.getMessage());
                lastFailure = res;
            }

            if (attempt <= maxRetries) {
                long delayMs = initialIntervalMs > 0 ? (initialIntervalMs * (1L << (attempt - 1))) : 0L;
                if (delayMs > 0) {
                    log.info("Backing off for {} ms before artifact upload retry attempt {}/{}", delayMs, attempt + 1,
                            1 + maxRetries);
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        log.warn("Artifact upload retry backoff interrupted for assignment [{}]", assignmentId);
                        ArtifactUploadResponseDto res = new ArtifactUploadResponseDto();
                        res.setAssignmentId(assignmentId);
                        res.setArtifactType(artifactType);
                        res.setUploadStatus("FAILED");
                        res.setMessage("Retry backoff interrupted");
                        return res;
                    }
                }
            }
        }

        log.error("Artifact upload exhausted all {} attempts for assignment [{}]: {}",
                1 + maxRetries, assignmentId, lastFailure != null ? lastFailure.getMessage() : "unknown");
        return lastFailure != null ? lastFailure
                : new ArtifactUploadResponseDto(null, null, assignmentId, artifactType, safeFilename, 0, null, "FAILED",
                        false);
    }

    private static HttpClient buildHttpClient(WorkerProperties properties) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(properties.getHttp().getConnectTimeoutSeconds()));

        SSLContext sslContext = createSslContext(properties.getTls());
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }

        return builder.build();
    }

    private static SSLContext createSslContext(WorkerProperties.TlsProperties tls) {
        if (tls == null) {
            return null;
        }

        if (tls.isTrustAllCertificates()) {
            log.warn("*******************************************************************************");
            log.warn("WARNING: openautomate.worker.tls.trust-all-certificates is ENABLED.");
            log.warn("All SSL/TLS certificates will be trusted without verification. INSECURE FOR PRODUCTION!");
            log.warn("*******************************************************************************");
            try {
                TrustManager[] trustAll = new TrustManager[] {
                        new X509TrustManager() {
                            public X509Certificate[] getAcceptedIssuers() {
                                return new X509Certificate[0];
                            }

                            public void checkClientTrusted(X509Certificate[] certs, String authType) {
                            }

                            public void checkServerTrusted(X509Certificate[] certs, String authType) {
                            }
                        }
                };
                SSLContext sc = SSLContext.getInstance("TLS");
                sc.init(null, trustAll, new java.security.SecureRandom());
                return sc;
            } catch (Exception e) {
                log.error("Failed to initialize trust-all SSLContext", e);
                throw new IllegalStateException("Failed to configure trust-all TLS context", e);
            }
        }

        if (tls.getTrustStorePath() != null && !tls.getTrustStorePath().isBlank()) {
            log.info("Configuring custom TLS TrustStore from path: {}", tls.getTrustStorePath());
            try {
                KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
                char[] password = tls.getTrustStorePassword() != null ? tls.getTrustStorePassword().toCharArray()
                        : null;
                try (InputStream is = new FileInputStream(tls.getTrustStorePath())) {
                    keyStore.load(is, password);
                }
                javax.net.ssl.TrustManagerFactory tmf = javax.net.ssl.TrustManagerFactory.getInstance(
                        javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm());
                tmf.init(keyStore);

                SSLContext sc = SSLContext.getInstance("TLS");
                sc.init(null, tmf.getTrustManagers(), new java.security.SecureRandom());
                return sc;
            } catch (Exception e) {
                log.error("Failed to load TLS TrustStore from {}: {}", tls.getTrustStorePath(), e.getMessage(), e);
                throw new IllegalStateException("Failed to configure custom TLS TrustStore", e);
            }
        }

        return null;
    }
}
