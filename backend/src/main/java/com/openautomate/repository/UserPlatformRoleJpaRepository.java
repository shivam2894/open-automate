package com.openautomate.repository;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.repository.entity.UserPlatformRoleEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserPlatformRoleJpaRepository extends JpaRepository<UserPlatformRoleEntity, UserPlatformRoleEntity.UserPlatformRoleId> {

    List<UserPlatformRoleEntity> findByUserId(UUID userId);

    Optional<UserPlatformRoleEntity> findByUserIdAndRole(UUID userId, PlatformRole role);

    boolean existsByUserIdAndRole(UUID userId, PlatformRole role);

    boolean existsByRole(PlatformRole role);

    @Modifying
    @Query("DELETE FROM UserPlatformRoleEntity r WHERE r.userId = :userId AND r.role = :role")
    int deleteByUserIdAndRole(@Param("userId") UUID userId, @Param("role") PlatformRole role);

    @Modifying
    @Query("DELETE FROM UserPlatformRoleEntity r WHERE r.userId = :userId")
    int deleteByUserId(@Param("userId") UUID userId);
}
