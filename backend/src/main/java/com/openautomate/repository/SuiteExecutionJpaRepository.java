package com.openautomate.repository;

import com.openautomate.repository.entity.SuiteExecutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SuiteExecutionJpaRepository extends JpaRepository<SuiteExecutionEntity, String> {

    @Query("SELECT s FROM SuiteExecutionEntity s LEFT JOIN FETCH s.testCaseResults WHERE s.id = :id")
    Optional<SuiteExecutionEntity> findByIdWithDetails(@Param("id") String id);

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.project.id = :projectId ORDER BY s.startTime DESC")
    List<SuiteExecutionEntity> findByProjectIdOrderByStartTimeDesc(@Param("projectId") String projectId);

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.project.id = :projectId AND s.suiteId = :suiteId ORDER BY s.startTime DESC")
    List<SuiteExecutionEntity> findByProjectIdAndSuiteIdOrderByStartTimeDesc(
            @Param("projectId") String projectId,
            @Param("suiteId") String suiteId
    );
}
