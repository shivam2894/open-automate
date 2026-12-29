package com.openautomate.localagent;

import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.localagent.config.AgentIdentityStore;
import com.openautomate.localagent.config.AgentInstanceLock;
import com.openautomate.localagent.config.AgentSettingsStore;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.execution.ActiveAssignmentContext;
import com.openautomate.localagent.execution.BrowserProvisioningService;
import com.openautomate.localagent.execution.LocalExecutionRunner;
import com.openautomate.localagent.execution.ProcessTreeManager;
import com.openautomate.localagent.ipc.AgentRuntimeTelemetry;
import com.openautomate.localagent.ipc.LocalIpcServer;
import com.openautomate.localagent.net.ControlPlaneException;
import com.openautomate.localagent.net.LocalAgentControlPlaneClient;
import com.openautomate.localagent.security.LocalAgentAuthSessionManager;
import com.openautomate.localagent.security.SecretMasker;
import com.openautomate.model.execution.BrowserEngine;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Manages the Local Agent CLI and runtime lifecycle:
 * - CLI commands: pair, status, unpair, start (default)
 * - 15s Control Plane heartbeat + keyset validation
 * - 15s active assignment lease heartbeat + cancellation/revocation handling
 * - Outbound assignment polling bounded by maxConcurrency + duplicate prevention
 * - Graceful shutdown on SIGTERM / SIGINT
 */
