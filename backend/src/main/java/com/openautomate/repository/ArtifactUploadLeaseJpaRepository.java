package com.openautomate.repository;

import com.openautomate.repository.entity.ArtifactUploadLeaseEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ArtifactUploadLeaseJpaRepository extends JpaRepository<ArtifactUploadLeaseEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM ArtifactUploadLeaseEntity l WHERE l.leaseId = :leaseId")
    Optional<ArtifactUploadLeaseEntity> findByLeaseIdForUpdate(@Param("leaseId") UUID leaseId);

    @Query("SELECT l FROM ArtifactUploadLeaseEntity l WHERE l.storageKey = :storageKey AND l.status = 'ACTIVE' AND l.expiresAt > :now")
    Optional<ArtifactUploadLeaseEntity> findActiveLeaseForStorageKey(@Param("storageKey") String storageKey, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE ArtifactUploadLeaseEntity l SET l.expiresAt = :newExpiresAt, l.lastRenewedAt = :now " +
           "WHERE l.leaseId = :leaseId AND l.executionId = :executionId AND l.artifactId = :artifactId " +
           "AND l.storageKey = :storageKey AND l.workerId = :workerId AND l.workerIncarnationId = :workerIncarnationId " +
           "AND l.status = 'ACTIVE' AND l.expiresAt > :now")
    int renewLeaseConditionally(@Param("leaseId") UUID leaseId,
                                @Param("executionId") String executionId,
                                @Param("artifactId") String artifactId,
                                @Param("storageKey") String storageKey,
                                @Param("workerId") String workerId,
                                @Param("workerIncarnationId") String workerIncarnationId,
                                @Param("now") Instant now,
                                @Param("newExpiresAt") Instant newExpiresAt);
}

