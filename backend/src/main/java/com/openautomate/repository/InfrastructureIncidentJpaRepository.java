package com.openautomate.repository;

import com.openautomate.repository.entity.InfrastructureIncidentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InfrastructureIncidentJpaRepository extends JpaRepository<InfrastructureIncidentEntity, UUID> {

    Optional<InfrastructureIncidentEntity> findByFingerprint(String fingerprint);

    List<InfrastructureIncidentEntity> findByStatus(String status);
}

