package com.openautomate.service.deployment;

import com.openautomate.model.deployment.DeploymentLifecycleState;
import com.openautomate.repository.SystemDeploymentConfigurationJpaRepository;
import com.openautomate.repository.entity.SystemDeploymentConfigurationEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Service managing authoritative worker grid capacity lifecycle state and desired worker pool.
 * Persisted in `system_deployment_configuration` singleton row (id=1).
 */
@Service
public class DeploymentLifecycleService {

    private static final Logger log = LoggerFactory.getLogger(DeploymentLifecycleService.class);

    private final SystemDeploymentConfigurationJpaRepository repository;
    private final ReentrantLock mutationLock = new ReentrantLock();

    public DeploymentLifecycleService(SystemDeploymentConfigurationJpaRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public SystemDeploymentConfigurationEntity getCurrentConfiguration() {
        return repository.findAuthoritativeConfiguration()
                .orElseGet(() -> new SystemDeploymentConfigurationEntity(
                        DeploymentLifecycleState.UNPROVISIONED, 0, "SYSTEM"
                ));
    }

    @Transactional(readOnly = true)
    public DeploymentLifecycleState getLifecycleState() {
        return getCurrentConfiguration().getLifecycleState();
    }

    @Transactional(readOnly = true)
    public int getDesiredWorkers() {
        return getCurrentConfiguration().getDesiredWorkers();
    }

    @Transactional
    public SystemDeploymentConfigurationEntity transitionLifecycleState(DeploymentLifecycleState newState, String updatedBy) {
        Objects.requireNonNull(newState, "Target lifecycle state must not be null");
        mutationLock.lock();
        try {
            SystemDeploymentConfigurationEntity entity = repository.findAuthoritativeConfiguration()
                    .orElseGet(() -> new SystemDeploymentConfigurationEntity(DeploymentLifecycleState.UNPROVISIONED, 0, "SYSTEM"));

            DeploymentLifecycleState currentState = entity.getLifecycleState();
            if (currentState == newState) {
                log.debug("Lifecycle state transition is a no-op: already in state {}", newState);
                return entity;
            }

            validateTransition(currentState, newState);

            entity.setLifecycleState(newState);
            entity.setUpdatedAt(Instant.now());
            entity.setUpdatedBy(updatedBy != null && !updatedBy.isBlank() ? updatedBy : "SYSTEM");

            SystemDeploymentConfigurationEntity saved = repository.saveAndFlush(entity);
            log.info("Transitioned cluster deployment capacity lifecycle: {} -> {} (updated by: {})",
                    currentState, newState, entity.getUpdatedBy());
            return saved;
        } finally {
            mutationLock.unlock();
        }
    }

    @Transactional
    public SystemDeploymentConfigurationEntity setDesiredWorkers(int desiredWorkers, String updatedBy) {
        if (desiredWorkers < 0) {
            throw new IllegalArgumentException("desiredWorkers cannot be negative: " + desiredWorkers);
        }

        mutationLock.lock();
        try {
            SystemDeploymentConfigurationEntity entity = repository.findAuthoritativeConfiguration()
                    .orElseGet(() -> new SystemDeploymentConfigurationEntity(DeploymentLifecycleState.UNPROVISIONED, 0, "SYSTEM"));

            int previousDesired = entity.getDesiredWorkers();
            entity.setDesiredWorkers(desiredWorkers);
            entity.setUpdatedAt(Instant.now());
            entity.setUpdatedBy(updatedBy != null && !updatedBy.isBlank() ? updatedBy : "SYSTEM");

            SystemDeploymentConfigurationEntity saved = repository.saveAndFlush(entity);
            log.info("Updated desired worker capacity: {} -> {} (updated by: {})",
                    previousDesired, desiredWorkers, entity.getUpdatedBy());
            return saved;
        } finally {
            mutationLock.unlock();
        }
    }

    private void validateTransition(DeploymentLifecycleState from, DeploymentLifecycleState to) {
        // Allowed transitions:
        // UNPROVISIONED <-> ACTIVE
        // ACTIVE -> DRAINING
        // DRAINING -> DECOMMISSIONED
        // DRAINING -> ACTIVE (rollback)
        // DECOMMISSIONED -> UNPROVISIONED or ACTIVE (re-activation)
        boolean valid = switch (from) {
            case UNPROVISIONED -> to == DeploymentLifecycleState.ACTIVE || to == DeploymentLifecycleState.DECOMMISSIONED;
            case ACTIVE -> to == DeploymentLifecycleState.UNPROVISIONED || to == DeploymentLifecycleState.DRAINING || to == DeploymentLifecycleState.DECOMMISSIONED;
            case DRAINING -> to == DeploymentLifecycleState.DECOMMISSIONED || to == DeploymentLifecycleState.ACTIVE;
            case DECOMMISSIONED -> to == DeploymentLifecycleState.UNPROVISIONED || to == DeploymentLifecycleState.ACTIVE;
        };

        if (!valid) {
            throw new IllegalStateException("Illegal capacity lifecycle state transition: " + from + " -> " + to);
        }
    }
}

