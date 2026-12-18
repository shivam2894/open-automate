package com.openautomate.repository;

import com.openautomate.repository.entity.LocatorHealingProposalEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LocatorHealingProposalJpaRepository extends JpaRepository<LocatorHealingProposalEntity, UUID> {

    Optional<LocatorHealingProposalEntity> findByIdAndProjectId(UUID id, String projectId);

    Optional<LocatorHealingProposalEntity> findByProjectIdAndIdempotencyKey(String projectId, String idempotencyKey);

    Optional<LocatorHealingProposalEntity> findFirstByProjectIdAndObjectIdAndOriginalStrategyAndOriginalValueAndProposedStrategyAndProposedValueAndStatusIn(
            String projectId,
            String objectId,
            String originalStrategy,
            String originalValue,
            String proposedStrategy,
            String proposedValue,
            Collection<String> statuses
    );

    Page<LocatorHealingProposalEntity> findByProjectIdOrderByCreatedAtDesc(String projectId, Pageable pageable);

    Page<LocatorHealingProposalEntity> findByProjectIdAndStatusOrderByCreatedAtDesc(
            String projectId, String status, Pageable pageable);

    Page<LocatorHealingProposalEntity> findByProjectIdAndObjectIdOrderByCreatedAtDesc(
            String projectId, String objectId, Pageable pageable);

    List<LocatorHealingProposalEntity> findByProjectIdAndObjectIdAndStatusIn(
            String projectId, String objectId, Collection<String> statuses);

    long countByProjectId(String projectId);

    long countByProjectIdAndStatus(String projectId, String status);

    @Query("SELECT COUNT(DISTINCT p.objectId) FROM LocatorHealingProposalEntity p WHERE p.projectId = :projectId")
    long countDistinctObjectIdByProjectId(@Param("projectId") String projectId);

    @Modifying
    @Query(value = "UPDATE locator_healing_proposals " +
                   "SET status = 'EXPIRED', resolved_at = :now, updated_at = :now " +
                   "WHERE id IN (" +
                   "  SELECT id FROM locator_healing_proposals " +
                   "  WHERE status = 'PENDING_APPROVAL' AND expires_at <= :now " +
                   "  ORDER BY expires_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED" +
                   ")", nativeQuery = true)
    int expireBatchSkipLocked(@Param("now") Instant now, @Param("batchSize") int batchSize);
}
