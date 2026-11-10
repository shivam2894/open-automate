package com.openautomate.repository;

import com.openautomate.repository.entity.InfrastructureIncidentEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InfrastructureIncidentJpaRepository extends JpaRepository<InfrastructureIncidentEntity, UUID> {

    Optional<InfrastructureIncidentEntity> findByFingerprint(String fingerprint);

    List<InfrastructureIncidentEntity> findByStatus(String status);

    @Query(value = "SELECT pg_advisory_xact_lock(hashtext(:fingerprint))", nativeQuery = true)
    void acquireFingerprintLock(@Param("fingerprint") String fingerprint);

    @Query("SELECT i FROM InfrastructureIncidentEntity i WHERE i.fingerprint = :fingerprint AND i.status IN ('OPEN', 'ACKNOWLEDGED', 'INVESTIGATING')")
    Optional<InfrastructureIncidentEntity> findActiveByFingerprint(@Param("fingerprint") String fingerprint);

    @Query("SELECT i FROM InfrastructureIncidentEntity i WHERE i.fingerprint = :fingerprint ORDER BY i.firstSeenAt DESC, i.createdAt DESC")
    List<InfrastructureIncidentEntity> findLatestByFingerprint(@Param("fingerprint") String fingerprint, Pageable pageable);

    default Optional<InfrastructureIncidentEntity> findLatestByFingerprint(String fingerprint) {
        List<InfrastructureIncidentEntity> list = findLatestByFingerprint(fingerprint, Pageable.ofSize(1));
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    Optional<InfrastructureIncidentEntity> findByFingerprintAndFirstSeenAt(String fingerprint, Instant firstSeenAt);

    Page<InfrastructureIncidentEntity> findByStatusOrderByFirstSeenAtDesc(String status, Pageable pageable);

    Page<InfrastructureIncidentEntity> findBySeverityOrderByFirstSeenAtDesc(String severity, Pageable pageable);

    Page<InfrastructureIncidentEntity> findByStatusAndSeverityOrderByFirstSeenAtDesc(String status, String severity, Pageable pageable);

    Page<InfrastructureIncidentEntity> findAllByOrderByFirstSeenAtDesc(Pageable pageable);
}
