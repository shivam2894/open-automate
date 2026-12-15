package com.openautomate.localagent.ipc;

import com.openautomate.localagent.config.AgentIdentityStore;
import com.openautomate.localagent.config.AgentInstanceLock;
import com.openautomate.localagent.config.AgentSettingsStore;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.execution.BrowserProvisioningService;
import com.openautomate.localagent.security.LocalAgentAuthSessionManager;
import com.openautomate.localagent.security.SecretMasker;
import com.openautomate.model.execution.BrowserEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Zero-TCP local IPC server for desktop GUI-to-daemon communication.
 *
 * Uses a Unix domain socket ({@code <stateDir>/agent.sock}) with owner-only (0600)
 * permissions where POSIX permissions are supported, plus a per-session 256-bit
 * random authentication token ({@code <stateDir>/ipc.token}) verified in constant time.
 *
 * Never opens an inbound TCP port and never returns pairing tokens, agent credentials,
 * session tokens, or cancel-ack tokens.
 */
public class LocalIpcServer {

    private static final Logger log = LoggerFactory.getLogger(LocalIpcServer.class);
    private static final String SOCKET_FILENAME = "agent.sock";
    private static final String TOKEN_FILENAME = "ipc.token";
    private static final int MAX_REQUEST_BYTES = 65_536;

    public interface LifecycleDelegate {
        boolean isDaemonLoopRunning();
        int getActiveAssignmentsCount();
        void startRuntimeAfterPairing();
        default void stopDaemonLoopForUnpair() {}
        void requestStop();
    }

    private final LocalAgentProperties properties;
    private final AgentIdentityStore identityStore;
    private final AgentSettingsStore settingsStore;
    private final AgentInstanceLock instanceLock;
    private final BrowserProvisioningService browserProvisioningService;
    private final LocalAgentAuthSessionManager authManager;
    private final AgentRuntimeTelemetry telemetry;
    private final ObjectMapper objectMapper;
    private final LifecycleDelegate lifecycleDelegate;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean provisioningLock = new AtomicBoolean(false);
    private final SecureRandom secureRandom = new SecureRandom();

    private ServerSocketChannel serverChannel;
    private ExecutorService acceptExecutor;
    private ExecutorService clientExecutor;
    private byte[] expectedTokenBytes;
    private Path socketPath;
    private Path tokenPath;
    private String windowsPipeName;

    public LocalIpcServer(
            LocalAgentProperties properties,
            AgentIdentityStore identityStore,
            AgentSettingsStore settingsStore,
            AgentInstanceLock instanceLock,
            BrowserProvisioningService browserProvisioningService,
            LocalAgentAuthSessionManager authManager,
            AgentRuntimeTelemetry telemetry,
            ObjectMapper objectMapper,
            LifecycleDelegate lifecycleDelegate) {
        this.properties = properties;
        this.identityStore = identityStore;
        this.settingsStore = settingsStore;
        this.instanceLock = instanceLock;
        this.browserProvisioningService = browserProvisioningService;
        this.authManager = authManager;
        this.telemetry = telemetry;
        this.objectMapper = objectMapper;
        this.lifecycleDelegate = lifecycleDelegate;
    }

