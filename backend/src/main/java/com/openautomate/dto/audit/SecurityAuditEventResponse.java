package com.openautomate.dto.audit;

import com.openautomate.repository.entity.SecurityAuditEventEntity;

import java.time.Instant;
import java.util.UUID;

public record SecurityAuditEventResponse(
        UUID id,
        String eventType,
        UUID userId,
        String userEmail,
        String ipAddress,
        String userAgent,
        String projectId,
        UUID serviceAccountId,
        String details,
        Instant createdAt
) {
    public static SecurityAuditEventResponse fromEntity(SecurityAuditEventEntity entity) {
        return new SecurityAuditEventResponse(
                entity.getId(),
                entity.getEventType(),
                entity.getUserId(),
                entity.getUserEmail(),
                entity.getIpAddress(),
                entity.getUserAgent(),
                entity.getProjectId(),
                entity.getServiceAccountId(),
                entity.getDetails(),
                entity.getCreatedAt()
        );
    }
}
