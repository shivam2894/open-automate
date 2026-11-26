package com.openautomate.repository;

import com.openautomate.repository.entity.StepExecutionResultEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface StepExecutionResultJpaRepository extends JpaRepository<StepExecutionResultEntity, String> {

    List<StepExecutionResultEntity> findByExecutionIdOrderByExecutionSeqAsc(String executionId);

    List<StepExecutionResultEntity> findByExecutionIdOrderByStepIndexAsc(String executionId);

    Optional<StepExecutionResultEntity> findByInvocationId(String invocationId);

    Optional<StepExecutionResultEntity> findByExecutionIdAndClaimGenerationAndDataIterationIndexAndExecutionSeq(
            String executionId,
            long claimGeneration,
            int dataIterationIndex,
            int executionSeq
    );

    Optional<StepExecutionResultEntity> findByExecutionIdAndClaimGenerationAndDataIterationIndexAndStepIndex(
            String executionId,
            long claimGeneration,
            int dataIterationIndex,
            int stepIndex
    );
}
