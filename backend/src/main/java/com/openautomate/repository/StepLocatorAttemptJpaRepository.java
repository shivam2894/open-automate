package com.openautomate.repository;

import com.openautomate.repository.entity.StepLocatorAttemptEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface StepLocatorAttemptJpaRepository extends JpaRepository<StepLocatorAttemptEntity, String> {

    List<StepLocatorAttemptEntity> findByStepResultInvocationIdOrderByPriorityAsc(String invocationId);
}
