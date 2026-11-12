package com.openautomate.service.execution;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Service managing periodic worker heartbeats and execution lease extensions.
 * Renews claim_expires_at every heartbeat interval as long as the worker
 * maintains the authoritative claim_generation and execution remains in RUNNING or CANCEL_PENDING state.
 *
 * Implements Policy A and anti-resurrection guarantees: expired leases (claim_expires_at < clock_timestamp())
 * cannot be renewed by stale workers.
 */
@Service
public class ExecutionHeartbeatService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionHeartbeatService.class);

    private static final List<ExecutionStatus> RENEWABLE_EXECUTION_STATUSES = List.of(
            ExecutionStatus.RUNNING,
            ExecutionStatus.CANCEL_PENDING
    );

    private static final List<SuiteExecutionStatus> RENEWABLE_SUITE_STATUSES = List.of(
            SuiteExecutionStatus.RUNNING,
            SuiteExecutionStatus.CANCEL_PENDING
    );

    private final ExecutionJpaRepository executionJpaRepository;
    private final SuiteExecutionJpaRepository suiteExecutionJpaRepository;
    private final int leaseTtlSeconds;
    private final long heartbeatIntervalMs;

    private final ConcurrentHashMap<String, HeartbeatRecord> activeRegistrations = new ConcurrentHashMap<>();
    private final java.util.Set<String> fencedExecutions = ConcurrentHashMap.newKeySet();

    private final ConcurrentHashMap<String, HeartbeatRecord> activeSuiteRegistrations = new ConcurrentHashMap<>();
    private final java.util.Set<String> fencedSuites = ConcurrentHashMap.newKeySet();

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public static class HeartbeatRecord {
        private final String executionId;
        private final long claimGeneration;
        private final String workerId;
        private final AtomicBoolean fenced = new AtomicBoolean(false);
        private volatile Instant lastHeartbeat;

        public HeartbeatRecord(String executionId, long claimGeneration, String workerId) {
            this.executionId = executionId;
            this.claimGeneration = claimGeneration;
            this.workerId = workerId;
            this.lastHeartbeat = Instant.now();
        }

        public String getExecutionId() {
            return executionId;
        }

        public long getClaimGeneration() {
            return claimGeneration;
        }

        public String getWorkerId() {
            return workerId;
        }

        public boolean isFenced() {
            return fenced.get();
        }

        public void setFenced(boolean isFenced) {
            fenced.set(isFenced);
        }

        public Instant getLastHeartbeat() {
            return lastHeartbeat;
        }

        public void setLastHeartbeat(Instant lastHeartbeat) {
            this.lastHeartbeat = lastHeartbeat;
        }
    }

    @Autowired
    public ExecutionHeartbeatService(@Autowired(required = false) ExecutionJpaRepository executionJpaRepository,
                                     @Autowired(required = false) SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                     @Autowired(required = false) OpenAutomateProperties properties) {
        this.executionJpaRepository = executionJpaRepository;
        this.suiteExecutionJpaRepository = suiteExecutionJpaRepository;
        OpenAutomateProperties.ExecutionProperties execProps = properties != null ? properties.getExecution() : null;
        this.leaseTtlSeconds = execProps != null ? execProps.getLeaseTtlSeconds() : 300;
        this.heartbeatIntervalMs = execProps != null ? execProps.getHeartbeatIntervalMs() : 20000;
    }

    public ExecutionHeartbeatService(ExecutionJpaRepository executionJpaRepository,
                                     int leaseTtlSeconds,
                                     long heartbeatIntervalMs) {
        this(executionJpaRepository, null, leaseTtlSeconds, heartbeatIntervalMs);
    }

    public ExecutionHeartbeatService(ExecutionJpaRepository executionJpaRepository,
                                     SuiteExecutionJpaRepository suiteExecutionJpaRepository,
                                     int leaseTtlSeconds,
                                     long heartbeatIntervalMs) {
        this.executionJpaRepository = executionJpaRepository;
        this.suiteExecutionJpaRepository = suiteExecutionJpaRepository;
        this.leaseTtlSeconds = Math.max(10, leaseTtlSeconds);
        this.heartbeatIntervalMs = Math.max(1000, heartbeatIntervalMs);
    }

    public int getLeaseTtlSeconds() {
        return leaseTtlSeconds;
    }

    public long getHeartbeatIntervalMs() {
        return heartbeatIntervalMs;
    }

    /**
     * Registers an active test case execution with this heartbeat service.
     */
    public void register(String executionId, long claimGeneration, String workerId) {
        if (executionId == null || executionId.isBlank()) {
            return;
        }
        fencedExecutions.remove(executionId);
        HeartbeatRecord record = new HeartbeatRecord(executionId, claimGeneration, workerId);
        activeRegistrations.put(executionId, record);
        log.debug("Registered execution '{}' for heartbeat with generation {} on worker '{}'",
                executionId, claimGeneration, workerId);
    }

    /**
     * Unregisters a test case execution when it reaches a terminal or cleanup outcome.
     */
    public void unregister(String executionId) {
        if (executionId != null) {
            activeRegistrations.remove(executionId);
            fencedExecutions.remove(executionId);
            log.debug("Unregistered execution '{}' from heartbeat service", executionId);
        }
    }

    /**
     * Checks if the test case execution has been fenced out.
     */
    public boolean isFenced(String executionId) {
        if (executionId == null) return false;
        if (fencedExecutions.contains(executionId)) {
            return true;
        }
        HeartbeatRecord record = activeRegistrations.get(executionId);
        return record != null && record.isFenced();
    }

    /**
     * Registers an active suite execution with this heartbeat service.
     */
    public void registerSuite(String suiteExecutionId, long claimGeneration, String workerId) {
        if (suiteExecutionId == null || suiteExecutionId.isBlank()) {
            return;
        }
        fencedSuites.remove(suiteExecutionId);
        HeartbeatRecord record = new HeartbeatRecord(suiteExecutionId, claimGeneration, workerId);
        activeSuiteRegistrations.put(suiteExecutionId, record);
        log.debug("Registered suite execution '{}' for heartbeat with generation {} on worker '{}'",
                suiteExecutionId, claimGeneration, workerId);
    }

    /**
     * Unregisters a suite execution when it reaches a terminal or cleanup outcome.
     */
    public void unregisterSuite(String suiteExecutionId) {
        if (suiteExecutionId != null) {
            activeSuiteRegistrations.remove(suiteExecutionId);
            fencedSuites.remove(suiteExecutionId);
            log.debug("Unregistered suite execution '{}' from heartbeat service", suiteExecutionId);
        }
    }

    /**
     * Checks if the suite execution has been fenced out.
     */
    public boolean isSuiteFenced(String suiteExecutionId) {
        if (suiteExecutionId == null) return false;
        if (fencedSuites.contains(suiteExecutionId)) {
            return true;
        }
        HeartbeatRecord record = activeSuiteRegistrations.get(suiteExecutionId);
        return record != null && record.isFenced();
    }

    /**
     * Renews the lease for a specific test case execution.
     * Updates last_heartbeat_at = NOW() and claim_expires_at = NOW() + INTERVAL '5 minutes'
     * conditionally matching (id = :id AND claim_generation = :generation AND status IN ('RUNNING', 'CANCEL_PENDING'))
     * with anti-resurrection guard (claim_expires_at >= :now).
     *
     * @return true if heartbeat renewal succeeded; false if fenced or completed
     */
    @Transactional
    public boolean renewHeartbeat(String executionId) {
        HeartbeatRecord record = activeRegistrations.get(executionId);
        if (record == null) {
            return false;
        }

        if (executionJpaRepository == null) {
            record.setLastHeartbeat(Instant.now());
            return true;
        }

        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(leaseTtlSeconds);

        int updated = executionJpaRepository.updateHeartbeat(
                record.getExecutionId(),
                record.getClaimGeneration(),
                now,
                expiresAt,
                RENEWABLE_EXECUTION_STATUSES,
                now
        );

        if (updated > 0) {
            record.setLastHeartbeat(now);
            log.trace("Renewed lease heartbeat for execution '{}' (generation {}) until {}",
                    record.getExecutionId(), record.getClaimGeneration(), expiresAt);
            return true;
        } else {
            // Heartbeat rejected: either lease expired and generation advanced, or cancelled/completed
            record.setFenced(true);
            fencedExecutions.add(executionId);
            log.warn("Heartbeat for execution '{}' (generation {}) matched 0 rows. Worker is fenced or terminal.",
                    record.getExecutionId(), record.getClaimGeneration());
            activeRegistrations.remove(executionId);
            return false;
        }
    }

    /**
     * Renews the lease for a specific suite execution.
     * Updates last_heartbeat_at = NOW() and claim_expires_at = NOW() + INTERVAL '5 minutes'
     * conditionally matching (id = :id AND claim_generation = :generation AND status IN ('RUNNING', 'CANCEL_PENDING'))
     * with anti-resurrection guard (claim_expires_at >= :now).
     *
     * @return true if heartbeat renewal succeeded; false if fenced or completed
     */
    @Transactional
    public boolean renewSuiteHeartbeat(String suiteExecutionId) {
        HeartbeatRecord record = activeSuiteRegistrations.get(suiteExecutionId);
        if (record == null) {
            return false;
        }

        if (suiteExecutionJpaRepository == null) {
            record.setLastHeartbeat(Instant.now());
            return true;
        }

        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(leaseTtlSeconds);

        int updated = suiteExecutionJpaRepository.updateHeartbeat(
                record.getExecutionId(),
                record.getClaimGeneration(),
                now,
                expiresAt,
                RENEWABLE_SUITE_STATUSES,
                now
        );

        if (updated > 0) {
            record.setLastHeartbeat(now);
            log.trace("Renewed lease heartbeat for suite execution '{}' (generation {}) until {}",
                    record.getExecutionId(), record.getClaimGeneration(), expiresAt);
            return true;
        } else {
            // Heartbeat rejected: either lease expired and generation advanced, or cancelled/completed
            record.setFenced(true);
            fencedSuites.add(suiteExecutionId);
            log.warn("Heartbeat for suite execution '{}' (generation {}) matched 0 rows. Suite worker is fenced or terminal.",
                    record.getExecutionId(), record.getClaimGeneration());
            activeSuiteRegistrations.remove(suiteExecutionId);
            return false;
        }
    }

    /**
     * Renews all active test case and suite execution leases. Invoked periodically by Spring scheduling.
     */
    @Scheduled(scheduler = "defaultSimpleAsyncTaskScheduler", fixedDelayString = "${openautomate.execution.heartbeat-interval-ms:20000}", initialDelay = 5000)
    public void renewAllHeartbeats() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        if (!activeRegistrations.isEmpty()) {
            for (String executionId : activeRegistrations.keySet()) {
                try {
                    renewHeartbeat(executionId);
                } catch (Exception ex) {
                    log.warn("Failed to renew heartbeat for execution '{}': {}", executionId, ex.getMessage());
                }
            }
        }

        if (!activeSuiteRegistrations.isEmpty()) {
            for (String suiteExecutionId : activeSuiteRegistrations.keySet()) {
                try {
                    renewSuiteHeartbeat(suiteExecutionId);
                } catch (Exception ex) {
                    log.warn("Failed to renew heartbeat for suite execution '{}': {}", suiteExecutionId, ex.getMessage());
                }
            }
        }
    }

    public Map<String, HeartbeatRecord> getActiveRegistrations() {
        return activeRegistrations;
    }

    public Map<String, HeartbeatRecord> getActiveSuiteRegistrations() {
        return activeSuiteRegistrations;
    }
}
