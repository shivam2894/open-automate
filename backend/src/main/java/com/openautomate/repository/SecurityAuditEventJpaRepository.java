package com.openautomate.repository;

import com.openautomate.repository.entity.SecurityAuditEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SecurityAuditEventJpaRepository extends JpaRepository<SecurityAuditEventEntity, UUID>, JpaSpecificationExecutor<SecurityAuditEventEntity> {

    List<SecurityAuditEventEntity> findByUserId(UUID userId);

    List<SecurityAuditEventEntity> findByProjectId(String projectId);

    List<SecurityAuditEventEntity> findByEventType(String eventType);

    List<SecurityAuditEventEntity> findByEventTypeOrderByCreatedAtDesc(String eventType);
}
