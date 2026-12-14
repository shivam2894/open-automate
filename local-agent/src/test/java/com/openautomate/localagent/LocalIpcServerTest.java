package com.openautomate.localagent;

import com.openautomate.localagent.config.AgentIdentityStore;
import com.openautomate.localagent.config.AgentInstanceLock;
import com.openautomate.localagent.config.AgentSettingsStore;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.credentials.CredentialStoreProvider;
import com.openautomate.localagent.credentials.EphemeralMemoryCredentialStoreProvider;
import com.openautomate.localagent.execution.BrowserProvisioningService;
import com.openautomate.localagent.ipc.AgentRuntimeTelemetry;
import com.openautomate.localagent.ipc.LocalIpcServer;
import com.openautomate.localagent.security.LocalAgentAuthSessionManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LocalIpcServerTest {

    @TempDir
    Path tempDir;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    void ipcServer_enforcesTokenAuth_masksSecrets_andPersistsSettings() throws Exception {
        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(tempDir.toString());
        props.setServerUrl("https://oa.example.test");

        AgentIdentityStore identityStore = new AgentIdentityStore(props, objectMapper);
        AgentSettingsStore settingsStore = new AgentSettingsStore(props, objectMapper);
        AgentInstanceLock lock = new AgentInstanceLock(props);
        BrowserProvisioningService browserSvc = mock(BrowserProvisioningService.class);
        when(browserSvc.detectInstalledEngines()).thenReturn(java.util.List.of());
        when(browserSvc.resolveBrowsersDirectory()).thenReturn(tempDir.resolve("ms-playwright"));

        LocalAgentAuthSessionManager authManager = mock(LocalAgentAuthSessionManager.class);
        CredentialStoreProvider credStore = new EphemeralMemoryCredentialStoreProvider();
        credStore.storeCredential("pa-123", "oat_pa_super_secret_should_never_leak");
        when(authManager.getCredentialStore()).thenReturn(credStore);
        when(authManager.getIncarnationId()).thenReturn("inc-123");

        AgentRuntimeTelemetry telemetry = new AgentRuntimeTelemetry();
        telemetry.addRecentError("heartbeat", "Bearer eyJhbGciOiJIUzI1NiJ9.secret.sig oap_secret_pair_token");

        AtomicBoolean loopStarted = new AtomicBoolean(false);
        AtomicBoolean stopRequested = new AtomicBoolean(false);
        LocalIpcServer server = new LocalIpcServer(
                props,
                identityStore,
                settingsStore,
                lock,
                browserSvc,
                authManager,
                telemetry,
                objectMapper,
                new LocalIpcServer.LifecycleDelegate() {
                    @Override
                    public boolean isDaemonLoopRunning() {
                        return loopStarted.get();
                    }

                    @Override
                    public int getActiveAssignmentsCount() {
                        return 0;
                    }

                    @Override
                    public void startRuntimeAfterPairing() {
                        loopStarted.set(true);
                    }

                    @Override
                    public void requestStop() {
                        stopRequested.set(true);
                    }
                });

        boolean isWin = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        server.start();
        try {
            if (isWin) {
                assertNotNull(server.getWindowsPipeName());
                assertTrue(server.getWindowsPipeName().startsWith("\\\\.\\pipe\\openautomate-local-agent-"));
            } else {
                assertTrue(Files.exists(server.getSocketPath()));
            }
            assertTrue(Files.exists(server.getTokenPath()));
            if (server.getTokenPath().getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Set<PosixFilePermission> perms = Files.getPosixFilePermissions(server.getTokenPath());
                assertFalse(perms.contains(PosixFilePermission.GROUP_READ));
                assertFalse(perms.contains(PosixFilePermission.OTHERS_READ));
            }

            String token = Files.readString(server.getTokenPath(), StandardCharsets.UTF_8).trim();

            // 1. Unauthorized request rejected
            JsonNode unauthResp = sendIpc(server, isWin, Map.of(
                    "id", "1",
                    "authToken", "wrong-token",
                    "method", "getStatus"
            ));
            assertFalse(unauthResp.get("ok").asBoolean());
            assertTrue(unauthResp.get("error").asText().contains("Unauthorized"));

            // 2. Authorized getStatus & exportDiagnostics never expose secrets
            JsonNode statusResp = sendIpc(server, isWin, Map.of(
                    "id", "2",
                    "authToken", token,
                    "method", "getStatus"
            ));
            assertTrue(statusResp.get("ok").asBoolean());
            assertTrue(statusResp.get("data").get("running").asBoolean());
            String rawJson = statusResp.toString();
            assertFalse(rawJson.contains("oat_pa_super_secret"));
            assertFalse(rawJson.contains("oap_secret_pair_token"));
            assertFalse(rawJson.contains(token));

            JsonNode exportResp = sendIpc(server, isWin, Map.of(
                    "id", "3",
                    "authToken", token,
                    "method", "exportDiagnostics"
            ));
            assertTrue(exportResp.get("ok").asBoolean());
            assertTrue(exportResp.get("data").get("redacted").asBoolean());
            assertFalse(exportResp.toString().contains("oap_secret_pair_token"));

            // 3. Settings validation & persistence
            JsonNode badSettings = sendIpc(server, isWin, Map.of(
                    "id", "4",
                    "authToken", token,
                    "method", "updateSettings",
                    "params", Map.of("serverUrl", "ftp://invalid.example")
            ));
            assertFalse(badSettings.get("ok").asBoolean());

            JsonNode goodSettings = sendIpc(server, isWin, Map.of(
                    "id", "5",
                    "authToken", token,
                    "method", "updateSettings",
                    "params", Map.of(
                            "serverUrl", "https://oa.cdac.in",
                            "agentName", "Lab Mac",
                            "theme", "light"
                    )
            ));
            assertTrue(goodSettings.get("ok").asBoolean());
            assertEquals("Lab Mac", settingsStore.load().getAgentName());
            assertEquals("light", settingsStore.load().getTheme());

            // 4. Pairing validation & delegation
            JsonNode pairResp = sendIpc(server, isWin, Map.of(
                    "id", "6",
                    "authToken", token,
                    "method", "pair",
                    "params", Map.of("serverUrl", "https://oa.cdac.in", "pairingToken", "oap_live_123")
            ));
            assertTrue(pairResp.get("ok").asBoolean());
            verify(authManager).pairAndRegister("oap_live_123");
            assertTrue(loopStarted.get());

            // 5. Stop daemon
            JsonNode stopResp = sendIpc(server, isWin, Map.of(
                    "id", "7",
                    "authToken", token,
                    "method", "stopDaemon"
            ));
            assertTrue(stopResp.get("ok").asBoolean());
            Thread.sleep(200);
            assertTrue(stopRequested.get());
        } finally {
            server.stop();
        }
        if (!isWin) {
            assertFalse(Files.exists(server.getSocketPath()));
        }
        assertFalse(Files.exists(server.getTokenPath()));
    }

    private JsonNode sendIpc(LocalIpcServer server, boolean isWin, Map<String, Object> payload) throws Exception {
        String json = objectMapper.writeValueAsString(payload);
        if (isWin) {
            RandomAccessFile pipe = null;
            for (int attempt = 0; attempt < 40; attempt++) {
                try {
                    pipe = new RandomAccessFile(server.getWindowsPipeName(), "rw");
                    break;
                } catch (java.io.FileNotFoundException e) {
                    if (attempt == 39) {
                        throw e;
                    }
                    Thread.sleep(50);
                }
            }
            try (RandomAccessFile activePipe = pipe) {
                activePipe.write((json + "\n").getBytes(StandardCharsets.UTF_8));
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                int b;
                while ((b = activePipe.read()) != -1) {
                    if (b == '\n') {
                        break;
                    }
                    if (b != '\r') {
                        out.write(b);
                    }
                }
                String line = out.toString(StandardCharsets.UTF_8);
                assertFalse(line.isEmpty());
                return objectMapper.readTree(line);
            }
        }
        try (SocketChannel ch = SocketChannel.open(StandardProtocolFamily.UNIX)) {
            ch.connect(UnixDomainSocketAddress.of(server.getSocketPath()));
            BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(Channels.newOutputStream(ch), StandardCharsets.UTF_8));
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(Channels.newInputStream(ch), StandardCharsets.UTF_8));
            writer.write(json);
            writer.newLine();
            writer.flush();
            String line = reader.readLine();
            assertNotNull(line);
            return objectMapper.readTree(line);
        }
    }
}
