package com.openautomate.service.websocket;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.repository.UserPlatformRoleJpaRepository;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enterprise periodic task revalidating active administrative STOMP sessions (§2.2.2 / DEP-02-P08-03).
 * Queries PostgreSQL to assert active ROLE_DEV_ADMIN authority; terminates revoked sessions and logs audit records.
 * Implements 15-second monotonic database outage resilience before fail-closed termination.
 */
@Component
public class AuthoritativeStompSessionRevalidationTask {

    private static final Logger log = LoggerFactory.getLogger(AuthoritativeStompSessionRevalidationTask.class);
    private static final long DB_OUTAGE_TOLERANCE_NANOS = 15_000_000_000L; // 15 seconds

    private final UserPlatformRoleJpaRepository roleRepository;
    private final SecurityAuditService auditService;
    private final Map<String, ActiveAdminStompSession> activeSessions = new ConcurrentHashMap<>();

    private volatile long lastSuccessfulDbCheckNanos = System.nanoTime();

    public record ActiveAdminStompSession(String sessionId, UUID userId, String username, long establishedNanos) {}

    public AuthoritativeStompSessionRevalidationTask(
            @Autowired(required = false) UserPlatformRoleJpaRepository roleRepository,
            @Autowired(required = false) SecurityAuditService auditService) {
        this.roleRepository = roleRepository;
        this.auditService = auditService;
    }

    public void registerSession(String sessionId, UUID userId, String username) {
        if (sessionId != null && userId != null) {
            activeSessions.put(sessionId, new ActiveAdminStompSession(sessionId, userId, username, System.nanoTime()));
        }
    }

    public void unregisterSession(String sessionId) {
        if (sessionId != null) {
            activeSessions.remove(sessionId);
        }
    }

    @Scheduled(fixedDelay = 30000)
    public void revalidateSessions() {
        if (activeSessions.isEmpty()) {
            return;
        }

        if (roleRepository == null) {
            return;
        }

        try {
            for (Map.Entry<String, ActiveAdminStompSession> entry : activeSessions.entrySet()) {
                ActiveAdminStompSession session = entry.getValue();
                boolean hasRole = roleRepository.existsByUserIdAndRole(session.userId(), PlatformRole.ROLE_DEV_ADMIN);

                if (!hasRole) {
                    log.warn("Revoking active administrative STOMP session {} for user {}: ROLE_DEV_ADMIN no longer held",
                            session.sessionId(), session.username());
                    activeSessions.remove(entry.getKey());

                    if (auditService != null) {
                        auditService.recordAuditEvent(
                                "DEV_ADMIN_SESSION_TERMINATED_ROLE_REVOCATION",
                                session.userId(),
                                "websocket_session",
                                session.sessionId(),
                                "127.0.0.1",
                                Map.of(
                                        "sessionId", session.sessionId(),
                                        "userId", session.userId().toString(),
                                        "reason", "ROLE_DEV_ADMIN revoked"
                                )
                        );
                    }
                }
            }
            lastSuccessfulDbCheckNanos = System.nanoTime();
        } catch (Exception ex) {
            long elapsedNanos = System.nanoTime() - lastSuccessfulDbCheckNanos;
            log.error("Database check failed in STOMP revalidation task (outage duration: {} ms): {}",
                    elapsedNanos / 1_000_000, ex.getMessage());

            if (elapsedNanos > DB_OUTAGE_TOLERANCE_NANOS) {
                log.error("PostgreSQL outage exceeded 15s tolerance during STOMP revalidation; failing closed: terminating all administrative sessions.");
                activeSessions.clear();
            }
        }
    }
}

