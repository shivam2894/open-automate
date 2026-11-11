package com.openautomate.service.auth;

import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * PostgreSQL-backed Integration Test for Correction D (Audit Actor and Client-IP Attribution).
 * Verifies that:
 * 1. HTTP-originated user events preserve the real remote client IP address.
 * 2. Internal service, worker, scheduled, and reconciliation actors record NULL client_ip without fabricating 127.0.0.1.
 * 3. Non-HTTP actions executed without client IP are classified under system identity conventions.
 * 4. The security_audit_events append-only immutability trigger prevent_audit_tampering remains strictly enforced.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.redis.enabled=false",
        "openautomate.base-dir=target/test-logs",
        "openautomate.logging.dir=target/test-logs",
        "openautomate.security.dlq.encryption-key=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
public class SecurityAuditAttributionIntegrationTest {

    @Autowired
    private SecurityAuditService auditService;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    @AfterEach
    public void cleanupRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("HTTP user event preserves real remote client IP from RequestContextHolder")
    public void testHttpUserEventPreservesRemoteIp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.42");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        String testEventType = "USER_HTTP_ACTION_" + UUID.randomUUID();
        auditService.recordAuditEvent(testEventType, null, "operator@openautomate.local", null, "Mozilla/5.0", Map.of("key", "val"));

