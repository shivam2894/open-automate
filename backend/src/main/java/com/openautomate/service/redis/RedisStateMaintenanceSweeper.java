package com.openautomate.service.redis;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.service.execution.ExecutionSnapshotService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Background maintenance sweeper unlinking terminal progress snapshots older than 1 hour
 * to proactively reclaim RAM on Redis State (Instance 2, noeviction).
 */
@Service
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class RedisStateMaintenanceSweeper {

    private static final Logger log = LoggerFactory.getLogger(RedisStateMaintenanceSweeper.class);

    private final ExecutionSnapshotService snapshotService;
    private final ExecutionJpaRepository executionRepository;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    public RedisStateMaintenanceSweeper(
            @Autowired(required = false) ExecutionSnapshotService snapshotService,
            @Autowired(required = false) ExecutionJpaRepository executionRepository) {
        this.snapshotService = snapshotService;
        this.executionRepository = executionRepository;
    }

    /**
     * Executes proactive cleanup every 10 minutes.
     */
    @Scheduled(fixedRate = 600000, initialDelay = 60000)
    public void sweepTerminalSnapshots() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        if (snapshotService == null || executionRepository == null) {
            return;
        }

        try {
            Instant oneHourAgo = Instant.now().minus(1, ChronoUnit.HOURS);
            // Find recent terminal executions that ended over 1 hour ago
            List<ExecutionEntity> oldExecutions = executionRepository.findAll().stream()
                    .filter(e -> e.getEndTime() != null && e.getEndTime().isBefore(oneHourAgo))
                    .toList();

            for (ExecutionEntity exec : oldExecutions) {
                snapshotService.unlinkSnapshot(exec.getId());
            }

            if (!oldExecutions.isEmpty()) {
                log.info("RedisStateMaintenanceSweeper unlinked {} terminal execution snapshots older than 1 hour",
                        oldExecutions.size());
            }
        } catch (Exception ex) {
            log.warn("RedisStateMaintenanceSweeper execution failed: {}", ex.getMessage());
        }
    }
}

