package com.openautomate.worker;

import com.openautomate.worker.capability.DetectedCapability;
import com.openautomate.worker.capability.DetectedSystemInfo;
import com.openautomate.worker.capability.WorkerCapabilityDetector;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.HandshakeResult;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.openautomate.worker.net.dto.WorkerHeartbeatRequest;
import com.openautomate.worker.net.dto.WorkerHeartbeatResponse;
import com.openautomate.worker.net.dto.WorkerRegistrationRequest;
import com.openautomate.worker.net.dto.WorkerRegistrationResponse;
import com.openautomate.worker.net.dto.WorkerAssignmentPollRequest;
import com.openautomate.worker.net.dto.WorkerAssignmentPollResponse;
import com.openautomate.worker.net.dto.AssignmentAckRequest;
import com.openautomate.worker.net.dto.AssignmentAckResponse;
import com.openautomate.worker.net.dto.AssignmentHeartbeatRequest;
import com.openautomate.worker.net.dto.AssignmentHeartbeatResponse;
import com.openautomate.worker.net.dto.AssignmentRejectRequest;
import com.openautomate.worker.net.dto.AssignmentRejectResponse;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Manages the complete lifecycle of the standalone Grid Worker:
 * 1. Startup validation of configuration.
 * 2. Bootstrap handshake against the Control Plane with retry & backoff.
 * 3. Auto-detection of hardware and browser capabilities.
 * 4. Control Plane registration, incarnation fencing, and session token
 * acquisition.
 * 5. Periodic background heartbeat and lease extension.
 * 6. Graceful shutdown, cancellation, and deregistration on SIGTERM / SIGINT.
 */
