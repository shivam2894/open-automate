package com.openautomate.repository;

import com.openautomate.repository.entity.ArtifactStorageAuthorityLeadershipEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ArtifactStorageAuthorityLeadershipJpaRepository
        extends JpaRepository<ArtifactStorageAuthorityLeadershipEntity, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM ArtifactStorageAuthorityLeadershipEntity l WHERE l.singletonId = 1")
    Optional<ArtifactStorageAuthorityLeadershipEntity> findSingletonForUpdate();
}

