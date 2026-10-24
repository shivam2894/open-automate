package com.openautomate.service.execution;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Service managing periodic worker heartbeats and execution lease extensions.
 * Renews claim_expires_at (5-minute TTL) every 20 seconds as long as the worker
 * maintains the authoritative claim_generation and execution remains in RUNNING state.
 */
@Service
public class ExecutionHeartbeatService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionHeartbeatService.class);

    private final ExecutionJpaRepository executionJpaRepository;
    private final int leaseTtlSeconds;
    private final long heartbeatIntervalMs;

    private final ConcurrentHashMap<String, HeartbeatRecord> activeRegistrations = new ConcurrentHashMap<>();
    private final java.util.Set<String> fencedExecutions = ConcurrentHashMap.newKeySet();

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
                                     @Autowired(required = false) OpenAutomateProperties properties) {
        this.executionJpaRepository = executionJpaRepository;
        OpenAutomateProperties.ExecutionProperties execProps = properties != null ? properties.getExecution() : null;
        this.leaseTtlSeconds = execProps != null ? execProps.getLeaseTtlSeconds() : 300;
        this.heartbeatIntervalMs = execProps != null ? execProps.getHeartbeatIntervalMs() : 20000;
    }

    public ExecutionHeartbeatService(ExecutionJpaRepository executionJpaRepository,
                                     int leaseTtlSeconds,
                                     long heartbeatIntervalMs) {
        this.executionJpaRepository = executionJpaRepository;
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
     * Registers an active execution with this heartbeat service.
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
     * Unregisters an execution when it reaches a terminal or cleanup outcome.
     */
    public void unregister(String executionId) {
        if (executionId != null) {
            activeRegistrations.remove(executionId);
            fencedExecutions.remove(executionId);
            log.debug("Unregistered execution '{}' from heartbeat service", executionId);
        }
    }

    /**
     * Checks if the execution has been fenced out.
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
     * Renews the lease for a specific execution.
     * Updates last_heartbeat_at = NOW() and claim_expires_at = NOW() + INTERVAL '5 minutes'
     * conditionally matching (id = :id AND claim_generation = :generation AND status = 'RUNNING').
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
                ExecutionStatus.RUNNING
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
     * Renews all active execution leases. Invoked periodically by Spring scheduling.
     */
    @Scheduled(fixedDelayString = "${openautomate.execution.heartbeat-interval-ms:20000}", initialDelay = 5000)
    public void renewAllHeartbeats() {
        if (activeRegistrations.isEmpty()) {
            return;
        }
        for (String executionId : activeRegistrations.keySet()) {
            try {
                renewHeartbeat(executionId);
            } catch (Exception ex) {
                log.warn("Failed to renew heartbeat for execution '{}': {}", executionId, ex.getMessage());
            }
        }
    }

    public Map<String, HeartbeatRecord> getActiveRegistrations() {
        return activeRegistrations;
    }
}
