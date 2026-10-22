package com.openautomate.repository;

import com.openautomate.model.auth.ProjectRole;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface ProjectMembershipJpaRepository extends JpaRepository<ProjectMembershipEntity, UUID> {

    List<ProjectMembershipEntity> findByProjectId(String projectId);

    List<ProjectMembershipEntity> findByUserId(UUID userId);

    Optional<ProjectMembershipEntity> findByProjectIdAndUserId(String projectId, UUID userId);

    boolean existsByProjectIdAndUserId(String projectId, UUID userId);

    long countByProjectIdAndRole(String projectId, ProjectRole role);

    void deleteByProjectIdAndUserId(String projectId, UUID userId);
}
