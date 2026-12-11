package com.openautomate.repository;

import com.openautomate.repository.entity.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserJpaRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByEmailIgnoreCase(String email);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT u FROM UserEntity u WHERE u.id = :id")
    Optional<UserEntity> findByIdForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);

    @org.springframework.data.jpa.repository.Query("SELECT COUNT(u) FROM UserEntity u JOIN u.platformRoles r WHERE r.role = :role AND u.status = :status")
    long countByRoleAndStatus(@org.springframework.data.repository.query.Param("role") com.openautomate.model.auth.PlatformRole role,
                              @org.springframework.data.repository.query.Param("status") com.openautomate.model.auth.UserStatus status);

    @org.springframework.data.jpa.repository.Query("SELECT u FROM UserEntity u WHERE " +
            "(:search IS NULL OR :search = '' OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(u.fullName) LIKE LOWER(CONCAT('%', :search, '%'))) AND " +
            "(:status IS NULL OR u.status = :status)")
    org.springframework.data.domain.Page<UserEntity> searchUsers(@org.springframework.data.repository.query.Param("search") String search,
                                                                 @org.springframework.data.repository.query.Param("status") com.openautomate.model.auth.UserStatus status,
                                                                 org.springframework.data.domain.Pageable pageable);
}
