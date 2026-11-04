package com.openautomate.repository;

import com.openautomate.repository.entity.StepExecutionResultEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface StepExecutionResultJpaRepository extends JpaRepository<StepExecutionResultEntity, String> {

    List<StepExecutionResultEntity> findByExecutionIdOrderByStepIndexAsc(String executionId);

    @Query("SELECT s FROM StepExecutionResultEntity s WHERE s.execution.id = :executionId AND s.claimGeneration = :claimGeneration AND s.dataIterationIndex = :dataIterationIndex AND s.stepIndex = :stepIndex")
    Optional<StepExecutionResultEntity> findByExecutionAndStep(
            @Param("executionId") String executionId,
            @Param("claimGeneration") long claimGeneration,
            @Param("dataIterationIndex") int dataIterationIndex,
            @Param("stepIndex") int stepIndex
    );
}
