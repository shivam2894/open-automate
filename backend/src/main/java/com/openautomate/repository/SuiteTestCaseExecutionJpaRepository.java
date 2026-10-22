package com.openautomate.repository;

import com.openautomate.repository.entity.SuiteTestCaseExecutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SuiteTestCaseExecutionJpaRepository extends JpaRepository<SuiteTestCaseExecutionEntity, String> {

    List<SuiteTestCaseExecutionEntity> findBySuiteExecutionIdOrderByRunOrderAsc(String suiteExecutionId);
}
