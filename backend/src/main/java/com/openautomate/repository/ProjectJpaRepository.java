package com.openautomate.repository;

import com.openautomate.repository.entity.ProjectEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ProjectJpaRepository extends JpaRepository<ProjectEntity, String> {

    Optional<ProjectEntity> findByNameIgnoreCase(String name);

    Optional<ProjectEntity> findByFilesystemPath(String filesystemPath);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM ProjectEntity p WHERE p.id = :id")
    Optional<ProjectEntity> findByIdForUpdate(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("SELECT p FROM ProjectEntity p WHERE p.id = :id")
    Optional<ProjectEntity> findByIdForShare(@Param("id") String id);

    long countByOwnerId(java.util.UUID ownerId);

    java.util.List<ProjectEntity> findByOwnerId(java.util.UUID ownerId);

    @Query("""
        SELECT new com.openautomate.dto.admin.AdminProjectSummaryResponse(
            p.id,
            p.name,
            p.projectType,
            p.createdAt,
            p.updatedAt,
            u.id,
            u.email,
            u.fullName,
            u.status,
            (SELECT COUNT(m) FROM ProjectMembershipEntity m WHERE m.projectId = p.id),
            p.createdBy,
            c.email,
            c.fullName
        )
        FROM ProjectEntity p
        LEFT JOIN UserEntity u ON p.ownerId = u.id
        LEFT JOIN UserEntity c ON p.createdBy = CAST(c.id AS string)
        WHERE (:search IS NULL OR LOWER(p.name) LIKE :search OR LOWER(u.email) LIKE :search)
          AND (:ownerStatus IS NULL OR u.status = :ownerStatus)
        ORDER BY p.createdAt DESC, p.id DESC
    """)
    org.springframework.data.domain.Page<com.openautomate.dto.admin.AdminProjectSummaryResponse> findAdminProjectSummaries(
            @Param("search") String search,
            @Param("ownerStatus") com.openautomate.model.auth.UserStatus ownerStatus,
            org.springframework.data.domain.Pageable pageable
    );

    @Query("""
        SELECT new com.openautomate.dto.admin.AdminProjectSummaryResponse(
            p.id,
            p.name,
            p.projectType,
            p.createdAt,
            p.updatedAt,
            u.id,
            u.email,
            u.fullName,
            u.status,
            (SELECT COUNT(m) FROM ProjectMembershipEntity m WHERE m.projectId = p.id),
            p.createdBy,
            c.email,
            c.fullName
        )
        FROM ProjectEntity p
        LEFT JOIN UserEntity u ON p.ownerId = u.id
        LEFT JOIN UserEntity c ON p.createdBy = CAST(c.id AS string)
        WHERE p.id = :id
    """)
    Optional<com.openautomate.dto.admin.AdminProjectSummaryResponse> findAdminProjectSummaryById(@Param("id") String id);
}

