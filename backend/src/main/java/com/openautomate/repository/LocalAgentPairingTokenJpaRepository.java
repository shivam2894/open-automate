package com.openautomate.repository;

import com.openautomate.repository.entity.LocalAgentPairingTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface LocalAgentPairingTokenJpaRepository extends JpaRepository<LocalAgentPairingTokenEntity, UUID> {
    Optional<LocalAgentPairingTokenEntity> findByTokenHash(String tokenHash);
}
