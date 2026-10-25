package com.openautomate.repository;

import com.openautomate.repository.entity.ImportedTraceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ImportedTraceJpaRepository extends JpaRepository<ImportedTraceEntity, String> {

    List<ImportedTraceEntity> findByProjectIdOrderByCreatedAtDesc(String projectId);

    Optional<ImportedTraceEntity> findByIdAndProjectId(String id, String projectId);

    Optional<ImportedTraceEntity> findByProjectIdAndSha256Hash(String projectId, String sha256Hash);

    Optional<ImportedTraceEntity> findByProjectIdAndStoragePath(String projectId, String storagePath);
}
