package com.openautomate.repository;

import com.openautomate.repository.entity.PlatformBootstrapStateEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;

@Repository
public interface PlatformBootstrapStateJpaRepository extends JpaRepository<PlatformBootstrapStateEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM PlatformBootstrapStateEntity s WHERE s.id = :id")
    Optional<PlatformBootstrapStateEntity> findByIdForUpdate(@Param("id") String id);

    default Optional<PlatformBootstrapStateEntity> findGlobalStateForUpdate() {
        return findByIdForUpdate(PlatformBootstrapStateEntity.SINGLETON_ID);
    }
}

