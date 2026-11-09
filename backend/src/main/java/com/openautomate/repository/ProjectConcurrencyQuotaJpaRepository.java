package com.openautomate.repository;

import com.openautomate.repository.entity.ProjectConcurrencyQuotaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.Optional;

@Repository
public interface ProjectConcurrencyQuotaJpaRepository extends JpaRepository<ProjectConcurrencyQuotaEntity, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM ProjectConcurrencyQuotaEntity q WHERE q.projectId = :projectId")
    Optional<ProjectConcurrencyQuotaEntity> findByIdForUpdate(@Param("projectId") String projectId);

    @Query(value = "SELECT openautomate_system.decrement_project_quota(:projectId, :decrementCount)", nativeQuery = true)
    int decrementProjectQuota(@Param("projectId") String projectId, @Param("decrementCount") int decrementCount);
}