@Component
public class WorkerLifecycleManager implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(WorkerLifecycleManager.class);

    private final WorkerProperties properties;
    private final WorkerControlPlaneClient client;
    private final WorkerCapabilityDetector capabilityDetector;
    private final com.openautomate.worker.execution.RemoteExecutionRunner executionRunner;
    private final com.openautomate.worker.staging.WorkerStagingManager stagingManager;

    private final String workerIncarnationId = UUID.randomUUID().toString();
    private final CountDownLatch shutdownLatch = new CountDownLatch(1);
    private final AtomicBoolean online = new AtomicBoolean(false);
    private final AtomicBoolean draining = new AtomicBoolean(false);
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private final AtomicInteger activeConcurrency = new AtomicInteger(0);

    private volatile HandshakeResult lastHandshakeResult;
    private volatile WorkerRegistrationResponse lastRegistrationResponse;
    private volatile DetectedSystemInfo cachedSysInfo;
    private volatile List<DetectedCapability> cachedDetectedCaps;
    private ScheduledExecutorService heartbeatExecutor;
    private ScheduledExecutorService pollerExecutor;
    private ScheduledExecutorService assignmentHeartbeatExecutor;
    private final java.util.concurrent.ConcurrentHashMap<String, ActiveAssignmentContext> activeAssignments = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.List<String> supportedBrowsers = new java.util.concurrent.CopyOnWriteArrayList<>();

    public WorkerLifecycleManager(WorkerProperties properties,
            WorkerControlPlaneClient client,
            WorkerCapabilityDetector capabilityDetector) {
        this(properties, client, capabilityDetector, null, null);
    }

    public WorkerLifecycleManager(WorkerProperties properties,
            WorkerControlPlaneClient client,
            WorkerCapabilityDetector capabilityDetector,
            com.openautomate.worker.execution.RemoteExecutionRunner executionRunner) {
        this(properties, client, capabilityDetector, executionRunner, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WorkerLifecycleManager(WorkerProperties properties,
            WorkerControlPlaneClient client,
            WorkerCapabilityDetector capabilityDetector,
            @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.worker.execution.RemoteExecutionRunner executionRunner,
            @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.worker.staging.WorkerStagingManager stagingManager) {
        this.properties = properties;
        this.client = client;
        this.capabilityDetector = capabilityDetector;
        this.executionRunner = executionRunner;
        this.stagingManager = stagingManager != null ? stagingManager : new com.openautomate.worker.staging.WorkerStagingManager(properties);
    }

    public com.openautomate.worker.staging.WorkerStagingManager getStagingManager() {
        return stagingManager;
    }

    @Override
    public void run(String... args) throws Exception {
        logWorkerBanner();
        deleteHeartbeatFile();

        log.info("Starting OpenAutomate Grid Worker [{}]", properties.getWorkerId());
        log.info("Incarnation ID: {}", workerIncarnationId);
        log.info("Control Plane URL: {}", properties.getControlPlaneUrl());
        log.info("Bootstrap Token: {}", properties.getMaskedBootstrapToken());
        log.info("Max Concurrency: {}", properties.getMaxConcurrency());

        // Startup crash recovery: Purge any stale assignment staging directories left behind by previous crashed runs
        int recovered = stagingManager.cleanStaleStagingDirectories(activeAssignments.keySet());
        if (recovered > 0) {
            log.info("Startup crash-recovery: Purged {} stale assignment staging directories", recovered);
        }

        // 1. Handshake Phase
        HandshakeResult result = client.validateBootstrap();
        this.lastHandshakeResult = result;

        if (result == null || !result.isSuccess()) {
            String errorDetails = result != null ? result.getMessage() : "Client returned null handshake result";
            log.error("===============================================================================");
            log.error("FATAL: Worker bootstrap handshake failed!");
            if (result != null) {
                log.error("Status: {} (HTTP {})", result.getStatus(), result.getHttpStatusCode());
            }
            log.error("Details: {}", errorDetails);
            log.error("===============================================================================");
            throw new IllegalStateException(
                    "OpenAutomate Worker failed to establish bootstrap handshake with Control Plane: "
                            + errorDetails);
        }

        log.info("Bootstrap handshake verified with Control Plane (version: {}, latency: {} ms)",
                result.getControlPlaneVersion(), result.getLatencyMs());

        // 2. Capability Detection Phase
        DetectedSystemInfo sysInfo = capabilityDetector.detectSystemInfo();
        List<DetectedCapability> detectedCaps = capabilityDetector.detectBrowserCapabilities();
        this.cachedSysInfo = sysInfo;
        this.cachedDetectedCaps = detectedCaps;

        // 3. Worker Registration Phase
        WorkerRegistrationRequest regReq = buildRegistrationRequest(sysInfo, detectedCaps);
        WorkerRegistrationResponse regResp = client.register(regReq);
        this.lastRegistrationResponse = regResp;

        online.set(true);
        touchHeartbeatFile();
        log.info("===============================================================================");
        log.info("OpenAutomate Grid Worker [{}] is ONLINE and REGISTERED.", properties.getWorkerId());
        log.info("Incarnation ID: {}", workerIncarnationId);
        log.info("Capabilities: {} browser engine(s) advertised", detectedCaps.size());
        log.info("Session Lease Expiry: {}", regResp.getSessionTokenExpiresAt());
        log.info("===============================================================================");

        // 4. Start Heartbeat Scheduler
        int intervalSeconds = regResp.getHeartbeatIntervalSeconds() > 0
                ? regResp.getHeartbeatIntervalSeconds()
                : properties.getHeartbeatIntervalSeconds();
        startHeartbeatScheduler(intervalSeconds);

        // Register POSIX SIGUSR1 handler for graceful task draining (DEP-02-P06-03)
        registerSignalHandler();

        // 5. Start Assignment Poller & Lease Renewal Schedulers
        if (properties.isPollEnabled()) {
            startAssignmentPoller(properties.getPollIntervalSeconds());
            startAssignmentHeartbeatScheduler(5);
        }

        if (properties.isKeepAlive()) {
            log.info("Worker entering active monitoring loop. Press Ctrl+C or send SIGTERM to shutdown.");
            try {
                shutdownLatch.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.info("Worker main thread interrupted, initiating graceful shutdown.");
            }
        } else {
            log.info("Keep-alive disabled (validation or test mode). Startup routine complete.");
        }
    }

    private void startHeartbeatScheduler(int intervalSeconds) {
        heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "grid-worker-heartbeat");
            t.setDaemon(true);
            return t;
        });

        heartbeatExecutor.scheduleAtFixedRate(this::performHeartbeatTick,
                intervalSeconds, intervalSeconds, TimeUnit.SECONDS);

        log.info("Scheduled worker heartbeat every {} seconds", intervalSeconds);
    }

    private synchronized boolean reRegisterIfSessionLost() {
        if (!online.get() || shuttingDown.get()) {
            return false;
        }
        if (!client.hasActiveSession()) {
            log.info("Worker session token is missing or invalidated. Re-registering with Control Plane...");
            try {
                if (this.cachedSysInfo == null || this.cachedDetectedCaps == null) {
                    this.cachedSysInfo = capabilityDetector.detectSystemInfo();
                    this.cachedDetectedCaps = capabilityDetector.detectBrowserCapabilities();
                }
                WorkerRegistrationRequest regReq = buildRegistrationRequest(this.cachedSysInfo, this.cachedDetectedCaps);
                WorkerRegistrationResponse regResp = client.register(regReq);
                this.lastRegistrationResponse = regResp;
                log.info("Worker re-registration successful. New lease until: {}", regResp.getSessionTokenExpiresAt());
                return true;
            } catch (Exception e) {
                log.warn("Failed to re-register worker with Control Plane: {}", e.getMessage());
                deleteHeartbeatFile();
                return false;
            }
        }
        return true;
    }

    private WorkerRegistrationRequest buildRegistrationRequest(DetectedSystemInfo sysInfo, List<DetectedCapability> detectedCaps) {
        WorkerRegistrationRequest regReq = new WorkerRegistrationRequest();
        regReq.setWorkerId(properties.getWorkerId());
        regReq.setWorkerIncarnationId(workerIncarnationId);
        regReq.setHostname(sysInfo.getHostname());
        regReq.setIpAddress(sysInfo.getIpAddress());
        regReq.setOs(sysInfo.getOs());
        regReq.setOsVersion(sysInfo.getOsVersion());
        regReq.setArchitecture(sysInfo.getArchitecture());
        regReq.setCpuCores(sysInfo.getCpuCores());
        regReq.setMemoryMb(sysInfo.getMemoryMb());
        regReq.setMaxConcurrency(properties.getMaxConcurrency());
        regReq.setLabels(properties.getLabels());

        List<WorkerRegistrationRequest.WorkerCapabilityPayload> capPayloads = new ArrayList<>();
        supportedBrowsers.clear();
        for (DetectedCapability cap : detectedCaps) {
            capPayloads.add(new WorkerRegistrationRequest.WorkerCapabilityPayload(
                    cap.getBrowserEngine(),
                    cap.getBrowserChannel(),
                    cap.getBrowserVersion(),
                    cap.getPlaywrightRevision(),
                    cap.isSupportsHeadless(),
                    cap.isSupportsHeaded(),
                    cap.getExecutablePath()));
            if (cap.getBrowserEngine() != null && !supportedBrowsers.contains(cap.getBrowserEngine())) {
                supportedBrowsers.add(cap.getBrowserEngine());
            }
        }
        regReq.setCapabilities(capPayloads);
        return regReq;
    }

    public void performHeartbeatTick() {
        if (!online.get() || shuttingDown.get()) {
            return;
        }

        if (!reRegisterIfSessionLost()) {
            return;
        }

        try {
            Map<String, Object> metrics = new HashMap<>();
            metrics.put("activeConcurrency", activeConcurrency.get());
            metrics.put("maxConcurrency", properties.getMaxConcurrency());

            WorkerHeartbeatRequest hbReq = new WorkerHeartbeatRequest(
                    workerIncarnationId,
                    activeConcurrency.get(),
                    metrics);

            WorkerHeartbeatResponse resp = client.sendHeartbeat(hbReq);
            if (resp != null) {
                touchHeartbeatFile();
                log.debug("Heartbeat acknowledged at {}. Lease extended to: {}",
                        resp.getAcknowledgedAt(), resp.getSessionTokenExpiresAt());
                if (resp.isDrainRequested() && draining.compareAndSet(false, true)) {
                    log.warn("*******************************************************************************");
                    log.warn("DRAIN REQUEST RECEIVED: Control Plane requested worker [{}] to drain.",
                            properties.getWorkerId());
                    log.warn("*******************************************************************************");
                }
            } else {
                log.warn("Heartbeat tick returned null: session may be expired or worker fenced.");
                if (!client.hasActiveSession()) {
                    deleteHeartbeatFile();
                }
            }
        } catch (Exception e) {
            log.warn("Error during worker heartbeat execution: {}", e.getMessage());
            if (!client.hasActiveSession()) {
                deleteHeartbeatFile();
            }
        }
    }

    private void touchHeartbeatFile() {
        String configuredPath = properties.getHeartbeatFilePath();
        if (configuredPath == null || configuredPath.isBlank()) {
            return;
        }
        Path target = Paths.get(configuredPath);
        Path tempFile = null;
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            tempFile = Files.createTempFile(parent != null ? parent : Paths.get("."), ".worker-heartbeat-", ".tmp");
            String payload = Instant.now() + "|" + properties.getWorkerId() + "|" + workerIncarnationId + "|" + activeConcurrency.get() + "\n";
            Files.writeString(tempFile, payload, StandardCharsets.UTF_8);
            try {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
            tempFile = null;
        } catch (IOException e) {
            log.warn("Unable to update worker heartbeat file {}: {}", target, e.getMessage());
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void deleteHeartbeatFile() {
        String configuredPath = properties.getHeartbeatFilePath();
        if (configuredPath == null || configuredPath.isBlank()) {
            return;
        }
        try {
            Files.deleteIfExists(Paths.get(configuredPath));
        } catch (IOException e) {
            log.debug("Unable to delete worker heartbeat file {}: {}", configuredPath, e.getMessage());
        }
    }

    @PreDestroy
    public void onShutdown() {
        if (shuttingDown.compareAndSet(false, true)) {
            log.info("SIGTERM/SIGINT received. Initiating graceful shutdown of Worker [{}]...",
                    properties.getWorkerId());
            online.set(false);
            deleteHeartbeatFile();

            if (heartbeatExecutor != null) {
                heartbeatExecutor.shutdownNow();
            }

            if (pollerExecutor != null) {
                pollerExecutor.shutdownNow();
            }

            if (assignmentHeartbeatExecutor != null) {
                assignmentHeartbeatExecutor.shutdownNow();
            }

            if (client.hasActiveSession()) {
                client.deregister(workerIncarnationId);
            }

            // Cleanup staging directories on shutdown
            stagingManager.cleanStaleStagingDirectories(activeAssignments.keySet());

            shutdownLatch.countDown();
            log.info("OpenAutomate Grid Worker [{}] stopped cleanly.", properties.getWorkerId());
        }
    }

    public void initiateShutdown() {
        onShutdown();
    }

    public boolean isOnline() {
        return online.get();
    }

    public boolean isDraining() {
        return draining.get();
    }

    public String getWorkerIncarnationId() {
        return workerIncarnationId;
    }

    public HandshakeResult getLastHandshakeResult() {
        return lastHandshakeResult;
    }

    public WorkerRegistrationResponse getLastRegistrationResponse() {
        return lastRegistrationResponse;
    }

    public boolean awaitShutdown(long timeout, TimeUnit unit) throws InterruptedException {
        return shutdownLatch.await(timeout, unit);
    }

    private void startAssignmentPoller(int intervalSeconds) {
        pollerExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "grid-assignment-poller");
            t.setDaemon(true);
            return t;
        });

        pollerExecutor.scheduleWithFixedDelay(this::pollOnce,
                intervalSeconds, intervalSeconds, TimeUnit.SECONDS);

        log.info("Scheduled grid assignment poller every {} seconds", intervalSeconds);
    }

    private void startAssignmentHeartbeatScheduler(int intervalSeconds) {
        assignmentHeartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "grid-assignment-heartbeat");
            t.setDaemon(true);
            return t;
        });

        assignmentHeartbeatExecutor.scheduleAtFixedRate(this::performAssignmentHeartbeatTick,
                intervalSeconds, intervalSeconds, TimeUnit.SECONDS);

        log.info("Scheduled grid assignment heartbeat every {} seconds", intervalSeconds);
    }

    /**
     * Executes a single polling cycle to query and atomically claim eligible
     * assignments.
     */
    public WorkerAssignmentPollResponse pollOnce() {
        if (!online.get() || draining.get() || shuttingDown.get()) {
            return null;
        }

        reRegisterIfSessionLost();

        int availableCapacity = properties.getMaxConcurrency() - activeConcurrency.get();
        if (availableCapacity <= 0) {
            return null;
        }

        WorkerAssignmentPollRequest req = new WorkerAssignmentPollRequest(
                properties.getWorkerId(),
                workerIncarnationId,
                availableCapacity,
                new ArrayList<>(supportedBrowsers),
                java.util.Collections.emptyList(),
                properties.getLabels());

        WorkerAssignmentPollResponse resp = client.pollAssignment(req);
        boolean isAssigned = resp != null && (
                "ASSIGNED".equalsIgnoreCase(resp.getStatus()) || resp.isHasAssignment()
        ) && (resp.getAssignmentPackage() != null || resp.getAssignment() != null);

        if (isAssigned) {
            ExecutionAssignmentPackage pkg = resp.getAssignmentPackage() != null
                    ? resp.getAssignmentPackage()
                    : resp.getAssignment();
            activeConcurrency.incrementAndGet();
            log.info("Claimed assignment {} for execution {} (generation: {})",
                    pkg.getAssignmentId(), pkg.getExecutionId(), pkg.getClaimGeneration());

            AssignmentAckRequest ackReq = new AssignmentAckRequest(
                    properties.getWorkerId(),
                    workerIncarnationId,
                    pkg.getAssignmentId(),
                    pkg.getExecutionId(),
                    pkg.getClaimGeneration());

            AssignmentAckResponse ackResp = client.acknowledgeAssignment(pkg.getAssignmentId(), ackReq);
            if (ackResp != null && ackResp.isAcknowledged()) {
                log.info("Assignment {} acknowledged successfully. Transitioned to RUNNING.", pkg.getAssignmentId());
                ActiveAssignmentContext ctx = new ActiveAssignmentContext(
                        pkg.getAssignmentId(),
                        pkg.getExecutionId(),
                        workerIncarnationId,
                        pkg.getClaimGeneration(),
                        pkg,
                        pkg.getLeaseExpiresAt());
                activeAssignments.put(pkg.getAssignmentId(), ctx);

                if (executionRunner != null) {
                    executionRunner.runExecutionAsync(pkg, ctx, () -> {
                        releaseAssignmentCapacity(ctx);
                    });
                }
            } else {
                log.warn("Assignment {} failed acknowledgment (fenced: {}). Releasing slot.",
                        pkg.getAssignmentId(), ackResp != null && ackResp.isFenced());
                activeConcurrency.decrementAndGet();
            }
        }
        return resp;
    }

    private void releaseAssignmentCapacity(ActiveAssignmentContext ctx) {
        if (ctx != null && ctx.releaseCapacityOnce()) {
            activeAssignments.remove(ctx.getAssignmentId());
            activeConcurrency.decrementAndGet();
            log.info("Assignment {} capacity released (active concurrency: {})",
                    ctx.getAssignmentId(), activeConcurrency.get());
            if (draining.get()) {
                checkDrainCompletionAndExit();
            }
        }
    }

    /**
     * Initiates graceful draining protocol (§3.3, DEP-02-P06-03).
     * Stops pulling any new dispatches from the queue, allows active executions to continue,
     * and triggers clean shutdown when active concurrency reaches 0.
     */
    public void drainWorker() {
        if (!draining.compareAndSet(false, true)) {
            log.info("Worker [{}] is already in DRAINING mode.", properties.getWorkerId());
            return;
        }

        log.info("Worker [{}] entered DRAINING mode via SIGUSR1. Ceasing task polling and draining active tasks.",
                properties.getWorkerId());

        if (pollerExecutor != null) {
            pollerExecutor.shutdown();
        }

        checkDrainCompletionAndExit();
    }

    public boolean tryAcquireSlot() {
        if (!online.get() || draining.get() || shuttingDown.get()) {
            return false;
        }
        int cur = activeConcurrency.get();
        if (cur >= properties.getMaxConcurrency()) {
            return false;
        }
        return activeConcurrency.compareAndSet(cur, cur + 1);
    }

    public void releaseSlot() {
        if (activeConcurrency.decrementAndGet() <= 0) {
            activeConcurrency.set(0);
        }
        if (draining.get()) {
            checkDrainCompletionAndExit();
        }
    }

    private void checkDrainCompletionAndExit() {
        if (draining.get() && activeConcurrency.get() == 0) {
            log.info("Worker [{}] has completed all active executions. Draining complete; exiting cleanly.",
                    properties.getWorkerId());
            shutdownLatch.countDown();
            initiateShutdown();
        }
    }

    private void registerSignalHandler() {
        try {
            Class<?> signalClass = Class.forName("sun.misc.Signal");
            Class<?> signalHandlerClass = Class.forName("sun.misc.SignalHandler");
            java.lang.reflect.Constructor<?> signalConstructor = signalClass.getConstructor(String.class);
            Object usr1Signal = signalConstructor.newInstance("USR1");

            Object handlerProxy = java.lang.reflect.Proxy.newProxyInstance(
                    getClass().getClassLoader(),
                    new Class<?>[]{signalHandlerClass},
                    (proxy, method, methodArgs) -> {
                        if ("handle".equals(method.getName())) {
                            log.info("POSIX SIGUSR1 received; triggering graceful task draining");
                            drainWorker();
                            return null;
                        }
                        return null;
                    }
            );

            java.lang.reflect.Method handleMethod = signalClass.getMethod("handle", signalClass, signalHandlerClass);
            handleMethod.invoke(null, usr1Signal, handlerProxy);
            log.info("Successfully registered POSIX SIGUSR1 handler for graceful draining");
        } catch (Throwable t) {
            log.debug("POSIX SIGUSR1 signal handler registration bypassed: {}", t.getMessage());
        }
    }

    /**
     * Extends lease on active execution claims via assignment heartbeats.
     */
    public void performAssignmentHeartbeatTick() {
        if (!online.get() || shuttingDown.get()) {
            return;
        }

        for (ActiveAssignmentContext ctx : activeAssignments.values()) {
            try {
                AssignmentHeartbeatRequest req = new AssignmentHeartbeatRequest(
                        properties.getWorkerId(),
                        workerIncarnationId,
                        ctx.getAssignmentId(),
                        ctx.getExecutionId(),
                        ctx.getClaimGeneration());

                AssignmentHeartbeatResponse resp = client.sendAssignmentHeartbeat(ctx.getAssignmentId(), req);
                if (resp != null) {
                    if (resp.isCancelled()) {
                        log.warn("Assignment {} cancelled by Control Plane (reason: {}). Triggering cancellation.",
                                ctx.getAssignmentId(), resp.getCancellationReason());
                        ctx.requestCancellation();
                        if (executionRunner == null) {
                            releaseAssignmentCapacity(ctx);
                        }
                    } else if (resp.isFenced()) {
                        log.warn("Assignment {} fenced by Control Plane. Marking fenced.",
                                ctx.getAssignmentId());
                        ctx.markFenced();
                        if (executionRunner == null) {
                            releaseAssignmentCapacity(ctx);
                        }
                    } else if (resp.isAcknowledged()) {
                        ctx.setLeaseExpiresAt(resp.getLeaseExpiresAt());
                        log.debug("Assignment {} lease extended to {}", ctx.getAssignmentId(),
                                resp.getLeaseExpiresAt());
                    }
                }
            } catch (Exception e) {
                log.warn("Error renewing lease for assignment {}: {}", ctx.getAssignmentId(), e.getMessage());
            }
        }
    }

    /**
     * Explicitly rejects an assignment with an optional requeue directive.
     */
    public AssignmentRejectResponse rejectAssignment(String assignmentId, String reason, boolean requeue) {
        ActiveAssignmentContext ctx = activeAssignments.get(assignmentId);
        if (ctx != null) {
            releaseAssignmentCapacity(ctx);
            AssignmentRejectRequest req = new AssignmentRejectRequest(
                    properties.getWorkerId(),
                    workerIncarnationId,
                    ctx.getAssignmentId(),
                    ctx.getExecutionId(),
                    ctx.getClaimGeneration(),
                    reason,
                    requeue);
            return client.rejectAssignment(assignmentId, req);
        }
        return null;
    }

    public int getActiveConcurrency() {
        return activeConcurrency.get();
    }

    public Map<String, ActiveAssignmentContext> getActiveAssignments() {
        return Collections.unmodifiableMap(activeAssignments);
    }

    public List<String> getSupportedBrowsers() {
        return Collections.unmodifiableList(supportedBrowsers);
    }

    public static class ActiveAssignmentContext {
        private final String assignmentId;
        private final String executionId;
        private final String incarnationId;
        private final long claimGeneration;
        private final ExecutionAssignmentPackage assignmentPackage;
        private volatile boolean cancelled = false;
        private volatile boolean fenced = false;
        private volatile Thread executionThread;
        private volatile java.time.Instant leaseExpiresAt;
        private final List<Runnable> cancellationListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
        private final AtomicBoolean capacityReleased = new AtomicBoolean(false);

        public boolean releaseCapacityOnce() {
            return capacityReleased.compareAndSet(false, true);
        }

        public Thread getExecutionThread() {
            return executionThread;
        }

        public void setExecutionThread(Thread executionThread) {
            this.executionThread = executionThread;
        }

        public ActiveAssignmentContext(String assignmentId, String executionId, long claimGeneration,
                ExecutionAssignmentPackage assignmentPackage, java.time.Instant leaseExpiresAt) {
            this(assignmentId, executionId, null, claimGeneration, assignmentPackage, leaseExpiresAt);
        }

        public ActiveAssignmentContext(String assignmentId, String executionId, String incarnationId,
                long claimGeneration,
                ExecutionAssignmentPackage assignmentPackage, java.time.Instant leaseExpiresAt) {
            this.assignmentId = assignmentId;
            this.executionId = executionId;
            this.incarnationId = incarnationId;
            this.claimGeneration = claimGeneration;
            this.assignmentPackage = assignmentPackage;
            this.leaseExpiresAt = leaseExpiresAt;
        }

        public String getAssignmentId() {
            return assignmentId;
        }

        public String getExecutionId() {
            return executionId;
        }

        public String getIncarnationId() {
            return incarnationId;
        }

        public long getClaimGeneration() {
            return claimGeneration;
        }

        public ExecutionAssignmentPackage getAssignmentPackage() {
            return assignmentPackage;
        }

        public boolean isCancelled() {
            return cancelled;
        }

        public boolean isCancellationRequested() {
            return cancelled;
        }

        public void setCancelled(boolean cancelled) {
            this.cancelled = cancelled;
        }

        public void requestCancellation() {
            this.cancelled = true;
            for (Runnable listener : cancellationListeners) {
                try {
                    listener.run();
                } catch (Exception ignored) {}
            }
            if (executionThread != null && executionThread.isAlive() && executionThread != Thread.currentThread()) {
                try {
                    executionThread.interrupt();
                } catch (Exception ignored) {}
            }
        }

        public void addCancellationListener(Runnable listener) {
            if (listener != null) {
                cancellationListeners.add(listener);
                if (cancelled) {
                    try {
                        listener.run();
                    } catch (Exception ignored) {}
                }
            }
        }

        public void removeCancellationListener(Runnable listener) {
            if (listener != null) {
                cancellationListeners.remove(listener);
            }
        }

        public boolean isFenced() {
            return fenced;
        }

        public void setFenced(boolean fenced) {
            this.fenced = fenced;
        }

        public void markFenced() {
            this.fenced = true;
            for (Runnable listener : cancellationListeners) {
                try {
                    listener.run();
                } catch (Exception ignored) {}
            }
        }

        public java.time.Instant getLeaseExpiresAt() {
            return leaseExpiresAt;
        }

        public void setLeaseExpiresAt(java.time.Instant leaseExpiresAt) {
            this.leaseExpiresAt = leaseExpiresAt;
        }
    }

    private void logWorkerBanner() {
        log.info("-------------------------------------------------------------------------------");
        log.info("   ___                   _         _                        _         ");
        log.info("  / _ \\ _ __   ___ _ __ / \\  _   _| |_ ___  _ __ ___   __ _| |_ ___   ");
        log.info(" | | | | '_ \\ / _ \\ '_ // _ \\| | | | __/ _ \\| '_ ` _ \\ / _` | __/ _ \\  ");
        log.info(" | |_| | |_) |  __/ | // ___ \\ |_| | || (_) | | | | | | (_| | ||  __/  ");
        log.info("  \\___/| .__/ \\___|_| /_/   \\_\\__,_|\\__\\___/|_| |_| |_|\\__,_|\\__\\___|  ");
        log.info("       |_|       GRID WORKER - MILESTONE 11 PHASE 11D                  ");
        log.info("-------------------------------------------------------------------------------");
    }
}
