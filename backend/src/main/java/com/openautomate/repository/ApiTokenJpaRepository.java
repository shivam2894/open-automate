package com.openautomate.repository;

import com.openautomate.repository.entity.ApiTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ApiTokenJpaRepository extends JpaRepository<ApiTokenEntity, UUID> {

    Optional<ApiTokenEntity> findByKeyId(String keyId);

    List<ApiTokenEntity> findAllByServiceAccountId(UUID serviceAccountId);

    List<ApiTokenEntity> findAllByUserId(UUID userId);

    Optional<ApiTokenEntity> findByIdAndServiceAccountId(UUID id, UUID serviceAccountId);

    Optional<ApiTokenEntity> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByKeyId(String keyId);

    @Query("SELECT t FROM ApiTokenEntity t WHERE t.serviceAccountId = :serviceAccountId AND t.revokedAt IS NULL")
    List<ApiTokenEntity> findActiveTokensByServiceAccountId(@Param("serviceAccountId") UUID serviceAccountId);

    @Query("SELECT t FROM ApiTokenEntity t WHERE t.userId = :userId AND t.revokedAt IS NULL")
    List<ApiTokenEntity> findActiveTokensByUserId(@Param("userId") UUID userId);
}