@Component
public class LocalAgentLifecycleManager implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalAgentLifecycleManager.class);
    private static final List<String> SUPPORTED_ENGINES = List.of("CHROMIUM", "FIREFOX", "WEBKIT");

    private final LocalAgentProperties properties;
    private final AgentIdentityStore identityStore;
    private final LocalAgentAuthSessionManager authManager;
    private final LocalAgentControlPlaneClient client;
    private final LocalExecutionRunner executionRunner;
    private final ProcessTreeManager processTreeManager;
    private final BrowserProvisioningService browserProvisioningService;
    private final AgentInstanceLock instanceLock;
    private final AgentSettingsStore settingsStore;
    private final AgentRuntimeTelemetry telemetry;
    private final ObjectMapper objectMapper;

    private final ConcurrentHashMap<String, ActiveAssignmentContext> activeAssignments = new ConcurrentHashMap<>();
    private final Set<String> seenAssignmentIds = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private final AtomicBoolean daemonLoopRunning = new AtomicBoolean(false);
    private final CountDownLatch exitLatch = new CountDownLatch(1);

    private ScheduledExecutorService scheduler;
    private ExecutorService executionPool;
    private LocalIpcServer ipcServer;

    public LocalAgentLifecycleManager(
            LocalAgentProperties properties,
            AgentIdentityStore identityStore,
            LocalAgentAuthSessionManager authManager,
            LocalAgentControlPlaneClient client,
            LocalExecutionRunner executionRunner,
            ProcessTreeManager processTreeManager) {
        this(properties, identityStore, authManager, client, executionRunner, processTreeManager,
                new BrowserProvisioningService(properties), new AgentInstanceLock(properties));
    }

    public LocalAgentLifecycleManager(
            LocalAgentProperties properties,
            AgentIdentityStore identityStore,
            LocalAgentAuthSessionManager authManager,
            LocalAgentControlPlaneClient client,
            LocalExecutionRunner executionRunner,
            ProcessTreeManager processTreeManager,
            BrowserProvisioningService browserProvisioningService,
            AgentInstanceLock instanceLock) {
        this(properties, identityStore, authManager, client, executionRunner, processTreeManager,
                browserProvisioningService, instanceLock,
                new AgentSettingsStore(properties, JsonMapper.builder().build()),
                new AgentRuntimeTelemetry(),
                JsonMapper.builder().build());
    }

    @Autowired
    public LocalAgentLifecycleManager(
            LocalAgentProperties properties,
            AgentIdentityStore identityStore,
            LocalAgentAuthSessionManager authManager,
            LocalAgentControlPlaneClient client,
            LocalExecutionRunner executionRunner,
            ProcessTreeManager processTreeManager,
            BrowserProvisioningService browserProvisioningService,
            AgentInstanceLock instanceLock,
            AgentSettingsStore settingsStore,
            AgentRuntimeTelemetry telemetry,
            ObjectMapper objectMapper) {
        this.properties = properties;
        this.identityStore = identityStore;
        this.authManager = authManager;
        this.client = client;
        this.executionRunner = executionRunner;
        this.processTreeManager = processTreeManager;
        this.browserProvisioningService = browserProvisioningService;
        this.instanceLock = instanceLock;
        this.settingsStore = settingsStore;
        this.telemetry = telemetry;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(ApplicationArguments args) {
        List<String> nonOptionArgs = args.getNonOptionArgs();
        String command = nonOptionArgs.isEmpty() ? "start" : nonOptionArgs.get(0).trim().toLowerCase(Locale.ROOT);

        if ("status".equals(command)) {
            printStatus();
            return;
        }
        if ("version".equals(command) || args.containsOption("version")) {
            log.info("OpenAutomate Local Agent v{} (protocol {})",
                    properties.getAgentVersion(), properties.getProtocolVersion());
            return;
        }
        if ("doctor".equals(command)) {
            printDoctor();
            return;
        }
        if ("install-browsers".equals(command)) {
            String rawBrowsers = args.containsOption("all")
                    ? "all"
                    : (args.containsOption("browsers") && !args.getOptionValues("browsers").isEmpty()
                            ? args.getOptionValues("browsers").get(0)
                            : "chromium");
            browserProvisioningService.installEngines(BrowserProvisioningService.parseBrowserList(rawBrowsers));
            return;
        }
        if ("unpair".equals(command)) {
            authManager.unpair();
            telemetry.setConnectionState(AgentRuntimeTelemetry.ConnectionState.UNPAIRED);
            return;
        }
        if ("standby".equals(command)) {
            startStandbyLoop();
            return;
        }

        String pairToken = resolvePairToken(args);
        if ("pair".equals(command) || pairToken != null) {
            if (pairToken == null || pairToken.isBlank()) {
                throw new IllegalArgumentException("Pairing requires --pair-token=<token> or --token=<token>");
            }
            authManager.pairAndRegister(pairToken);
            if ("pair".equals(command) && !args.containsOption("start")) {
                log.info("Pairing complete. Start the agent with 'start' or without subcommand to run.");
                return;
            }
        }

        // Default 'start' daemon lifecycle
        startRuntimeLoop();
    }

    public void startStandbyLoop() {
        instanceLock.acquire();
        try {
            applySavedSettingsIfUnconfigured();
            telemetry.setConnectionState(identityStore.load().isPresent()
                    ? AgentRuntimeTelemetry.ConnectionState.STANDBY
                    : AgentRuntimeTelemetry.ConnectionState.UNPAIRED);
            startIpcServerIfEnabled();
            log.info("OpenAutomate Local Agent running in GUI standby mode (paired={}).", identityStore.load().isPresent());
            exitLatch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            shutdownGracefully();
        }
    }

    public void startRuntimeLoop() {
        instanceLock.acquire();
        try {
            applySavedSettingsIfUnconfigured();
            startIpcServerIfEnabled();
            browserProvisioningService.ensureDefaultBrowserReady();
            telemetry.setConnectionState(AgentRuntimeTelemetry.ConnectionState.CONNECTING);
            try {
                authManager.establishSession();
                startSchedulerAndPool();
            } catch (ControlPlaneException cpe) {
                if (cpe.isAuthInvalid() && properties.isIpcEnabled()) {
                    log.warn("Stored Local Agent credential was revoked on the Control Plane; clearing local pairing and entering GUI standby mode.");
                    authManager.unpairLocalOnly();
                    telemetry.setConnectionState(AgentRuntimeTelemetry.ConnectionState.UNPAIRED);
                    telemetry.addRecentError("auth", "This computer's access was revoked from the OpenAutomate web app. Generate a new pairing token to reconnect.");
                } else {
                    throw cpe;
                }
            }
            exitLatch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            telemetry.addRecentError("startup", e.getMessage());
            stopIpcServer();
            instanceLock.release();
            throw e;
        }
    }

    private synchronized void startSchedulerAndPool() {
        if (!daemonLoopRunning.compareAndSet(false, true)) {
            return;
        }
        this.scheduler = Executors.newScheduledThreadPool(3, r -> {
            Thread t = new Thread(r, "local-agent-sched");
            t.setDaemon(true);
            return t;
        });
        this.executionPool = Executors.newFixedThreadPool(Math.max(1, properties.getMaxConcurrency()), r -> {
            Thread t = new Thread(r, "local-agent-exec");
            t.setDaemon(true);
            return t;
        });

        long hbSeconds = properties.getHeartbeatIntervalSeconds(); // frozen 15s
        scheduler.scheduleAtFixedRate(this::sendAgentHeartbeatSafe, 0L, hbSeconds, TimeUnit.SECONDS);
        scheduler.scheduleAtFixedRate(this::renewActiveAssignmentLeasesSafe, hbSeconds, hbSeconds, TimeUnit.SECONDS);
        scheduler.scheduleWithFixedDelay(this::pollOnceSafe, 200L, properties.getPollIntervalMs(), TimeUnit.MILLISECONDS);

        log.info("OpenAutomate Local Agent started (workerId={}, incarnationId={}, serverUrl={}, maxConcurrency={})",
                authManager.getWorkerId(), authManager.getIncarnationId(),
                properties.getServerUrl(), properties.getMaxConcurrency());
    }

    private void applySavedSettingsIfUnconfigured() {
        try {
            AgentSettingsStore.AgentSettings saved = settingsStore.load();
            if (saved.getServerUrl() != null && !saved.getServerUrl().isBlank()
                    && "https://egov-oam.pune.cdac.in".equals(properties.getServerUrl())) {
                properties.setServerUrl(saved.getServerUrl());
            }
            if ((properties.getAgentName() == null || properties.getAgentName().isBlank())
                    && saved.getAgentName() != null && !saved.getAgentName().isBlank()) {
                properties.setAgentName(saved.getAgentName());
            }
            if (!properties.isAllowSelfSignedTls() && saved.isAllowSelfSignedTls()) {
                properties.setAllowSelfSignedTls(true);
            }
            if ((properties.getCustomCaCertPath() == null || properties.getCustomCaCertPath().isBlank())
                    && saved.getCustomCaCertPath() != null && !saved.getCustomCaCertPath().isBlank()) {
                properties.setCustomCaCertPath(saved.getCustomCaCertPath());
            }
        } catch (Exception e) {
            log.debug("Could not load saved agent settings: {}", e.getMessage());
        }
    }

    private void startIpcServerIfEnabled() {
        if (!properties.isIpcEnabled() || ipcServer != null) {
            return;
        }
        ipcServer = new LocalIpcServer(
                properties,
                identityStore,
                settingsStore,
                instanceLock,
                browserProvisioningService,
                authManager,
                telemetry,
                objectMapper,
                new LocalIpcServer.LifecycleDelegate() {
                    @Override
                    public boolean isDaemonLoopRunning() {
                        return daemonLoopRunning.get();
                    }

                    @Override
                    public int getActiveAssignmentsCount() {
                        return activeAssignments.size();
                    }

                    @Override
                    public void startRuntimeAfterPairing() {
                        stopDaemonLoop();
                        telemetry.setConnectionState(AgentRuntimeTelemetry.ConnectionState.CONNECTING);
                        authManager.establishSession();
                        startSchedulerAndPool();
                    }

                    @Override
                    public void stopDaemonLoopForUnpair() {
                        for (ActiveAssignmentContext ctx : activeAssignments.values()) {
                            ctx.requestCancellation();
                        }
                        stopDaemonLoop();
                    }

                    @Override
                    public void requestStop() {
                        shutdownGracefully();
                    }
                });
        ipcServer.start();
    }

    private void stopIpcServer() {
        if (ipcServer != null) {
            ipcServer.stop();
            ipcServer = null;
        }
    }

    void sendAgentHeartbeatSafe() {
        if (isBundledAppUninstalled()) {
            log.info("Installed OpenAutomate Local Agent application was removed; shutting down daemon.");
            shutdownGracefully();
            return;
        }
        if (shuttingDown.get() || authManager.isAuthInvalidated()) {
            return;
        }
        try {
            String tok = authManager.ensureAuthenticatedSession();
            Map<String, Object> body = Map.of(
                    "workerIncarnationId", authManager.getIncarnationId(),
                    "activeConcurrency", activeAssignments.size(),
                    "agentVersion", properties.getAgentVersion(),
                    "protocolVersion", properties.getProtocolVersion(),
                    "capabilities", browserProvisioningService.buildCapabilityPayloads()
            );
            Map<String, Object> resp = client.heartbeat(
                    authManager.getWorkerId(), authManager.getIncarnationId(), tok, body);
            authManager.validateKeysetFromMap(resp);
            telemetry.recordHeartbeatSuccess();
        } catch (ControlPlaneException cpe) {
            if (cpe.isAuthInvalid()) {
                telemetry.recordHeartbeatFailure(cpe.getMessage(), true);
                handleAuthInvalidation("agent heartbeat rejected (" + cpe.getStatusCode() + ")");
            } else {
                telemetry.recordHeartbeatFailure(cpe.getMessage(), false);
                log.warn("Agent heartbeat transient error: {}", cpe.getMessage());
            }
        } catch (Exception e) {
            telemetry.recordHeartbeatFailure(e.getMessage(), false);
            log.warn("Agent heartbeat failed: {}", SecretMasker.mask(e.getMessage()));
        }
    }

    void renewActiveAssignmentLeasesSafe() {
        if (activeAssignments.isEmpty()) {
            return;
        }
        String workerId = authManager.getWorkerId();
        String incarnationId = authManager.getIncarnationId();

        for (ActiveAssignmentContext ctx : activeAssignments.values()) {
            try {
                String tok = authManager.getSessionTokenOrNull();
                if (tok == null) {
                    continue;
                }
                LocalAgentControlPlaneClient.AssignmentLeaseResponse resp = client.renewAssignmentLease(
                        workerId, incarnationId, tok,
                        ctx.getAssignmentId(), ctx.getExecutionId(), ctx.getClaimGeneration());
                if (resp != null && resp.isCancellationRequested()) {
                    log.info("Control Plane requested cancellation for assignment={}", ctx.getAssignmentId());
                    ctx.requestCancellation();
                }
            } catch (ControlPlaneException cpe) {
                if (cpe.isAuthInvalid()) {
                    handleAuthInvalidation("assignment lease rejected (" + cpe.getStatusCode() + ")");
                } else if (cpe.isFenced()) {
                    log.warn("Assignment {} fenced by Control Plane; cancelling local execution.", ctx.getAssignmentId());
                    ctx.requestCancellation();
                } else {
                    log.warn("Assignment lease renewal transient failure for {}: {}",
                            ctx.getAssignmentId(), cpe.getMessage());
                }
            } catch (Exception e) {
                log.warn("Assignment lease renewal error for {}: {}",
                        ctx.getAssignmentId(), SecretMasker.mask(e.getMessage()));
            }
        }
    }

    void pollOnceSafe() {
        if (shuttingDown.get() || authManager.isAuthInvalidated()) {
            return;
        }
        if (activeAssignments.size() >= properties.getMaxConcurrency()) {
            return;
        }
        try {
            String tok = authManager.ensureAuthenticatedSession();
            List<String> availableEngines = browserProvisioningService.resolveAvailableEngineNames();
            if (availableEngines.isEmpty()) {
                availableEngines = SUPPORTED_ENGINES;
            }
            LocalAgentControlPlaneClient.PollResponse resp = client.pollAssignments(
                    authManager.getWorkerId(), authManager.getIncarnationId(), tok, availableEngines);
            if (resp == null || !resp.isAssignmentAvailable() || resp.getAssignment() == null) {
                return;
            }
            ExecutionAssignmentPackage pkg = resp.getAssignment();
            if (!isValidAssignmentPackage(pkg)) {
                log.warn("Rejected malformed assignment package from Control Plane");
                return;
            }
            if (!seenAssignmentIds.add(pkg.getAssignmentId())) {
                log.info("Ignoring duplicate assignment delivery for assignmentId={}", pkg.getAssignmentId());
                return;
            }
            if (activeAssignments.size() >= properties.getMaxConcurrency()) {
                client.rejectAssignment(authManager.getWorkerId(), authManager.getIncarnationId(), tok,
                        pkg.getAssignmentId(), pkg.getExecutionId(), pkg.getClaimGeneration(),
                        "Local Agent concurrency limit reached", true);
                seenAssignmentIds.remove(pkg.getAssignmentId());
                return;
            }

            ActiveAssignmentContext ctx = new ActiveAssignmentContext(
                    pkg.getAssignmentId(),
                    pkg.getExecutionId(),
                    pkg.getClaimGeneration(),
                    pkg.getCancelAckToken(),
                    pkg.getArtifactUploadToken());
            activeAssignments.put(pkg.getAssignmentId(), ctx);

            executionPool.submit(() -> {
                try {
                    executionRunner.executeAssignment(pkg, ctx);
                } finally {
                    activeAssignments.remove(pkg.getAssignmentId());
                }
            });
        } catch (ControlPlaneException cpe) {
            if (cpe.isAuthInvalid()) {
                handleAuthInvalidation("poll rejected (" + cpe.getStatusCode() + ")");
            } else {
                log.warn("Polling transient failure: {}", cpe.getMessage());
            }
        } catch (Exception e) {
            log.warn("Polling error: {}", SecretMasker.mask(e.getMessage()));
        }
    }

    private boolean isValidAssignmentPackage(ExecutionAssignmentPackage pkg) {
        return pkg.getAssignmentId() != null && !pkg.getAssignmentId().isBlank()
                && pkg.getExecutionId() != null && !pkg.getExecutionId().isBlank()
                && pkg.getProjectId() != null && !pkg.getProjectId().isBlank()
                && pkg.getClaimGeneration() > 0L
                && pkg.getTestCase() != null;
    }

    private synchronized void stopDaemonLoop() {
        daemonLoopRunning.set(false);
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        if (executionPool != null) {
            executionPool.shutdownNow();
            executionPool = null;
        }
    }

    private boolean isBundledAppUninstalled() {
        try {
            var codeSource = LocalAgentLifecycleManager.class.getProtectionDomain().getCodeSource();
            if (codeSource == null || codeSource.getLocation() == null) {
                return false;
            }
            Path jarPath = Path.of(codeSource.getLocation().toURI());
            String normalized = jarPath.toString().replace('\\', '/');
            int macIdx = normalized.indexOf("/Applications/OpenAutomate Local Agent.app/");
            if (macIdx >= 0 && !normalized.contains("/.Trash/")) {
                Path appBundle = Path.of(normalized.substring(0, macIdx + "/Applications/OpenAutomate Local Agent.app".length()));
                return !Files.exists(appBundle);
            }
            int daemonIdx = normalized.indexOf("/resources/daemon/");
            if (daemonIdx > 0) {
                Path resourcesDir = Path.of(normalized.substring(0, daemonIdx + "/resources".length()));
                Path appRoot = resourcesDir.getParent();
                if (appRoot != null) {
                    boolean hasExe = Files.exists(appRoot.resolve("OpenAutomate Local Agent.exe"));
                    boolean hasLinuxBin = Files.exists(appRoot.resolve("openautomate-local-agent-gui"));
                    boolean hasAsar = Files.exists(resourcesDir.resolve("app.asar"));
                    return !hasExe && !hasLinuxBin && !hasAsar;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void handleAuthInvalidation(String reason) {
        log.error("Personal Agent authentication invalidated ({}). Stopping new work and clearing local pairing.", reason);
        telemetry.recordHeartbeatFailure(reason, true);
        stopDaemonLoop();
        for (ActiveAssignmentContext ctx : activeAssignments.values()) {
            ctx.requestCancellation();
        }
        authManager.unpairLocalOnly();
        telemetry.setConnectionState(AgentRuntimeTelemetry.ConnectionState.UNPAIRED);
        telemetry.addRecentError("auth", "This computer's access was revoked from the OpenAutomate web app. Generate a new pairing token to reconnect.");
    }

    @PreDestroy
    public void shutdownGracefully() {
        if (!shuttingDown.compareAndSet(false, true)) {
            return;
        }
        daemonLoopRunning.set(false);
        log.info("Shutting down OpenAutomate Local Agent gracefully...");
        stopIpcServer();
        for (ActiveAssignmentContext ctx : activeAssignments.values()) {
            ctx.requestCancellation();
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        if (executionPool != null) {
            executionPool.shutdown();
            try {
                if (!executionPool.awaitTermination(5, TimeUnit.SECONDS)) {
                    executionPool.shutdownNow();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                executionPool.shutdownNow();
            }
        }
        for (String asgnId : new ArrayList<>(activeAssignments.keySet())) {
            processTreeManager.terminateAssignmentProcessTree(asgnId);
        }
        try {
            String tok = authManager.getSessionTokenOrNull();
            if (tok != null && authManager.getWorkerId() != null && !authManager.isAuthInvalidated()) {
                client.deregister(authManager.getWorkerId(), authManager.getIncarnationId(), tok,
                        Map.of("workerIncarnationId", authManager.getIncarnationId()));
            }
        } catch (Exception e) {
            log.debug("Graceful deregister skipped/failed: {}", e.getMessage());
        }
        instanceLock.release();
        exitLatch.countDown();
    }

    public void stopForTest() {
        shutdownGracefully();
    }

    private void printStatus() {
        Optional<AgentIdentityStore.AgentIdentityRecord> recOpt = identityStore.load();
        if (recOpt.isEmpty()) {
            log.info("Local Agent status: UNPAIRED (stateDir={})", properties.resolveStateDirectory());
            return;
        }
        AgentIdentityStore.AgentIdentityRecord rec = recOpt.get();
        boolean hasCred = false;
        try {
            hasCred = authManager.getCredentialStore().retrieveCredential(rec.getWorkerId()).isPresent();
        } catch (Exception ignored) {
        }
        log.info("Local Agent status: PAIRED workerId={} serverUrl={} agentName={} store={} credentialPresent={} installedBrowsers={}",
                rec.getWorkerId(), rec.getServerUrl(), rec.getAgentName(),
                rec.getCredentialProviderType(), hasCred, browserProvisioningService.detectInstalledEngines());
    }

    private void printDoctor() {
        List<BrowserEngine> installed = browserProvisioningService.detectInstalledEngines();
        boolean lockHeld = instanceLock.isHeldByAnotherProcess();
        Optional<AgentIdentityStore.AgentIdentityRecord> recOpt = identityStore.load();
        log.info("OpenAutomate Local Agent Doctor:");
        log.info("  agentVersion={} protocolVersion={} java={} os={} arch={}",
                properties.getAgentVersion(),
                properties.getProtocolVersion(),
                System.getProperty("java.version"),
                System.getProperty("os.name"),
                System.getProperty("os.arch"));
        log.info("  stateDir={} browsersDir={} installedBrowsers={} anotherInstanceRunning={}",
                properties.resolveStateDirectory(),
                browserProvisioningService.resolveBrowsersDirectory(),
                installed,
                lockHeld);
        log.info("  paired={} serverUrl={}",
                recOpt.isPresent(),
                recOpt.map(AgentIdentityStore.AgentIdentityRecord::getServerUrl).orElse(properties.getServerUrl()));
    }

    private String resolvePairToken(ApplicationArguments args) {
        if (args.containsOption("pair-token") && !args.getOptionValues("pair-token").isEmpty()) {
            return args.getOptionValues("pair-token").get(0);
        }
        if (args.containsOption("token") && !args.getOptionValues("token").isEmpty()) {
            return args.getOptionValues("token").get(0);
        }
        return properties.getPairingToken();
    }
}
