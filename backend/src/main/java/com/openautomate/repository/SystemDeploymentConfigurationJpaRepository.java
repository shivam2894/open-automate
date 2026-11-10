package com.openautomate.repository;

import com.openautomate.repository.entity.SystemDeploymentConfigurationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface SystemDeploymentConfigurationJpaRepository extends JpaRepository<SystemDeploymentConfigurationEntity, Integer> {

    default Optional<SystemDeploymentConfigurationEntity> findAuthoritativeConfiguration() {
        return findById(SystemDeploymentConfigurationEntity.SINGLETON_ID);
    }
}

