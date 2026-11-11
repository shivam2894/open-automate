package com.openautomate.service.websocket;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.repository.UserPlatformRoleJpaRepository;
import com.openautomate.service.auth.SecurityAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AuthoritativeStompSessionRevalidationTaskTest {

    private UserPlatformRoleJpaRepository roleRepository;
    private SecurityAuditService auditService;
    private AuthoritativeStompSessionRevalidationTask task;

    @BeforeEach
    void setUp() {
        roleRepository = mock(UserPlatformRoleJpaRepository.class);
        auditService = mock(SecurityAuditService.class);
        task = new AuthoritativeStompSessionRevalidationTask(roleRepository, auditService);
    }

    @Test
    @DisplayName("Active session with ROLE_DEV_ADMIN is preserved during periodic revalidation")
    void testActiveSessionPreservedWhenRoleActive() throws IOException {
        String sessionId = "sess-01";
        UUID userId = UUID.randomUUID();
        WebSocketSession wsSession = mock(WebSocketSession.class);
        when(wsSession.isOpen()).thenReturn(true);

        task.registerSession(sessionId, userId, "dev_admin_user", wsSession);
        when(roleRepository.existsByUserIdAndRole(userId, PlatformRole.ROLE_DEV_ADMIN)).thenReturn(true);

        task.revalidateSessions();

        assertThat(task.hasActiveSession(sessionId)).isTrue();
        verify(wsSession, never()).close(any(CloseStatus.class));
        verify(auditService, never()).recordAuditEvent(anyString(), any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("F-08-09: Session losing ROLE_DEV_ADMIN is terminated with CloseStatus.POLICY_VIOLATION and audit logged")
    void testSessionTerminatedWhenRoleRevoked() throws IOException {
        String sessionId = "sess-revoked";
        UUID userId = UUID.randomUUID();
        WebSocketSession wsSession = mock(WebSocketSession.class);
        when(wsSession.isOpen()).thenReturn(true);

        task.registerSession(sessionId, userId, "revoked_admin", wsSession);
        when(roleRepository.existsByUserIdAndRole(userId, PlatformRole.ROLE_DEV_ADMIN)).thenReturn(false);

        task.revalidateSessions();

        // Active session removed from tracking
        assertThat(task.hasActiveSession(sessionId)).isFalse();

        // Physical connection severed with POLICY_VIOLATION
        ArgumentCaptor<CloseStatus> statusCaptor = ArgumentCaptor.forClass(CloseStatus.class);
        verify(wsSession).close(statusCaptor.capture());
        assertThat(statusCaptor.getValue().getCode()).isEqualTo(CloseStatus.POLICY_VIOLATION.getCode());
        assertThat(statusCaptor.getValue().getReason()).contains("ROLE_DEV_ADMIN revoked");

        // Audit event recorded
        verify(auditService).recordAuditEvent(
                eq("DEV_ADMIN_SESSION_TERMINATED_ROLE_REVOCATION"),
                eq(userId),
                eq("system:stomp-revalidation"),
                isNull(),
                eq("stomp-revalidation-task"),
                any()
        );
    }

    @Test
    @DisplayName("Normal disconnect unregisters session cleanly without error")
    void testUnregisterSessionCleanly() throws IOException {
        String sessionId = "sess-normal";
        UUID userId = UUID.randomUUID();
        WebSocketSession wsSession = mock(WebSocketSession.class);

        task.registerSession(sessionId, userId, "user", wsSession);
        assertThat(task.hasActiveSession(sessionId)).isTrue();

        task.unregisterSession(sessionId);
        assertThat(task.hasActiveSession(sessionId)).isFalse();
        verify(wsSession, never()).close(any(CloseStatus.class));
    }

    @Test
    @DisplayName("Database outage within 15s tolerance does not terminate sessions")
    void testDatabaseOutageWithinTolerancePreservesSessions() throws IOException {
        String sessionId = "sess-db-outage";
        UUID userId = UUID.randomUUID();
        WebSocketSession wsSession = mock(WebSocketSession.class);
        when(wsSession.isOpen()).thenReturn(true);

        task.registerSession(sessionId, userId, "admin", wsSession);
        when(roleRepository.existsByUserIdAndRole(any(), any())).thenThrow(new RuntimeException("DB Connection refused"));

        task.revalidateSessions();

        // Retained within outage tolerance
        assertThat(task.hasActiveSession(sessionId)).isTrue();
        verify(wsSession, never()).close(any(CloseStatus.class));
    }
}

