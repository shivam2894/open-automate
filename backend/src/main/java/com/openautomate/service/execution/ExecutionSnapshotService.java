package com.openautomate.service.execution;

import com.openautomate.dto.execution.ExecutionProgressSnapshotDto;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.StepExecutionResultJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.StepExecutionResultEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Manages 24-hour ephemeral progress snapshots in Redis State (Port 6380, noeviction)
 * with strictly monotonic sequence watermark enforcement and PostgreSQL fallback.
 */
@Service
@ConditionalOnProperty(name = "openautomate.redis.enabled", havingValue = "true", matchIfMissing = true)
public class ExecutionSnapshotService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionSnapshotService.class);
    private static final String SNAPSHOT_KEY_PREFIX = "openautomate:state:execution:snapshot:";
    private static final Duration SNAPSHOT_TTL = Duration.ofHours(24);

    private final StringRedisTemplate redisStateTemplate;
    private final ObjectMapper objectMapper;
    private final ExecutionJpaRepository executionJpaRepository;
    private final StepExecutionResultJpaRepository stepExecutionResultJpaRepository;

    public ExecutionSnapshotService(
            @Qualifier("stringRedisStateTemplate") StringRedisTemplate redisStateTemplate,
            ObjectMapper objectMapper,
            @Autowired(required = false) ExecutionJpaRepository executionJpaRepository,
            @Autowired(required = false) StepExecutionResultJpaRepository stepExecutionResultJpaRepository) {
        this.redisStateTemplate = redisStateTemplate;
        this.objectMapper = objectMapper;
        this.executionJpaRepository = executionJpaRepository;
        this.stepExecutionResultJpaRepository = stepExecutionResultJpaRepository;
    }

    /**
     * Updates the execution progress snapshot in Redis State.
     * Enforces that sequence_watermark is strictly monotonic.
     */
    public boolean updateSnapshot(ExecutionProgressSnapshotDto candidate) {
        if (candidate == null || candidate.getExecutionId() == null) {
            return false;
        }
        String key = SNAPSHOT_KEY_PREFIX + candidate.getExecutionId();

        try {
            String existingJson = redisStateTemplate.opsForValue().get(key);
            if (existingJson != null && !existingJson.isBlank()) {
                ExecutionProgressSnapshotDto existing = objectMapper.readValue(existingJson, ExecutionProgressSnapshotDto.class);
                if (candidate.getSequenceWatermark() < existing.getSequenceWatermark()) {
                    log.warn("Disregarding out-of-order snapshot update for execution '{}': candidate watermark {} < existing watermark {}",
                            candidate.getExecutionId(), candidate.getSequenceWatermark(), existing.getSequenceWatermark());
                    return false;
                }
            }

            String serialized = objectMapper.writeValueAsString(candidate);
            redisStateTemplate.opsForValue().set(key, serialized, SNAPSHOT_TTL);
            return true;
        } catch (Exception ex) {
            log.warn("Failed to update execution snapshot for '{}' in Redis State: {}", candidate.getExecutionId(), ex.getMessage());
            return false;
        }
    }

    /**
     * Retrieves the progress snapshot, attempting fast-path Redis State read (< 0.5ms)
     * and falling back to PostgreSQL on cache miss or Redis outage.
     */
    public Optional<ExecutionProgressSnapshotDto> getSnapshot(String executionId) {
        if (executionId == null || executionId.isBlank()) {
            return Optional.empty();
        }
        String key = SNAPSHOT_KEY_PREFIX + executionId;

        // 1. Try fast-path Redis State
        try {
            String json = redisStateTemplate.opsForValue().get(key);
            if (json != null && !json.isBlank()) {
                return Optional.of(objectMapper.readValue(json, ExecutionProgressSnapshotDto.class));
            }
        } catch (Exception ex) {
            log.warn("Redis State read error for snapshot '{}', falling back to PostgreSQL: {}", executionId, ex.getMessage());
        }

        // 2. Fallback to PostgreSQL
        if (executionJpaRepository == null) {
            return Optional.empty();
        }

        try {
            Optional<ExecutionEntity> execOpt = executionJpaRepository.findById(executionId);
            if (execOpt.isEmpty()) {
                return Optional.empty();
            }
            ExecutionEntity exec = execOpt.get();

            List<StepExecutionResultEntity> steps = stepExecutionResultJpaRepository != null
                    ? stepExecutionResultJpaRepository.findByExecutionIdOrderByStepIndexAsc(executionId)
                    : List.of();

            int currentStepIndex = steps.isEmpty() ? 0 : steps.size();
            String lastStepName = steps.isEmpty() ? "" : steps.get(steps.size() - 1).getStepName();
            String lastStepStatus = steps.isEmpty() ? "" : steps.get(steps.size() - 1).getStatus().name();
            long lastStepDuration = steps.isEmpty() ? 0L : steps.get(steps.size() - 1).getDurationMs();
            long startTimeMs = exec.getStartTime() != null ? exec.getStartTime().toEpochMilli() : System.currentTimeMillis();
            long updatedAtMs = exec.getEndTime() != null ? exec.getEndTime().toEpochMilli() : startTimeMs + exec.getDurationMs();

            ExecutionProgressSnapshotDto snapshot = new ExecutionProgressSnapshotDto(
                    exec.getId(),
                    exec.getProject() != null ? exec.getProject().getId() : "",
                    exec.getStatus().name(),
                    currentStepIndex,
                    exec.getTotalSteps(),
                    lastStepName,
                    lastStepStatus,
                    lastStepDuration,
                    startTimeMs,
                    updatedAtMs,
                    currentStepIndex
            );

            // Re-populate Redis State on fallback read
            try {
                redisStateTemplate.opsForValue().set(key, objectMapper.writeValueAsString(snapshot), SNAPSHOT_TTL);
            } catch (Exception ignored) {
            }

            return Optional.of(snapshot);
        } catch (Exception ex) {
            log.error("PostgreSQL fallback failed for execution snapshot '{}': {}", executionId, ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Proactively unlinks a snapshot (e.g. from maintenance sweeper).
     */
    public void unlinkSnapshot(String executionId) {
        if (executionId == null || executionId.isBlank()) return;
        try {
            redisStateTemplate.unlink(SNAPSHOT_KEY_PREFIX + executionId);
        } catch (Exception ex) {
            log.warn("Failed to unlink snapshot for execution '{}': {}", executionId, ex.getMessage());
        }
    }
}

