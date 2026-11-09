package com.openautomate.repository;

import com.openautomate.repository.entity.ConcurrencyReservationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ConcurrencyReservationJpaRepository extends JpaRepository<ConcurrencyReservationEntity, UUID> {

    Optional<ConcurrencyReservationEntity> findByExecutionId(String executionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ConcurrencyReservationEntity r WHERE r.executionId = :executionId")
    Optional<ConcurrencyReservationEntity> findByExecutionIdForUpdate(@Param("executionId") String executionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ConcurrencyReservationEntity r WHERE r.id = :id")
    Optional<ConcurrencyReservationEntity> findByIdForUpdate(@Param("id") UUID id);

    List<ConcurrencyReservationEntity> findByProjectIdAndStatus(String projectId, String status);

    List<ConcurrencyReservationEntity> findBySuiteExecutionIdAndStatus(String suiteExecutionId, String status);
}

