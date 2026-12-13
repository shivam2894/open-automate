package com.openautomate.repository;

import com.openautomate.repository.entity.LocalAgentCredentialEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LocalAgentCredentialJpaRepository extends JpaRepository<LocalAgentCredentialEntity, String> {
    List<LocalAgentCredentialEntity> findByOwnerUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(UUID ownerUserId);
    Optional<LocalAgentCredentialEntity> findByCredentialHashAndRevokedAtIsNull(String credentialHash);
    Optional<LocalAgentCredentialEntity> findByWorkerIdAndOwnerUserId(String workerId, UUID ownerUserId);
}
