package com.openautomate.service.auth;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import com.openautomate.repository.entity.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Service managing security audit logging and account lockout failure tracking.
 * Operations run with Propagation.REQUIRES_NEW so security audit events and
 * lockout
 * state are committed even when the calling transaction rolls back due to an
 * authentication failure.
 */
@Service
public class SecurityAuditService {

    private static final Logger log = LoggerFactory.getLogger(SecurityAuditService.class);
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCKOUT_DURATION = Duration.ofMinutes(15);

    private final SecurityAuditEventJpaRepository auditRepository;
    private final UserJpaRepository userRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SecurityAuditService(SecurityAuditEventJpaRepository auditRepository,
            UserJpaRepository userRepository) {
        this.auditRepository = auditRepository;
        this.userRepository = userRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordLoginFailure(UUID userId, String email, String ip, String userAgent, String reason) {
        if (userId != null) {
            userRepository.findById(userId).ifPresent(user -> {
                int failed = user.getFailedLoginAttempts() + 1;
                user.setFailedLoginAttempts(failed);
                if (failed >= MAX_FAILED_ATTEMPTS) {
                    user.setLockedUntil(Instant.now().plus(LOCKOUT_DURATION));
                    log.warn("Account '{}' locked until {} after {} consecutive failed login attempts",
                            email, user.getLockedUntil(), failed);
                }
                user.setUpdatedAt(Instant.now());
                userRepository.saveAndFlush(user);
            });
        }
        recordAuditEvent("LOGIN_FAILURE", userId, email, ip, userAgent, Map.of("reason", reason));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordAuditEvent(String eventType, UUID userId, String email, String ip, String userAgent,
            Map<String, Object> details) {
        try {
            String effectiveIp = resolveEffectiveClientIp(ip);
            String effectiveActor = resolveEffectiveActor(email, effectiveIp);
            String effectiveUa = resolveEffectiveUserAgent(userAgent);
            String detailsJson = objectMapper.writeValueAsString(details != null ? details : Map.of());
            SecurityAuditEventEntity entity = new SecurityAuditEventEntity(
                    eventType, userId, effectiveActor, effectiveIp, effectiveUa, null, detailsJson);
            auditRepository.saveAndFlush(entity);
        } catch (Exception ex) {
            log.error("Failed to record security audit event for type '{}': {}", eventType, ex.getMessage());
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordProjectAuditEvent(String eventType, UUID userId, String email, String projectId,
            Map<String, Object> details) {
        try {
            String effectiveIp = resolveEffectiveClientIp(null);
            String effectiveActor = resolveEffectiveActor(email, effectiveIp);
            String effectiveUa = resolveEffectiveUserAgent(null);
            String detailsJson = objectMapper.writeValueAsString(details != null ? details : Map.of());
            SecurityAuditEventEntity entity = new SecurityAuditEventEntity(
                    eventType, userId, effectiveActor, effectiveIp, effectiveUa, projectId, detailsJson);
            auditRepository.saveAndFlush(entity);
        } catch (Exception ex) {
            log.error("Failed to record security audit event for type '{}': {}", eventType, ex.getMessage());
        }
    }

    /**
     * Records a project security audit event participating in the caller's active
     * transaction (Propagation.REQUIRED).
     * If the enclosing transaction rolls back, this audit record rolls back with
     * it, guaranteeing zero phantom
     * success audit records for aborted or rolled back business operations.
     */
    @Transactional(propagation = Propagation.REQUIRED)
    public void recordProjectAuditEventTransactional(String eventType, UUID userId, String email, String projectId,
            Map<String, Object> details) {
        try {
            String effectiveIp = resolveEffectiveClientIp(null);
            String effectiveActor = resolveEffectiveActor(email, effectiveIp);
            String effectiveUa = resolveEffectiveUserAgent(null);
            String detailsJson = objectMapper.writeValueAsString(details != null ? details : Map.of());
            SecurityAuditEventEntity entity = new SecurityAuditEventEntity(
                    eventType, userId, effectiveActor, effectiveIp, effectiveUa, projectId, detailsJson);
            auditRepository.save(entity);
        } catch (Exception ex) {
            log.error("Failed to record transactional security audit event for type '{}': {}", eventType,
                    ex.getMessage());
            throw new IllegalStateException("Failed to persist security audit event", ex);
        }
    }

    public static boolean isInternalActor(String actor) {
        if (actor == null || actor.isBlank()) {
            return false;
        }
        return actor.startsWith("system:") || actor.startsWith("service:") || actor.startsWith("worker:");
    }

    private String resolveEffectiveActor(String actor, String clientIp) {
        if (actor == null || actor.isBlank()) {
            return "system:anonymous";
        }
        if (actor.equals("system")) {
            return "system:internal";
        }
        if (isInternalActor(actor)) {
            return actor;
        }
        // If it's a non-internal actor and no client IP exists (i.e. executed by internal scheduler/task outside HTTP)
        if (clientIp == null) {
            return "system:async:" + actor;
        }
        return actor;
    }

    private String resolveEffectiveClientIp(String ip) {
        if (ip != null && !ip.isBlank()) {
            return ip;
        }
        try {
            org.springframework.web.context.request.RequestAttributes attrs =
                    org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            if (attrs instanceof org.springframework.web.context.request.ServletRequestAttributes servletAttrs) {
                String remoteAddr = servletAttrs.getRequest().getRemoteAddr();
                if (remoteAddr != null && !remoteAddr.isBlank()) {
                    return remoteAddr;
                }
            }
        } catch (Exception ignored) {
        }
        // Never fabricate loopback 127.0.0.1 for non-HTTP, background, or internal operations
        return null;
    }

    private String resolveEffectiveUserAgent(String userAgent) {
        if (userAgent != null && !userAgent.isBlank()) {
            return userAgent;
        }
        try {
            org.springframework.web.context.request.RequestAttributes attrs =
                    org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            if (attrs instanceof org.springframework.web.context.request.ServletRequestAttributes servletAttrs) {
                return servletAttrs.getRequest().getHeader("User-Agent");
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
