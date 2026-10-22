package com.openautomate.repository;

import com.openautomate.repository.entity.StepExecutionResultEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StepExecutionResultJpaRepository extends JpaRepository<StepExecutionResultEntity, String> {

    List<StepExecutionResultEntity> findByExecutionIdOrderByStepIndexAsc(String executionId);
}
