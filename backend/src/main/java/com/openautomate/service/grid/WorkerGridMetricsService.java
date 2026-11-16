package com.openautomate.service.grid;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.model.deployment.DeploymentLifecycleState;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.service.deployment.DeploymentLifecycleService;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.DoubleAdder;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Service that continuously evaluates and exports Distributed Execution Grid telemetry
 * to Micrometer / Prometheus under domain 1:
 * - openautomate_worker_available
 * - openautomate_worker_last_heartbeat_seconds
 * - openautomate_worker_registry_status
 * - openautomate_worker_grid_registered_workers
 * - openautomate_worker_grid_desired_workers
 * - openautomate_worker_grid_capacity_state
 * - openautomate_worker_grid_registry_last_refresh_seconds
 * - openautomate_worker_grid_healthy_workers
 * - openautomate_worker_grid_missing_worker_series
 */
@Service
public class WorkerGridMetricsService {

    private static final Logger log = LoggerFactory.getLogger(WorkerGridMetricsService.class);

    private static final Set<WorkerStatus> ACTIVE_STATUSES = Set.of(
            WorkerStatus.REGISTERED,
            WorkerStatus.ONLINE,
            WorkerStatus.BUSY
    );

    private static final WorkerStatus[] ALL_STATUSES = WorkerStatus.values();

    private final ExecutionWorkerJpaRepository workerRepository;
    private final DeploymentLifecycleService deploymentLifecycleService;
    private final MeterRegistry meterRegistry;

    private volatile long lastRefreshEpochMs = System.currentTimeMillis();
    private final AtomicInteger registeredWorkersCount = new AtomicInteger(0);
    private final AtomicInteger desiredWorkersCount = new AtomicInteger(0);
    private final AtomicInteger capacityStateCode = new AtomicInteger(0);
    private final AtomicInteger healthyWorkersCount = new AtomicInteger(0);
    private final AtomicInteger missingWorkerSeriesCount = new AtomicInteger(0);

    // Maps worker_id -> AtomicInteger (1 or 0)
    private final Map<String, AtomicInteger> workerAvailableMap = new ConcurrentHashMap<>();
    // Maps worker_id -> Holder for heartbeat seconds
    private final Map<String, AtomicInteger> workerHeartbeatSecondsMap = new ConcurrentHashMap<>();
    // Maps worker_id + ":" + status -> AtomicInteger (1 or 0)
    private final Map<String, AtomicInteger> workerStatusMap = new ConcurrentHashMap<>();

    private final AtomicBoolean initialized = new AtomicBoolean(false);
    private final ReentrantLock telemetryLock = new ReentrantLock();

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public WorkerGridMetricsService(ExecutionWorkerJpaRepository workerRepository,
                                    DeploymentLifecycleService deploymentLifecycleService,
                                    @Autowired(required = false) MeterRegistry meterRegistry) {
        this.workerRepository = workerRepository;
        this.deploymentLifecycleService = deploymentLifecycleService;
        this.meterRegistry = meterRegistry;
    }

    public void registerMeters() {
        if (meterRegistry == null || !initialized.compareAndSet(false, true)) {
            return;
        }

        // Fleet-level gauges
        Gauge.builder("openautomate_worker_grid_registered_workers", registeredWorkersCount, AtomicInteger::get)
                .description("Total count of registered workers expected to be active in the execution grid")
                .tag("status", "ACTIVE")
                .register(meterRegistry);

        Gauge.builder("openautomate_worker_grid_desired_workers", desiredWorkersCount, AtomicInteger::get)
                .description("Authoritative desired / provisioned worker pool capacity configured for the platform")
                .register(meterRegistry);

        Gauge.builder("openautomate_worker_grid_capacity_state", capacityStateCode, AtomicInteger::get)
                .description("Authoritative capacity lifecycle state entity (0=UNPROVISIONED, 1=ACTIVE, 2=DRAINING, 3=DECOMMISSIONED)")
                .register(meterRegistry);

        Gauge.builder("openautomate_worker_grid_registry_last_refresh_seconds", this, WorkerGridMetricsService::getSecondsSinceLastRefresh)
                .description("Monotonic seconds elapsed since Control Plane background poller refreshed the worker registry cache")
                .register(meterRegistry);

        Gauge.builder("openautomate_worker_grid_healthy_workers", healthyWorkersCount, AtomicInteger::get)
                .description("Total count of registered active workers currently responding to heartbeats within <= 30s")
                .register(meterRegistry);

        Gauge.builder("openautomate_worker_grid_missing_worker_series", missingWorkerSeriesCount, AtomicInteger::get)
                .description("Active registered workers in database whose individual availability metric is missing")
                .register(meterRegistry);
    }

