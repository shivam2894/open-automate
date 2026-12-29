package com.openautomate.localagent.ipc;

import com.openautomate.localagent.security.SecretMasker;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe runtime telemetry for the Local Agent daemon and its local IPC server.
 * All error messages are scrubbed through {@link SecretMasker}.
 */
@Component
public class AgentRuntimeTelemetry {

    public enum ConnectionState {
        UNPAIRED,
        STANDBY,
        CONNECTING,
        ONLINE,
        OFFLINE_RETRYING,
        AUTH_INVALID
    }

    public enum ProvisioningState {
        IDLE,
        PROVISIONING,
        SUCCEEDED,
        FAILED
    }

    private static final int MAX_RECENT_ERRORS = 25;

    private final AtomicReference<ConnectionState> connectionState = new AtomicReference<>(ConnectionState.STANDBY);
    private final AtomicReference<Instant> lastHeartbeatAt = new AtomicReference<>(null);
    private final AtomicReference<String> lastHeartbeatError = new AtomicReference<>(null);
    private final AtomicReference<ProvisioningState> provisioningState = new AtomicReference<>(ProvisioningState.IDLE);
    private final AtomicReference<String> provisioningTarget = new AtomicReference<>(null);
    private final AtomicReference<String> provisioningError = new AtomicReference<>(null);
    private final Deque<Map<String, String>> recentErrors = new ConcurrentLinkedDeque<>();

    public ConnectionState getConnectionState() {
        return connectionState.get();
    }

    public void setConnectionState(ConnectionState state) {
        connectionState.set(state);
    }

    public Instant getLastHeartbeatAt() {
        return lastHeartbeatAt.get();
    }

    public void recordHeartbeatSuccess() {
        lastHeartbeatAt.set(Instant.now());
        lastHeartbeatError.set(null);
        connectionState.set(ConnectionState.ONLINE);
    }

    public void recordHeartbeatFailure(String rawError, boolean authInvalid) {
        String masked = SecretMasker.mask(rawError != null ? rawError : "Heartbeat failed");
        lastHeartbeatError.set(masked);
        connectionState.set(authInvalid ? ConnectionState.AUTH_INVALID : ConnectionState.OFFLINE_RETRYING);
        addRecentError("heartbeat", masked);
    }

    public String getLastHeartbeatError() {
        return lastHeartbeatError.get();
    }

    public ProvisioningState getProvisioningState() {
        return provisioningState.get();
    }

    public void setProvisioningState(ProvisioningState state, String target, String error) {
        provisioningState.set(state);
        provisioningTarget.set(target);
        provisioningError.set(error != null ? SecretMasker.mask(error) : null);
        if (state == ProvisioningState.FAILED && error != null) {
            addRecentError("browser-provisioning", error);
        }
    }

    public String getProvisioningTarget() {
        return provisioningTarget.get();
    }

    public String getProvisioningError() {
        return provisioningError.get();
    }

    public void addRecentError(String source, String rawMessage) {
        String masked = SecretMasker.mask(rawMessage != null ? rawMessage : "Unknown error");
        recentErrors.addFirst(Map.of(
                "timestamp", Instant.now().toString(),
                "source", source != null ? source : "daemon",
                "message", masked
        ));
        while (recentErrors.size() > MAX_RECENT_ERRORS) {
            recentErrors.pollLast();
        }
    }

    public List<Map<String, String>> getRecentErrors() {
        return new ArrayList<>(recentErrors);
    }
}
