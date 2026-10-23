package com.openautomate.repository;

import com.openautomate.repository.entity.ServiceAccountEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ServiceAccountJpaRepository extends JpaRepository<ServiceAccountEntity, UUID> {

    List<ServiceAccountEntity> findAllByProjectId(String projectId);

    Optional<ServiceAccountEntity> findByIdAndProjectId(UUID id, String projectId);

    Optional<ServiceAccountEntity> findByProjectIdAndName(String projectId, String name);

    boolean existsByProjectIdAndName(String projectId, String name);

    long countByProjectId(String projectId);
}
