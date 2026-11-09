package com.openautomate.repository;

import com.openautomate.repository.entity.WorkerSessionLeaseEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

@Repository
public interface WorkerSessionLeaseJpaRepository extends JpaRepository<WorkerSessionLeaseEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM WorkerSessionLeaseEntity w WHERE w.sessionId = :sessionId")
    Optional<WorkerSessionLeaseEntity> findByIdForUpdate(@Param("sessionId") String sessionId);

    List<WorkerSessionLeaseEntity> findByProjectIdAndSuiteExecutionId(String projectId, String suiteExecutionId);
}

