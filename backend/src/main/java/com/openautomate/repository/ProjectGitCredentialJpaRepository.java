package com.openautomate.repository;

import com.openautomate.repository.entity.ProjectGitCredentialEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ProjectGitCredentialJpaRepository extends JpaRepository<ProjectGitCredentialEntity, String> {
    Optional<ProjectGitCredentialEntity> findByProjectId(String projectId);
    void deleteByProjectId(String projectId);
}
