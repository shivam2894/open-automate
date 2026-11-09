package com.openautomate.repository;

import com.openautomate.repository.entity.ArtifactStorageCoordinationEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ArtifactStorageCoordinationJpaRepository
        extends JpaRepository<ArtifactStorageCoordinationEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM ArtifactStorageCoordinationEntity c WHERE c.storageKey = :storageKey")
    Optional<ArtifactStorageCoordinationEntity> findByStorageKeyForUpdate(@Param("storageKey") String storageKey);

    @Modifying
    @Query(value = "INSERT INTO public.artifact_storage_coordination (storage_key, fencing_generation, leadership_epoch) " +
                   "VALUES (:storageKey, 1, :currentEpoch) " +
                   "ON CONFLICT (storage_key) DO UPDATE " +
                   "SET fencing_generation = public.artifact_storage_coordination.fencing_generation + 1, " +
                   "    leadership_epoch = :currentEpoch, " +
                   "    updated_at = clock_timestamp()", nativeQuery = true)
    int upsertCoordinationRow(@Param("storageKey") String storageKey, @Param("currentEpoch") long currentEpoch);
}

