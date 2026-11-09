package com.openautomate.repository;

import com.openautomate.repository.entity.ArtifactReconciliationClaimEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ArtifactReconciliationClaimJpaRepository
        extends JpaRepository<ArtifactReconciliationClaimEntity, String> {

    @Query("SELECT c FROM ArtifactReconciliationClaimEntity c WHERE c.storageKey = :storageKey AND c.status = 'CLAIMED' AND c.expiresAt > :now")
    Optional<ArtifactReconciliationClaimEntity> findActiveClaimForStorageKey(@Param("storageKey") String storageKey, @Param("now") Instant now);

    @Modifying
    @Query(value = "INSERT INTO public.artifact_reconciliation_claims (storage_key, claim_id, reconciler_node_id, status, claimed_at, expires_at) " +
                   "VALUES (:storageKey, :claimId, :nodeId, 'CLAIMED', clock_timestamp(), clock_timestamp() + INTERVAL '2 minutes') " +
                   "ON CONFLICT (storage_key) DO UPDATE " +
                   "SET claim_id = EXCLUDED.claim_id, " +
                   "    reconciler_node_id = EXCLUDED.reconciler_node_id, " +
                   "    status = 'CLAIMED', " +
                   "    claimed_at = clock_timestamp(), " +
                   "    expires_at = clock_timestamp() + INTERVAL '2 minutes', " +
                   "    completed_at = NULL " +
                   "WHERE public.artifact_reconciliation_claims.status IN ('ABORTED', 'COMPLETED') " +
                   "   OR public.artifact_reconciliation_claims.expires_at < clock_timestamp()", nativeQuery = true)
    int upsertReconciliationClaim(@Param("storageKey") String storageKey,
                                  @Param("claimId") UUID claimId,
                                  @Param("nodeId") String nodeId);
}

