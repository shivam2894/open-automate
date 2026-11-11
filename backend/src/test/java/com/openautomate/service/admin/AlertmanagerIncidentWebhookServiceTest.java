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
        Instant startsAt = Instant.now();
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "WorkerHeartbeatLost", "severity", "CRITICAL", "service", "grid"),
                Map.of("summary", "Worker worker_1 missed heartbeat"),
                startsAt,
                null,
                "http://prometheus/graph",
                "fp_heartbeat_1"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        when(repository.findByFingerprintAndFirstSeenAt("fp_heartbeat_1", startsAt)).thenReturn(Optional.empty());
        when(repository.findLatestByFingerprint("fp_heartbeat_1")).thenReturn(Optional.empty());

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        verify(repository).acquireFingerprintLock("fp_heartbeat_1");
        ArgumentCaptor<InfrastructureIncidentEntity> captor = ArgumentCaptor.forClass(InfrastructureIncidentEntity.class);
        verify(repository).save(captor.capture());

        InfrastructureIncidentEntity saved = captor.getValue();
        assertThat(saved.getFingerprint()).isEqualTo("fp_heartbeat_1");
        assertThat(saved.getStatus()).isEqualTo("OPEN");
        assertThat(saved.getSeverity()).isEqualTo("CRITICAL");
        assertThat(saved.getSourceService()).isEqualTo("grid");
        assertThat(saved.getFirstSeenAt()).isEqualTo(startsAt);
    }

    @Test
    @DisplayName("Repeated firing on actively investigated incident preserves INVESTIGATING status")
    void testRepeatedFiringPreservesInvestigatingStatus() {
        Instant startsAt = Instant.now().minus(15, ChronoUnit.MINUTES);
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_investigating_1", "HighMemory", "WARNING", "backend", "High Memory", "Memory at 85%"
        );
        existing.setStatus("INVESTIGATING");
        existing.setFirstSeenAt(startsAt);
        existing.setLastSeenAt(startsAt);

        // Exact generation exists for this startsAt
        when(repository.findByFingerprintAndFirstSeenAt("fp_investigating_1", startsAt)).thenReturn(Optional.of(existing));

        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "HighMemory", "severity", "CRITICAL", "service", "backend"),
                Map.of("summary", "Memory escalated to 95%"),
                startsAt,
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
    @DisplayName("Delayed firing alert with startsAt <= eventBoundary is discarded as stale")
    void testDelayedFiringDiscardedAsStale() {
        Instant resolutionTime = Instant.now().minus(5, ChronoUnit.MINUTES);
        Instant firstSeen = Instant.now().minus(30, ChronoUnit.MINUTES);
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_stale_1", "CpuSpike", "WARNING", "backend", "CPU Spike", "Desc"
        );
        existing.setStatus("RESOLVED");
        existing.setFirstSeenAt(firstSeen);
        existing.setAlertmanagerResolvedAt(resolutionTime);

        // Delayed webhook has startsAt 10 minutes ago (before resolution 5 minutes ago)
        Instant delayedStartsAt = resolutionTime.minus(5, ChronoUnit.MINUTES);
        when(repository.findByFingerprintAndFirstSeenAt("fp_stale_1", delayedStartsAt)).thenReturn(Optional.empty());
        when(repository.findLatestByFingerprint("fp_stale_1")).thenReturn(Optional.of(existing));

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
    @DisplayName("New firing alert with startsAt > eventBoundary after resolution creates new generation")
    void testNewFiringAfterResolutionCreatesNewGeneration() {
        Instant resolutionTime = Instant.now().minus(1, ChronoUnit.HOURS);
        Instant oldStartsAt = Instant.now().minus(2, ChronoUnit.HOURS);
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_reopen_1", "DiskFull", "CRITICAL", "storage", "Disk 99%", "Desc"
        );
        existing.setStatus("RESOLVED");
        existing.setFirstSeenAt(oldStartsAt);
        existing.setAlertmanagerResolvedAt(resolutionTime);

        Instant newStartsAt = Instant.now();
        when(repository.findByFingerprintAndFirstSeenAt("fp_reopen_1", newStartsAt)).thenReturn(Optional.empty());
        when(repository.findLatestByFingerprint("fp_reopen_1")).thenReturn(Optional.of(existing));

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

        ArgumentCaptor<InfrastructureIncidentEntity> captor = ArgumentCaptor.forClass(InfrastructureIncidentEntity.class);
        verify(repository).save(captor.capture());
        InfrastructureIncidentEntity saved = captor.getValue();
        assertThat(saved.getStatus()).isEqualTo("OPEN");
        assertThat(saved.getFirstSeenAt()).isEqualTo(newStartsAt);
        assertThat(saved.getAlertmanagerResolvedAt()).isNull();
        assertThat(saved.getResolvedAt()).isNull();
    }

    @Test
    @DisplayName("F-08-01: New firing alert while previous generation is active supersedes prior generation")
    void testNewFiringWhileActiveSupersedesPriorGeneration() {
        Instant oldStartsAt = Instant.now().minus(30, ChronoUnit.MINUTES);
        InfrastructureIncidentEntity activePrior = new InfrastructureIncidentEntity(
                "fp_supersede_1", "DbHighConnections", "CRITICAL", "database", "Conn pool 95%", "Desc"
        );
        activePrior.setStatus("INVESTIGATING");
        activePrior.setFirstSeenAt(oldStartsAt);

        Instant newStartsAt = Instant.now();
        when(repository.findByFingerprintAndFirstSeenAt("fp_supersede_1", newStartsAt)).thenReturn(Optional.empty());
        when(repository.findLatestByFingerprint("fp_supersede_1")).thenReturn(Optional.of(activePrior));

        AlertmanagerAlert alert = new AlertmanagerAlert(
                "firing",
                Map.of("alertname", "DbHighConnections", "severity", "CRITICAL"),
                Map.of("summary", "New Connection Exhaustion Surge"),
                newStartsAt,
                null,
                "http://prometheus/graph",
                "fp_supersede_1"
        );
        AlertmanagerWebhookPayload payload = new AlertmanagerWebhookPayload();
        payload.setAlerts(List.of(alert));

        int processed = service.processWebhook(payload);
        assertThat(processed).isEqualTo(1);

        // Prior generation transitioned out of active partial unique index to SUPERSEDED with supersession metadata
        verify(repository, atLeastOnce()).saveAndFlush(activePrior);
        assertThat(activePrior.getStatus()).isEqualTo("SUPERSEDED");
        assertThat(activePrior.getSupersededAt()).isEqualTo(newStartsAt);
        assertThat(activePrior.getSupersededByIncidentId()).isNotNull();
        assertThat(activePrior.getResolutionNotes()).contains("[SUPERSEDED]");
        assertThat(activePrior.getAlertmanagerResolvedAt()).isNull();
        assertThat(activePrior.getResolvedAt()).isNull();

        // Fresh generation saved with OPEN status
        ArgumentCaptor<InfrastructureIncidentEntity> captor = ArgumentCaptor.forClass(InfrastructureIncidentEntity.class);
        verify(repository).save(captor.capture());
        InfrastructureIncidentEntity fresh = captor.getValue();
        assertThat(fresh.getStatus()).isEqualTo("OPEN");
        assertThat(fresh.getFirstSeenAt()).isEqualTo(newStartsAt);
        assertThat(activePrior.getSupersededByIncidentId()).isEqualTo(fresh.getId());
    }

    @Test
    @DisplayName("Case 3: Alertmanager resolution during active investigation preserves INVESTIGATING status")
    void testResolutionDuringInvestigationPreservesStatus() {
        Instant startsAt = Instant.now().minus(10, ChronoUnit.MINUTES);
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_active_triage", "NetworkPartition", "CRITICAL", "infra", "Partition", "Desc"
        );
        existing.setStatus("INVESTIGATING");
        existing.setFirstSeenAt(startsAt);

        when(repository.findByFingerprintAndFirstSeenAt("fp_active_triage", startsAt)).thenReturn(Optional.of(existing));

        Instant endsAt = Instant.now();
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "resolved",
                Map.of("alertname", "NetworkPartition"),
                Map.of("summary", "Partition resolved"),
                startsAt,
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
        assertThat(existing.getAlertmanagerResolvedAt()).isEqualTo(endsAt);
        assertThat(existing.getResolvedAt()).isNull(); // reserved for operator
        assertThat(existing.getResolutionNotes()).contains("[Alertmanager Resolution at");
    }

    @Test
    @DisplayName("Resolution arriving for OPEN incident transitions status to RESOLVED and sets alertmanager_resolved_at")
    void testResolutionForOpenIncidentResolvesIt() {
        Instant startsAt = Instant.now().minus(5, ChronoUnit.MINUTES);
        InfrastructureIncidentEntity existing = new InfrastructureIncidentEntity(
                "fp_open_1", "HighLatency", "WARNING", "backend", "High Latency", "Desc"
        );
        existing.setStatus("OPEN");
        existing.setFirstSeenAt(startsAt);

        when(repository.findByFingerprintAndFirstSeenAt("fp_open_1", startsAt)).thenReturn(Optional.of(existing));

        Instant endsAt = Instant.now();
        AlertmanagerAlert alert = new AlertmanagerAlert(
                "resolved",
                Map.of("alertname", "HighLatency"),
                Map.of("summary", "Latency normalized"),
                startsAt,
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
        assertThat(existing.getAlertmanagerResolvedAt()).isEqualTo(endsAt);
        assertThat(existing.getResolvedAt()).isNull(); // reserved for human operator
    }

    @Test
    @DisplayName("Resolved notification arriving without exact matching generation safely discarded")
    void testResolvedWithoutExactGenerationCreatesNothing() {
        Instant startsAt = Instant.now().minus(20, ChronoUnit.MINUTES);
        when(repository.findByFingerprintAndFirstSeenAt("fp_nonexistent", startsAt)).thenReturn(Optional.empty());

        AlertmanagerAlert alert = new AlertmanagerAlert(
                "resolved",
                Map.of("alertname", "OldAlert"),
                Map.of("summary", "Old summary"),
                startsAt,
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
