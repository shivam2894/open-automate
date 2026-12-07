package com.openautomate.repository;

import com.openautomate.repository.entity.ExecutionArtifactEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface ExecutionArtifactJpaRepository extends JpaRepository<ExecutionArtifactEntity, String> {

    List<ExecutionArtifactEntity> findByExecutionId(String executionId);

    Optional<ExecutionArtifactEntity> findByExecutionIdAndFilename(String executionId, String filename);

    Optional<ExecutionArtifactEntity> findByExecutionIdAndClaimGenerationAndIdempotencyKey(
            String executionId, long claimGeneration, String idempotencyKey);

    boolean existsByStorageKey(String storageKey);

    List<ExecutionArtifactEntity> findByArtifactTypeAndDeletedAtIsNullAndCapturedAtBefore(
            String artifactType, Instant cutoff);
}