    public synchronized void start() {
        if (running.get()) {
            return;
        }
        Path stateDir = properties.resolveStateDirectory();
        try {
            if (Files.isSymbolicLink(stateDir)) {
                throw new IllegalStateException("Refusing to use symlinked state directory for IPC: " + stateDir);
            }
            Files.createDirectories(stateDir);
            restrictDirectoryPermissions(stateDir);

            socketPath = stateDir.resolve(SOCKET_FILENAME);
            tokenPath = stateDir.resolve(TOKEN_FILENAME);

            if (Files.isSymbolicLink(tokenPath)) {
                throw new IllegalStateException("Refusing to write IPC token to symlink: " + tokenPath);
            }

            String token = generateToken();
            expectedTokenBytes = token.getBytes(StandardCharsets.UTF_8);
            Files.writeString(tokenPath, token, StandardCharsets.UTF_8);
            restrictOwnerOnlyPermissions(tokenPath);

            running.set(true);
            acceptExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "local-agent-ipc-accept");
                t.setDaemon(true);
                return t;
            });
            clientExecutor = Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "local-agent-ipc-client");
                t.setDaemon(true);
                return t;
            });

            if (isWindows()) {
                windowsPipeName = WindowsNamedPipeIpcTransport.resolvePipeName(stateDir);
                acceptExecutor.submit(() -> WindowsNamedPipeIpcTransport.serveLoop(
                        windowsPipeName, running, clientExecutor, this::processRequestLineToJson));
                log.info("Local Agent IPC server listening on Windows Named Pipe: {}", windowsPipeName);
            } else {
                if (Files.isSymbolicLink(socketPath)) {
                    Files.deleteIfExists(socketPath);
                } else {
                    Files.deleteIfExists(socketPath);
                }
                serverChannel = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
                serverChannel.bind(UnixDomainSocketAddress.of(socketPath));
                restrictOwnerOnlyPermissions(socketPath);
                acceptExecutor.submit(this::acceptLoop);
                log.info("Local Agent IPC server listening on Unix domain socket: {}", socketPath);
            }
        } catch (Exception e) {
            stop();
            throw new IllegalStateException("Failed to start Local Agent IPC server: " + e.getMessage(), e);
        }
    }

    public synchronized void stop() {
        running.set(false);
        if (serverChannel != null) {
            try {
                serverChannel.close();
            } catch (IOException ignored) {
            }
            serverChannel = null;
        }
        if (acceptExecutor != null) {
            acceptExecutor.shutdownNow();
            acceptExecutor = null;
        }
        if (clientExecutor != null) {
            clientExecutor.shutdownNow();
            clientExecutor = null;
        }
        if (tokenPath != null) {
            try {
                Files.deleteIfExists(tokenPath);
            } catch (IOException ignored) {
            }
        }
        if (socketPath != null) {
            try {
                Files.deleteIfExists(socketPath);
            } catch (IOException ignored) {
            }
        }
    }

    public Path getSocketPath() {
        return socketPath;
    }

    public Path getTokenPath() {
        return tokenPath;
    }

    public String getWindowsPipeName() {
        return windowsPipeName;
    }

    private void acceptLoop() {
        while (running.get() && serverChannel != null && serverChannel.isOpen()) {
            try {
                SocketChannel client = serverChannel.accept();
                if (client != null && clientExecutor != null && !clientExecutor.isShutdown()) {
                    clientExecutor.submit(() -> handleClient(client));
                }
            } catch (IOException e) {
                if (running.get()) {
                    log.debug("IPC accept loop interrupted: {}", e.getMessage());
                }
            }
        }
    }

    private void handleClient(SocketChannel channel) {
        try (SocketChannel ch = channel;
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(Channels.newInputStream(ch), StandardCharsets.UTF_8));
             BufferedWriter writer = new BufferedWriter(
                     new OutputStreamWriter(Channels.newOutputStream(ch), StandardCharsets.UTF_8))) {

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_BYTES) {
                    writeResponse(writer, null, false, null, "IPC request exceeds maximum size");
                    continue;
                }
                if (line.isBlank()) {
                    continue;
                }
                processRequestLine(line, writer);
            }
        } catch (IOException e) {
            log.debug("IPC client disconnected: {}", e.getMessage());
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    String processRequestLineToJson(String line) {
        if (line == null || line.getBytes(StandardCharsets.UTF_8).length > MAX_REQUEST_BYTES) {
            return buildJsonResponse(null, false, null, "IPC request exceeds maximum size");
        }
        String id = null;
        try {
            JsonNode root = objectMapper.readTree(line);
            if (root.hasNonNull("id")) {
                id = root.get("id").asText();
            }
            String providedToken = root.hasNonNull("authToken") ? root.get("authToken").asText() : "";
            byte[] providedBytes = providedToken.getBytes(StandardCharsets.UTF_8);
            if (expectedTokenBytes == null || !MessageDigest.isEqual(expectedTokenBytes, providedBytes)) {
                return buildJsonResponse(id, false, null, "Unauthorized IPC request");
            }
            String method = root.hasNonNull("method") ? root.get("method").asText().trim() : "";
            JsonNode params = root.has("params") ? root.get("params") : objectMapper.createObjectNode();

            Object result = dispatch(method, params);
            return buildJsonResponse(id, true, result, null);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return buildJsonResponse(id, false, null, SecretMasker.mask(e.getMessage()));
        } catch (Exception e) {
            telemetry.addRecentError("ipc", e.getMessage());
            return buildJsonResponse(id, false, null, "IPC internal error: " + SecretMasker.mask(e.getMessage()));
        }
    }

    private String buildJsonResponse(String id, boolean ok, Object data, String error) {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", id);
        resp.put("ok", ok);
        if (ok) {
            resp.put("data", data);
        } else {
            resp.put("error", error != null ? error : "Unknown error");
        }
        return objectMapper.writeValueAsString(resp);
    }

    void processRequestLine(String line, BufferedWriter writer) throws IOException {
        writer.write(processRequestLineToJson(line));
        writer.newLine();
        writer.flush();
    }

    Object dispatch(String method, JsonNode params) {
        return switch (method) {
            case "ping" -> Map.of("pong", true, "timestamp", Instant.now().toString());
            case "getStatus" -> buildStatusPayload();
            case "getDiagnostics" -> buildDiagnosticsPayload();
            case "exportDiagnostics" -> buildDiagnosticsExportPayload();
            case "getSettings" -> settingsStore.load();
            case "updateSettings" -> handleUpdateSettings(params);
            case "pair" -> handlePair(params);
            case "unpair" -> handleUnpair();
            case "startDaemon" -> {
                if (!lifecycleDelegate.isDaemonLoopRunning() && identityStore.load().isPresent()) {
                    lifecycleDelegate.startRuntimeAfterPairing();
                }
                yield buildStatusPayload();
            }
            case "installBrowsers" -> handleInstallBrowsers(params);
            case "stopDaemon" -> {
                Thread stopper = new Thread(() -> {
                    try {
                        Thread.sleep(120);
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                    lifecycleDelegate.requestStop();
                }, "local-agent-ipc-stop");
                stopper.setDaemon(true);
                stopper.start();
                yield Map.of("stopping", true);
            }
            default -> throw new IllegalArgumentException("Unsupported IPC method: " + method);
        };
    }

    Map<String, Object> buildStatusPayload() {
        Optional<AgentIdentityStore.AgentIdentityRecord> identityOpt = identityStore.load();
        AgentSettingsStore.AgentSettings settings = settingsStore.load();
        List<BrowserEngine> installed = browserProvisioningService.detectInstalledEngines();
        boolean paired = identityOpt.isPresent();
        boolean credentialPresent = false;
        if (paired) {
            try {
                credentialPresent = authManager.getCredentialStore()
                        .retrieveCredential(identityOpt.get().getWorkerId())
                        .isPresent();
            } catch (Exception ignored) {
            }
        }

        String effectiveServerUrl = identityOpt
                .map(AgentIdentityStore.AgentIdentityRecord::getServerUrl)
                .filter(s -> s != null && !s.isBlank())
                .orElse(settings.getServerUrl());
        String effectiveName = identityOpt
                .map(AgentIdentityStore.AgentIdentityRecord::getAgentName)
                .filter(s -> s != null && !s.isBlank())
                .orElse(settings.getAgentName());

        Map<String, String> browserStatuses = new LinkedHashMap<>();
        String activeProvTarget = telemetry.getProvisioningTarget();
        boolean isProvisioning = telemetry.getProvisioningState() == AgentRuntimeTelemetry.ProvisioningState.PROVISIONING;
        boolean provFailed = telemetry.getProvisioningState() == AgentRuntimeTelemetry.ProvisioningState.FAILED;

        for (BrowserEngine engine : List.of(BrowserEngine.CHROMIUM, BrowserEngine.FIREFOX, BrowserEngine.WEBKIT)) {
            if (isProvisioning && ("ALL".equals(activeProvTarget) || engine.name().equals(activeProvTarget))) {
                browserStatuses.put(engine.name(), "PROVISIONING");
            } else if (installed.contains(engine)) {
                browserStatuses.put(engine.name(), "INSTALLED");
            } else if (provFailed && ("ALL".equals(activeProvTarget) || engine.name().equals(activeProvTarget))) {
                browserStatuses.put(engine.name(), "FAILED");
            } else {
                browserStatuses.put(engine.name(), "MISSING");
            }
        }

        boolean loopRunning = lifecycleDelegate.isDaemonLoopRunning();
        boolean personalAgentAvailable = loopRunning
                && paired
                && credentialPresent
                && telemetry.getConnectionState() == AgentRuntimeTelemetry.ConnectionState.ONLINE
                && !installed.isEmpty();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("running", true);
        out.put("daemonLoopRunning", loopRunning);
        out.put("agentVersion", properties.getAgentVersion());
        out.put("protocolVersion", properties.getProtocolVersion());
        out.put("os", System.getProperty("os.name", "Unknown"));
        out.put("arch", System.getProperty("os.arch", "Unknown"));
        out.put("javaVersion", System.getProperty("java.version", "Unknown"));
        out.put("paired", paired);
        out.put("workerId", identityOpt.map(AgentIdentityStore.AgentIdentityRecord::getWorkerId).orElse(null));
        out.put("incarnationId", authManager.getIncarnationId());
        out.put("agentName", effectiveName);
        out.put("serverUrl", effectiveServerUrl);
        out.put("connectionState", telemetry.getConnectionState().name());
        out.put("lastHeartbeatAt", telemetry.getLastHeartbeatAt() != null ? telemetry.getLastHeartbeatAt().toString() : null);
        out.put("lastHeartbeatError", telemetry.getLastHeartbeatError());
        out.put("activeAssignments", lifecycleDelegate.getActiveAssignmentsCount());
        out.put("maxConcurrency", properties.getMaxConcurrency());
        out.put("credentialStoreType", identityOpt
                .map(AgentIdentityStore.AgentIdentityRecord::getCredentialProviderType)
                .orElseGet(() -> authManager.getCredentialStore().getProviderType()));
        out.put("credentialPresent", credentialPresent);
        out.put("installedBrowsers", installed.stream().map(Enum::name).toList());
        out.put("browserStatuses", browserStatuses);
        out.put("browserProvisioningState", telemetry.getProvisioningState().name());
        out.put("browserProvisioningTarget", telemetry.getProvisioningTarget());
        out.put("browserProvisioningError", telemetry.getProvisioningError());
        out.put("personalAgentAvailable", personalAgentAvailable);
        out.put("stateDir", properties.resolveStateDirectory().toString());
        out.put("browsersDir", browserProvisioningService.resolveBrowsersDirectory().toString());
        out.put("recentErrors", telemetry.getRecentErrors());
        return out;
    }

    Map<String, Object> buildDiagnosticsPayload() {
        Map<String, Object> status = buildStatusPayload();
        Path stateDir = properties.resolveStateDirectory();
        boolean stateDirExists = Files.isDirectory(stateDir);
        boolean stateDirWritable = stateDirExists && Files.isWritable(stateDir);
        List<String> suggestions = new ArrayList<>();

        if (!Boolean.TRUE.equals(status.get("paired"))) {
            suggestions.add("Connect this computer in Connect / Pair Computer using a one-time pairing token from OpenAutomate.");
        }
        @SuppressWarnings("unchecked")
        List<String> browsers = (List<String>) status.get("installedBrowsers");
        if (browsers == null || browsers.isEmpty()) {
            suggestions.add("Install at least Chromium in Browser Management before running tests on My Local PC.");
        }
        String conn = String.valueOf(status.get("connectionState"));
        if ("AUTH_INVALID".equals(conn)) {
            suggestions.add("Agent credentials were revoked or rejected by the Control Plane. Unpair and re-pair this computer.");
        } else if ("OFFLINE_RETRYING".equals(conn)) {
            suggestions.add("Verify the Control Plane server URL and outbound HTTPS/HTTP network connectivity.");
        }
        if (!stateDirWritable) {
            suggestions.add("Ensure the agent state directory is writable by your user account.");
        }

        Map<String, Object> diag = new LinkedHashMap<>(status);
        diag.put("stateDirHealthy", stateDirExists && stateDirWritable);
        diag.put("stateDirWritable", stateDirWritable);
        diag.put("anotherInstanceLockHeld", instanceLock.isHeldByAnotherProcess());
        diag.put("suggestions", suggestions);
        return diag;
    }

    Map<String, Object> buildDiagnosticsExportPayload() {
        Map<String, Object> diag = buildDiagnosticsPayload();
        diag.put("exportedAt", Instant.now().toString());
        diag.put("redacted", true);
        return diag;
    }

    private AgentSettingsStore.AgentSettings handleUpdateSettings(JsonNode params) {
        AgentSettingsStore.AgentSettings current = settingsStore.load();
        if (params.hasNonNull("serverUrl")) {
            current.setServerUrl(params.get("serverUrl").asText());
        }
        if (params.hasNonNull("agentName")) {
            current.setAgentName(params.get("agentName").asText());
        }
        if (params.has("startAtLogin")) {
            current.setStartAtLogin(params.get("startAtLogin").asBoolean());
        }
        if (params.has("autoStartDaemon")) {
            current.setAutoStartDaemon(params.get("autoStartDaemon").asBoolean());
        }
        if (params.hasNonNull("theme")) {
            current.setTheme(params.get("theme").asText());
        }
        if (params.hasNonNull("diagnosticLogging")) {
            current.setDiagnosticLogging(params.get("diagnosticLogging").asText());
        }
        if (params.has("allowSelfSignedTls")) {
            current.setAllowSelfSignedTls(params.get("allowSelfSignedTls").asBoolean(false));
        }
        if (params.hasNonNull("customCaCertPath")) {
            current.setCustomCaCertPath(params.get("customCaCertPath").asText());
        }
        AgentSettingsStore.AgentSettings saved = settingsStore.save(current);
        properties.setServerUrl(saved.getServerUrl());
        if (saved.getAgentName() != null && !saved.getAgentName().isBlank()) {
            properties.setAgentName(saved.getAgentName());
        }
        properties.setAllowSelfSignedTls(saved.isAllowSelfSignedTls());
        properties.setCustomCaCertPath(saved.getCustomCaCertPath());
        return saved;
    }

    private Map<String, Object> handlePair(JsonNode params) {
        String pairingToken = params.hasNonNull("pairingToken") ? params.get("pairingToken").asText().trim() : "";
        if (pairingToken.isBlank()) {
            throw new IllegalArgumentException("Pairing token must not be blank");
        }
        if (params.hasNonNull("serverUrl") && !params.get("serverUrl").asText().isBlank()) {
            String serverUrl = params.get("serverUrl").asText().trim();
            AgentSettingsStore.AgentSettings s = settingsStore.load();
            s.setServerUrl(serverUrl);
            if (params.hasNonNull("agentName")) {
                s.setAgentName(params.get("agentName").asText());
            }
            if (params.has("allowSelfSignedTls")) {
                s.setAllowSelfSignedTls(params.get("allowSelfSignedTls").asBoolean(false));
            }
            if (params.hasNonNull("customCaCertPath")) {
                s.setCustomCaCertPath(params.get("customCaCertPath").asText());
            }
            settingsStore.save(s);
            properties.setServerUrl(s.getServerUrl());
            if (s.getAgentName() != null && !s.getAgentName().isBlank()) {
                properties.setAgentName(s.getAgentName());
            }
            properties.setAllowSelfSignedTls(s.isAllowSelfSignedTls());
            properties.setCustomCaCertPath(s.getCustomCaCertPath());
        }
        authManager.pairAndRegister(pairingToken);
        lifecycleDelegate.startRuntimeAfterPairing();
        return buildStatusPayload();
    }

    private Map<String, Object> handleUnpair() {
        lifecycleDelegate.stopDaemonLoopForUnpair();
        authManager.unpair();
        telemetry.setConnectionState(AgentRuntimeTelemetry.ConnectionState.UNPAIRED);
        return buildStatusPayload();
    }

    private Map<String, Object> handleInstallBrowsers(JsonNode params) {
        if (!provisioningLock.compareAndSet(false, true)) {
            throw new IllegalStateException("Browser provisioning is already in progress");
        }
        List<String> requested = new ArrayList<>();
        if (params.has("browsers") && params.get("browsers").isArray()) {
            for (JsonNode n : params.get("browsers")) {
                if (n.isString()) {
                    requested.add(n.asText());
                }
            }
        }
        String joined = requested.isEmpty() ? "chromium" : String.join(",", requested);
        List<BrowserEngine> engines = BrowserProvisioningService.parseBrowserList(joined);
        String targetLabel = engines.size() > 1 ? "ALL" : engines.get(0).name();
        telemetry.setProvisioningState(AgentRuntimeTelemetry.ProvisioningState.PROVISIONING, targetLabel, null);

        Thread worker = new Thread(() -> {
            try {
                browserProvisioningService.installEngines(engines);
                telemetry.setProvisioningState(AgentRuntimeTelemetry.ProvisioningState.SUCCEEDED, targetLabel, null);
            } catch (Exception e) {
                telemetry.setProvisioningState(AgentRuntimeTelemetry.ProvisioningState.FAILED, targetLabel, e.getMessage());
            } finally {
                provisioningLock.set(false);
            }
        }, "local-agent-browser-install");
        worker.setDaemon(true);
        worker.start();

        return Map.of("started", true, "target", targetLabel);
    }

    private void writeResponse(BufferedWriter writer, String id, boolean ok, Object data, String error) throws IOException {
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("id", id);
        resp.put("ok", ok);
        if (ok) {
            resp.put("data", data);
        } else {
            resp.put("error", error != null ? error : "Unknown error");
        }
        writer.write(objectMapper.writeValueAsString(resp));
        writer.newLine();
        writer.flush();
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private void restrictDirectoryPermissions(Path dir) {
        try {
            if (dir.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(dir, EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE,
                        PosixFilePermission.OWNER_EXECUTE
                ));
            }
        } catch (Exception e) {
            log.debug("Could not set POSIX 0700 permissions on {}: {}", dir, e.getMessage());
        }
    }

    private void restrictOwnerOnlyPermissions(Path file) {
        try {
            if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(file, EnumSet.of(
                        PosixFilePermission.OWNER_READ,
                        PosixFilePermission.OWNER_WRITE
                ));
            }
        } catch (Exception e) {
            log.debug("Could not set POSIX 0600 permissions on {}: {}", file, e.getMessage());
        }
    }
}
