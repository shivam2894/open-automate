package com.openautomate.repository;

import com.openautomate.repository.entity.DatasetVariableMappingEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DatasetVariableMappingJpaRepository extends JpaRepository<DatasetVariableMappingEntity, String> {

    List<DatasetVariableMappingEntity> findByDatasetIdOrderByCreatedAtAsc(String datasetId);

    List<DatasetVariableMappingEntity> findByProjectId(String projectId);

    Optional<DatasetVariableMappingEntity> findByDatasetIdAndIsDefaultTrue(String datasetId);

    Optional<DatasetVariableMappingEntity> findByDatasetIdAndName(String datasetId, String name);

    boolean existsByDatasetIdAndName(String datasetId, String name);
}
