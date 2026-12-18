package com.openautomate.repository;

import com.openautomate.repository.entity.ElementFingerprintEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ElementFingerprintJpaRepository extends JpaRepository<ElementFingerprintEntity, UUID> {

    Optional<ElementFingerprintEntity> findByIdAndProjectId(UUID id, String projectId);

    Optional<ElementFingerprintEntity> findFirstByProjectIdAndObjectIdAndStatusOrderByCreatedAtDesc(
            String projectId, String objectId, String status);

    Page<ElementFingerprintEntity> findByProjectIdAndObjectIdOrderByCreatedAtDesc(
            String projectId, String objectId, Pageable pageable);

    @Modifying
    @Query("UPDATE ElementFingerprintEntity f SET f.status = 'SUPERSEDED', f.updatedAt = :now " +
           "WHERE f.projectId = :projectId AND f.objectId = :objectId AND f.status = 'ACTIVE'")
    int supersedeActiveForObject(
            @Param("projectId") String projectId,
            @Param("objectId") String objectId,
            @Param("now") Instant now);
}