    public double getSecondsSinceLastRefresh() {
        return Math.max(0.0, (System.currentTimeMillis() - lastRefreshEpochMs) / 1000.0);
    }

    /**
     * Poll cycle every 10 seconds refreshing worker grid telemetry.
     */
    @Scheduled(fixedRate = 10000, initialDelayString = "${openautomate.grid.metrics-initial-delay-ms:5000}")
    public void pollWorkerGridTelemetry() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        try {
            registerMeters();
            refreshTelemetry();
        } catch (Exception e) {
            log.error("Error during worker grid telemetry poll: {}", e.getMessage(), e);
        }
    }

    public void refreshTelemetry() {
        telemetryLock.lock();
        try {
            Instant now = Instant.now();

            // 1. Authoritative capacity state and desired workers from DeploymentLifecycleService
            DeploymentLifecycleState lifecycleState = deploymentLifecycleService.getLifecycleState();
            int desired = deploymentLifecycleService.getDesiredWorkers();
            capacityStateCode.set(lifecycleState.getStateCode());
            desiredWorkersCount.set(desired);

            // 2. Fetch all workers from database and resolve the authoritative current incarnation per workerId
            List<ExecutionWorkerEntity> allWorkers = workerRepository.findAll();
            Map<String, ExecutionWorkerEntity> authoritativeWorkers = new LinkedHashMap<>();
            for (ExecutionWorkerEntity worker : allWorkers) {
                String wid = worker.getWorkerId();
                ExecutionWorkerEntity existing = authoritativeWorkers.get(wid);
                if (existing == null) {
                    authoritativeWorkers.put(wid, worker);
                } else {
                    boolean existingActive = ACTIVE_STATUSES.contains(existing.getStatus());
                    boolean currentActive = ACTIVE_STATUSES.contains(worker.getStatus());
                    if (currentActive && !existingActive) {
                        authoritativeWorkers.put(wid, worker);
                    } else if (currentActive == existingActive) {
                        Instant existingReg = existing.getRegisteredAt();
                        Instant currentReg = worker.getRegisteredAt();
                        if (currentReg != null && (existingReg == null || currentReg.isAfter(existingReg))) {
                            authoritativeWorkers.put(wid, worker);
                        }
                    }
                }
            }

            Set<String> activeWorkerIds = new HashSet<>();
            Set<String> seenWorkerIds = new HashSet<>();
            int healthyCount = 0;

            for (ExecutionWorkerEntity worker : authoritativeWorkers.values()) {
                String workerId = worker.getWorkerId();
                WorkerStatus status = worker.getStatus();
                seenWorkerIds.add(workerId);

            boolean isActive = ACTIVE_STATUSES.contains(status);
            if (isActive) {
                activeWorkerIds.add(workerId);
            }

            Instant lastHeartbeat = worker.getLastHeartbeatAt();
            long heartbeatAgeSeconds = lastHeartbeat != null ? Duration.between(lastHeartbeat, now).toSeconds() : 99999L;
            boolean isAvailable = isActive && (heartbeatAgeSeconds <= 30);

            if (isAvailable) {
                healthyCount++;
            }

            // If active, update availability and last_heartbeat
            if (isActive) {
                updateWorkerAvailable(workerId, isAvailable ? 1 : 0);
                updateWorkerHeartbeat(workerId, (int) Math.min(Integer.MAX_VALUE, Math.max(0L, heartbeatAgeSeconds)));
            } else {
                // If not active, availability is 0 or deregistered
                updateWorkerAvailable(workerId, 0);
            }

            // Update registration status for all statuses
            for (WorkerStatus s : ALL_STATUSES) {
                int matches = (status == s) ? 1 : 0;
                updateWorkerStatus(workerId, s.name(), matches);
            }
        }

        registeredWorkersCount.set(activeWorkerIds.size());
        healthyWorkersCount.set(healthyCount);

        // Calculate missing series (if any active worker is missing from available map)
        int missing = Math.max(0, activeWorkerIds.size() - workerAvailableMap.size());
        missingWorkerSeriesCount.set(missing);

        // Clean up workers that no longer exist in the DB
        cleanupStaleWorkers(seenWorkerIds);

        // Mark refresh timestamp
        lastRefreshEpochMs = System.currentTimeMillis();
        } finally {
            telemetryLock.unlock();
        }
    }

    private void updateWorkerAvailable(String workerId, int availableValue) {
        workerAvailableMap.compute(workerId, (id, existing) -> {
            if (existing == null) {
                AtomicInteger val = new AtomicInteger(availableValue);
                if (meterRegistry != null) {
                    Gauge.builder("openautomate_worker_available", val, AtomicInteger::get)
                            .description("Binary availability state of worker (1 = active and healthy <= 30s; 0 = otherwise)")
                            .tag("worker_id", id)
                            .register(meterRegistry);
                }
                return val;
            } else {
                existing.set(availableValue);
                return existing;
            }
        });
    }

    private void updateWorkerHeartbeat(String workerId, int heartbeatSeconds) {
        workerHeartbeatSecondsMap.compute(workerId, (id, existing) -> {
            if (existing == null) {
                AtomicInteger val = new AtomicInteger(heartbeatSeconds);
                if (meterRegistry != null) {
                    Gauge.builder("openautomate_worker_last_heartbeat_seconds", val, AtomicInteger::get)
                            .description("Monotonic seconds elapsed since last heartbeat received from worker")
                            .tag("worker_id", id)
                            .tag("status", "ACTIVE")
                            .register(meterRegistry);
                }
                return val;
            } else {
                existing.set(heartbeatSeconds);
                return existing;
            }
        });
    }

    private void updateWorkerStatus(String workerId, String statusName, int matches) {
        String key = workerId + ":" + statusName;
        workerStatusMap.compute(key, (k, existing) -> {
            if (existing == null) {
                AtomicInteger val = new AtomicInteger(matches);
                if (meterRegistry != null) {
                    Gauge.builder("openautomate_worker_registry_status", val, AtomicInteger::get)
                            .description("Registration status of workers in Control Plane database")
                            .tag("worker_id", workerId)
                            .tag("status", statusName)
                            .register(meterRegistry);
                }
                return val;
            } else {
                existing.set(matches);
                return existing;
            }
        });
    }

    private void cleanupStaleWorkers(Set<String> seenWorkerIds) {
        // If a worker was deleted entirely from DB, remove it from maps
        workerAvailableMap.keySet().removeIf(workerId -> !seenWorkerIds.contains(workerId));
        workerHeartbeatSecondsMap.keySet().removeIf(workerId -> !seenWorkerIds.contains(workerId));
        workerStatusMap.keySet().removeIf(key -> {
            String workerId = key.substring(0, key.indexOf(':'));
            return !seenWorkerIds.contains(workerId);
        });
    }

    // Getters for testing
    public int getRegisteredWorkers() {
        return registeredWorkersCount.get();
    }

    public int getDesiredWorkers() {
        return desiredWorkersCount.get();
    }

    public int getCapacityState() {
        return capacityStateCode.get();
    }

    public int getHealthyWorkers() {
        return healthyWorkersCount.get();
    }
}

