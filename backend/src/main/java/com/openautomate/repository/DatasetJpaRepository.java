package com.openautomate.repository;

import com.openautomate.repository.entity.DatasetEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DatasetJpaRepository extends JpaRepository<DatasetEntity, String> {

    List<DatasetEntity> findByProjectIdOrderByUpdatedAtDesc(String projectId);

    Optional<DatasetEntity> findByProjectIdAndName(String projectId, String name);

    Optional<DatasetEntity> findByProjectIdAndStoragePath(String projectId, String storagePath);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DatasetEntity d WHERE d.id = :id")
    Optional<DatasetEntity> findByIdForUpdate(@Param("id") String id);

    boolean existsByProjectIdAndName(String projectId, String name);
}
