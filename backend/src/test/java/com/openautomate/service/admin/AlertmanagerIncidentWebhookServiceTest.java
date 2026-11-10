package com.openautomate.service.admin;

import com.openautomate.dto.alertmanager.AlertmanagerAlert;
import com.openautomate.dto.alertmanager.AlertmanagerWebhookPayload;
import com.openautomate.repository.InfrastructureIncidentJpaRepository;
import com.openautomate.repository.entity.InfrastructureIncidentEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class AlertmanagerIncidentWebhookServiceTest {

    private InfrastructureIncidentJpaRepository repository;
    private AlertmanagerIncidentWebhookService service;
    private static final String SECRET = "test_webhook_secret_12345";

    @BeforeEach
    void setUp() {
        repository = mock(InfrastructureIncidentJpaRepository.class);
        service = new AlertmanagerIncidentWebhookService(repository, SECRET);
    }

    @Test
    @DisplayName("Verify authentication with X-OpenAutomate-Webhook-Token header")
    void testAuthenticateWithXToken() {
        assertThat(service.authenticate("test_webhook_secret_12345", null)).isTrue();
        assertThat(service.authenticate("wrong_secret", null)).isFalse();
        assertThat(service.authenticate(null, null)).isFalse();
    }

    @Test
    @DisplayName("Verify authentication with Authorization Bearer header")
    void testAuthenticateWithBearer() {
        assertThat(service.authenticate(null, "Bearer test_webhook_secret_12345")).isTrue();
        assertThat(service.authenticate(null, "Bearer wrong_secret")).isFalse();
        assertThat(service.authenticate(null, "Basic something")).isFalse();
    }

    @Test
    @DisplayName("Fresh firing alert creates new OPEN incident")
    void testFreshFiringAlertCreatesIncident() {
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "WorkerHeartbeatLost", "severity", "CRITICAL", "service", "grid"),
                Map.of("summary", "Worker worker_1 missed heartbeat"),
                Instant.now(),
                null,
                "http://prometheus/graph",
                "fp_heartbeat_1"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        when(repository.findByFingerprint("fp_heartbeat_1")).thenReturn(Optional.empty());

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        ArgumentCaptor<InfrastructureIncidentEntity> captor = ArgumentCaptor.forClass(InfrastructureIncidentEntity.class);
        verify(repository).save(captor.capture());

        InfrastructureIncidentEntity saved = captor.getValue();
        assertThat(saved.getFingerprint()).isEqualTo("fp_heartbeat_1");
        assertThat(saved.getStatus()).isEqualTo("OPEN");
        assertThat(saved.getSeverity()).isEqualTo("CRITICAL");
        assertThat(saved.getSourceService()).isEqualTo("grid");
    }

    @Test
    @DisplayName("Repeated firing on actively investigated incident preserves INVESTIGATING status")
    void testRepeatedFiringPreservesInvestigatingStatus() {
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_investigating_1", "HighMemory", "WARNING", "backend", "High Memory", "Memory at 85%"
        );
        existing.setStatus("INVESTIGATING");

        when(repository.findByFingerprint("fp_investigating_1")).thenReturn(Optional.of(existing));

        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "HighMemory", "severity", "CRITICAL", "service", "backend"),
                Map.of("summary", "Memory escalated to 95%"),
                Instant.now(),
                null,
                "http://prometheus/graph",
                "fp_investigating_1"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        verify(repository).save(existing);
        assertThat(existing.getStatus()).isEqualTo("INVESTIGATING"); // preserved
        assertThat(existing.getSeverity()).isEqualTo("CRITICAL");    // updated
        assertThat(existing.getTitle()).contains("Memory escalated to 95%");
    }

    @Test
    @DisplayName("Case 1: Delayed firing alert with startsAt <= resolvedAt is discarded as stale")
    void testDelayedFiringDiscardedAsStale() {
        Instant resolutionTime = Instant.now().minus(5, ChronoUnit.MINUTES);
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_stale_1", "CpuSpike", "WARNING", "backend", "CPU Spike", "Desc"
        );
        existing.setStatus("RESOLVED");
        existing.setResolvedAt(resolutionTime);

        when(repository.findByFingerprint("fp_stale_1")).thenReturn(Optional.of(existing));

        // Delayed webhook has startsAt 10 minutes ago (before resolution 5 minutes ago)
        Instant delayedStartsAt = resolutionTime.minus(5, ChronoUnit.MINUTES);
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "CpuSpike", "severity", "WARNING"),
                Map.of("summary", "Stale firing"),
                delayedStartsAt,
                null,
                "http://prometheus/graph",
                "fp_stale_1"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        // Discarded: no update saved
        verify(repository, never()).save(any());
        assertThat(existing.getStatus()).isEqualTo("RESOLVED");
    }

    @Test
    @DisplayName("Case 2: New firing alert with startsAt > resolvedAt reopens incident")
    void testNewFiringReopensIncident() {
        Instant resolutionTime = Instant.now().minus(1, ChronoUnit.HOURS);
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_reopen_1", "DiskFull", "CRITICAL", "storage", "Disk 99%", "Desc"
        );
        existing.setStatus("RESOLVED");
        existing.setResolvedAt(resolutionTime);

        when(repository.findByFingerprint("fp_reopen_1")).thenReturn(Optional.of(existing));

        Instant newStartsAt = Instant.now();
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "DiskFull", "severity", "CRITICAL"),
                Map.of("summary", "New Disk Full Flare-up"),
                newStartsAt,
                null,
                "http://prometheus/graph",
                "fp_reopen_1"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        verify(repository).save(existing);
        assertThat(existing.getStatus()).isEqualTo("OPEN");
        assertThat(existing.getResolvedAt()).isNull();
    }

    @Test
    @DisplayName("Case 3: Alertmanager resolution during active investigation preserves INVESTIGATING status")
    void testResolutionDuringInvestigationPreservesStatus() {
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_active_triage", "NetworkPartition", "CRITICAL", "infra", "Partition", "Desc"
        );
        existing.setStatus("INVESTIGATING");

        when(repository.findByFingerprint("fp_active_triage")).thenReturn(Optional.of(existing));

        Instant endsAt = Instant.now();
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "resolved",
                Map.of("alertname", "NetworkPartition"),
                Map.of("summary", "Partition resolved"),
                Instant.now().minus(10, ChronoUnit.MINUTES),
                endsAt,
                "http://prometheus/graph",
                "fp_active_triage"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        verify(repository).save(existing);
        assertThat(existing.getStatus()).isEqualTo("INVESTIGATING"); // operator status untouched
        assertThat(existing.getResolutionNotes()).contains("[Alertmanager Resolution at");
    }

    @Test
    @DisplayName("Resolution arriving for OPEN incident transitions status to RESOLVED")
    void testResolutionForOpenIncidentResolvesIt() {
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_open_1", "HighLatency", "WARNING", "backend", "High Latency", "Desc"
        );
        existing.setStatus("OPEN");

        when(repository.findByFingerprint("fp_open_1")).thenReturn(Optional.of(existing));

        Instant endsAt = Instant.now();
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "resolved",
                Map.of("alertname", "HighLatency"),
                Map.of("summary", "Latency normalized"),
                Instant.now().minus(5, ChronoUnit.MINUTES),
                endsAt,
                "http://prometheus/graph",
                "fp_open_1"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        verify(repository).save(existing);
        assertThat(existing.getStatus()).isEqualTo("RESOLVED");
        assertThat(existing.getResolvedAt()).isEqualTo(endsAt);
        assertThat(existing.getResolutionNotes()).contains("Auto-resolved by Alertmanager");
    }

    @Test
    @DisplayName("Resolved notification arriving without active incident creates no spurious incident")
    void testResolvedWithoutActiveIncidentCreatesNothing() {
        when(repository.findByFingerprint("fp_nonexistent")).thenReturn(Optional.empty());

        AlertmanagerAlert alert = new AlertmanagerAlert(
                "resolved",
                Map.of("alertname", "OldAlert"),
                Map.of("summary", "Old summary"),
                Instant.now().minus(20, ChronoUnit.MINUTES),
                Instant.now(),
                "http://prometheus/graph",
                "fp_nonexistent"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        verify(repository, never()).save(any());
    }
}