        List<SecurityAuditEventEntity> events = auditRepository.findByEventTypeOrderByCreatedAtDesc(testEventType);
        assertThat(events).isNotEmpty();
        SecurityAuditEventEntity saved = events.get(0);
        assertThat(saved.getIpAddress()).isEqualTo("198.51.100.42");
        assertThat(saved.getUserEmail()).isEqualTo("operator@openautomate.local");
    }

    @Test
    @DisplayName("Explicit client IP parameter is preserved for HTTP-originated actions")
    public void testExplicitClientIpIsPreserved() {
        String testEventType = "USER_EXPLICIT_IP_" + UUID.randomUUID();
        auditService.recordAuditEvent(testEventType, null, "admin@openautomate.local", "203.0.113.88", "CustomClient/1.0", Map.of());

        List<SecurityAuditEventEntity> events = auditRepository.findByEventTypeOrderByCreatedAtDesc(testEventType);
        assertThat(events).isNotEmpty();
        SecurityAuditEventEntity saved = events.get(0);
        assertThat(saved.getIpAddress()).isEqualTo("203.0.113.88");
        assertThat(saved.getUserEmail()).isEqualTo("admin@openautomate.local");
    }

    @Test
    @DisplayName("Internal system:reconciliation actor records NULL client_ip without fabricating loopback 127.0.0.1")
    public void testSystemReconciliationActorRecordsNullIp() {
        String testEventType = "SYSTEM_RECON_ACTION_" + UUID.randomUUID();
        auditService.recordAuditEvent(testEventType, null, "system:reconciliation", null, "reconciliation-sweeper", Map.of("orphanCount", 2));

        List<SecurityAuditEventEntity> events = auditRepository.findByEventTypeOrderByCreatedAtDesc(testEventType);
        assertThat(events).isNotEmpty();
        SecurityAuditEventEntity saved = events.get(0);
        assertThat(saved.getUserEmail()).isEqualTo("system:reconciliation");
        assertThat(saved.getIpAddress()).isNull();
    }

    @Test
    @DisplayName("Internal worker:<id> actor records NULL client_ip without fabricating loopback 127.0.0.1")
    public void testWorkerActorRecordsNullIp() {
        String testEventType = "WORKER_GRID_ACTION_" + UUID.randomUUID();
        auditService.recordAuditEvent(testEventType, null, "worker:wrk-edge-001", null, "worker-agent", Map.of("status", "ACTIVE"));

        List<SecurityAuditEventEntity> events = auditRepository.findByEventTypeOrderByCreatedAtDesc(testEventType);
        assertThat(events).isNotEmpty();
        SecurityAuditEventEntity saved = events.get(0);
        assertThat(saved.getUserEmail()).isEqualTo("worker:wrk-edge-001");
        assertThat(saved.getIpAddress()).isNull();
    }

    @Test
    @DisplayName("Internal service:<name> actor records NULL client_ip without fabricating loopback 127.0.0.1")
    public void testServiceActorRecordsNullIp() {
        String testEventType = "SERVICE_GRID_ACTION_" + UUID.randomUUID();
        auditService.recordAuditEvent(testEventType, null, "service:grid-dispatcher", null, "grid-service", Map.of("dispatched", true));

        List<SecurityAuditEventEntity> events = auditRepository.findByEventTypeOrderByCreatedAtDesc(testEventType);
        assertThat(events).isNotEmpty();
        SecurityAuditEventEntity saved = events.get(0);
        assertThat(saved.getUserEmail()).isEqualTo("service:grid-dispatcher");
        assertThat(saved.getIpAddress()).isNull();
    }

    @Test
    @DisplayName("Non-HTTP context without client IP classifies actor under system:async prefix and records NULL client_ip")
    public void testNonHttpContextClassifiesActor() {
        String testEventType = "ASYNC_BACKGROUND_ACTION_" + UUID.randomUUID();
        auditService.recordAuditEvent(testEventType, null, "cron-runner@openautomate.local", null, null, Map.of("job", "cleanup"));

        List<SecurityAuditEventEntity> events = auditRepository.findByEventTypeOrderByCreatedAtDesc(testEventType);
        assertThat(events).isNotEmpty();
        SecurityAuditEventEntity saved = events.get(0);
        assertThat(saved.getUserEmail()).isEqualTo("system:async:cron-runner@openautomate.local");
        assertThat(saved.getIpAddress()).isNull();
    }

    @Test
    @DisplayName("Database check constraint ck_security_audit_client_ip permits internal prefixes with NULL client_ip")
    public void testCheckConstraintAllowsInternalPrefixesDirectlyInPostgres() {
        UUID systemId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO security_audit_events (id, event_type, actor_username, client_ip, description) VALUES (?, ?, ?, ?, ?)",
                systemId, "DIRECT_SYSTEM_TEST", "system:scheduler", null, "Direct insert test for system actor"
        );

        UUID workerId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO security_audit_events (id, event_type, actor_username, client_ip, description) VALUES (?, ?, ?, ?, ?)",
                workerId, "DIRECT_WORKER_TEST", "worker:wrk-node-5", null, "Direct insert test for worker actor"
        );

        UUID serviceId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO security_audit_events (id, event_type, actor_username, client_ip, description) VALUES (?, ?, ?, ?, ?)",
                serviceId, "DIRECT_SERVICE_TEST", "service:execution-sweeper", null, "Direct insert test for service actor"
        );

        // A non-internal actor with NULL client_ip must fail the check constraint
        UUID invalidId = UUID.randomUUID();
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO security_audit_events (id, event_type, actor_username, client_ip, description) VALUES (?, ?, ?, ?, ?)",
                invalidId, "DIRECT_INVALID_TEST", "unprefixed-user@example.com", null, "Direct insert test without client IP"
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("Append-only immutability trigger prevent_audit_tampering prohibits UPDATE and DELETE")
    public void testAppendOnlyTriggerProhibitsUpdateAndDelete() {
        UUID auditId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO security_audit_events (id, event_type, actor_username, client_ip, description) VALUES (?, ?, ?, ?, ?)",
                auditId, "IMMUTABILITY_TEST", "system:immutability", null, "Baseline event for immutability check"
        );

        // UPDATE must be rejected by trigger
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE security_audit_events SET description = 'tampered description' WHERE id = ?",
                auditId
        )).isInstanceOf(DataIntegrityViolationException.class)
          .hasMessageContaining("security_audit_events table is append-only");

        // DELETE must be rejected by trigger
        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM security_audit_events WHERE id = ?",
                auditId
        )).isInstanceOf(DataIntegrityViolationException.class)
          .hasMessageContaining("security_audit_events table is append-only");
    }
}
