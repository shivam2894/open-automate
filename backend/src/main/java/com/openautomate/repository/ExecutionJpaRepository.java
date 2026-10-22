package com.openautomate.repository;

import com.openautomate.repository.entity.ExecutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ExecutionJpaRepository extends JpaRepository<ExecutionEntity, String> {

    @Query("SELECT DISTINCT e FROM ExecutionEntity e LEFT JOIN FETCH e.stepResults LEFT JOIN FETCH e.artifacts WHERE e.id = :id")
    Optional<ExecutionEntity> findByIdWithDetails(@Param("id") String id);

    @Query("SELECT DISTINCT e FROM ExecutionEntity e LEFT JOIN FETCH e.stepResults LEFT JOIN FETCH e.artifacts WHERE e.project.id = :projectId ORDER BY e.startTime DESC")
    List<ExecutionEntity> findByProjectIdOrderByStartTimeDesc(@Param("projectId") String projectId);

    @Query("SELECT e FROM ExecutionEntity e WHERE e.project.id = :projectId AND e.testCaseId = :testCaseId ORDER BY e.startTime DESC")
    List<ExecutionEntity> findByProjectIdAndTestCaseIdOrderByStartTimeDesc(
            @Param("projectId") String projectId,
            @Param("testCaseId") String testCaseId
    );
}
