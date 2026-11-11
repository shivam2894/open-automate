package com.openautomate.service.admin;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.alertmanager.AlertmanagerAlert;
import com.openautomate.dto.alertmanager.AlertmanagerWebhookPayload;
import com.openautomate.repository.InfrastructureIncidentJpaRepository;
import com.openautomate.repository.entity.InfrastructureIncidentEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

/**
 * Service processing incoming Alertmanager v4 JSON webhooks and synchronizing
 * platform infrastructure incidents in compliance with Phase 08 §4.2, §4.3, and §4.4.
 * Implements transaction-scoped advisory locking, exact generation matching (fingerprint, startsAt),
 * and strict separation of automated alertmanager_resolved_at from operator resolved_at.
 */
@Service
public class AlertmanagerIncidentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(AlertmanagerIncidentWebhookService.class);

    private static final Set<String> ACTIVE_STATUSES = Set.of("OPEN", "ACKNOWLEDGED", "INVESTIGATING");

    private final InfrastructureIncidentJpaRepository incidentRepository;
    private final String webhookSecret;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AlertmanagerIncidentWebhookService(
            InfrastructureIncidentJpaRepository incidentRepository,
            @Value("${openautomate.alertmanager.webhook-secret:dev_alertmanager_secret_token}") String webhookSecret) {
        this.incidentRepository = incidentRepository;
        this.webhookSecret = webhookSecret;
    }

    /**
     * Authenticates incoming webhook using constant-time comparison against the configured secret.
     */
    public boolean authenticate(String xWebhookToken, String authHeader) {
        String tokenToVerify = null;
        if (xWebhookToken != null && !xWebhookToken.isBlank()) {
            tokenToVerify = xWebhookToken.trim();
        } else if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            tokenToVerify = authHeader.substring(7).trim();
        }

        if (tokenToVerify == null || webhookSecret == null) {
            return false;
        }

        byte[] expectedBytes = webhookSecret.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = tokenToVerify.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expectedBytes, actualBytes);
    }

    /**
     * Processes Alertmanager webhook payload with deterministic ordering invariants (§4.3).
     *
     * @param payload deserialized Alertmanager v4 payload
     * @return count of processed alerts
     */
    @Transactional
    public int processWebhook(AlertmanagerWebhookPayload payload) {
        if (payload == null || payload.getAlerts() == null || payload.getAlerts().isEmpty()) {
            log.debug("Received empty or null Alertmanager webhook payload.");
            return 0;
        }

        int processed = 0;
        for (AlertmanagerAlert alert : payload.getAlerts()) {
            try {
                processSingleAlert(alert);
                processed++;
            } catch (Exception ex) {
                log.error("Failed to process Alertmanager alert fingerprint={}: {}",
                        alert.getFingerprint(), ex.getMessage(), ex);
            }
        }
        return processed;
    }

    private void processSingleAlert(AlertmanagerAlert alert) {
        String fingerprint = resolveFingerprint(alert);
        String status = alert.getStatus() != null ? alert.getStatus().toLowerCase(Locale.ROOT) : "firing";
        Instant startsAt = alert.getStartsAt() != null ? alert.getStartsAt() : Instant.now();
        Instant endsAt = alert.getEndsAt();

        // Step 1: Transaction-Scoped Advisory Lock
        try {
            incidentRepository.acquireFingerprintLock(fingerprint);
        } catch (Exception ex) {
            log.debug("Advisory lock acquisition: {}", ex.getMessage());
        }

        if ("resolved".equals(status)) {
            handleResolvedAlert(alert, fingerprint, startsAt, endsAt);
        } else {
            handleFiringAlert(alert, fingerprint, startsAt);
        }
    }

    private void handleResolvedAlert(AlertmanagerAlert alert, String fingerprint, Instant startsAt, Instant endsAt) {
        // Step 2 & 3: Query Exact Generation
        Optional<InfrastructureIncidentEntity> exactOpt = incidentRepository.findByFingerprintAndFirstSeenAt(fingerprint, startsAt);
        if (exactOpt.isEmpty()) {
            // Case A.2: Exact Generation NOT Found -> Safe Discard
            log.info("Safe discard: ALERTMANAGER_UNMATCHED_RESOLUTION_DISCARDED for fingerprint={} startsAt={}",
                    fingerprint, startsAt);
            return;
        }

        InfrastructureIncidentEntity exact = exactOpt.get();
        String currentStatus = exact.getStatus();
        Instant effectiveEndsAt = (endsAt != null && !endsAt.equals(Instant.EPOCH)) ? endsAt : Instant.now();

        if ("OPEN".equals(currentStatus) || "ACKNOWLEDGED".equals(currentStatus)) {
            exact.setStatus("RESOLVED");
            exact.setAlertmanagerResolvedAt(effectiveEndsAt);
            exact.setUpdatedAt(Instant.now());
            incidentRepository.save(exact);
            log.info("Auto-resolved open/ack incident fingerprint={} startsAt={} (alertmanager_resolved_at={})",
                    fingerprint, startsAt, effectiveEndsAt);
        } else if ("INVESTIGATING".equals(currentStatus)) {
            // Actively triaged by human operator: preserve status INVESTIGATING
            exact.setAlertmanagerResolvedAt(effectiveEndsAt);
            String note = "[Alertmanager Resolution at " + effectiveEndsAt + "]: Underlying metric condition cleared.";
            String currentNotes = exact.getResolutionNotes();
            exact.setResolutionNotes(currentNotes == null || currentNotes.isBlank() ? note : currentNotes + "\n" + note);
            exact.setUpdatedAt(Instant.now());
            incidentRepository.save(exact);
            log.info("Recorded metric resolution for actively triaged incident fingerprint={} (status=INVESTIGATING preserved)",
                    fingerprint);
        } else if ("SUPERSEDED".equals(currentStatus)) {
            // Superseded generation: record metric resolution without altering SUPERSEDED status
            exact.setAlertmanagerResolvedAt(effectiveEndsAt);
            exact.setUpdatedAt(Instant.now());
            incidentRepository.save(exact);
            log.info("Recorded metric resolution for superseded incident fingerprint={} startsAt={} (status=SUPERSEDED preserved)",
                    fingerprint, startsAt);
        } else {
            // Status is RESOLVED or CLOSED -> idempotent duplicate
            log.debug("Incident fingerprint={} is already in terminal state {}; ignoring duplicate resolution.",
                    fingerprint, currentStatus);
        }
    }

    private void handleFiringAlert(AlertmanagerAlert alert, String fingerprint, Instant startsAt) {
        String alertname = alert.getLabels().getOrDefault("alertname", "UnknownAlert");
        String service = alert.getLabels().getOrDefault("service", alert.getLabels().getOrDefault("job", "platform"));
        String severity = mapSeverity(alert.getLabels().get("severity"));
        String title = alert.getAnnotations().getOrDefault("summary", "Infrastructure Alert: " + alertname);
        String description = alert.getAnnotations().getOrDefault("description", title);
        String labelsJson = null;
        try {
            labelsJson = objectMapper.writeValueAsString(alert.getLabels());
        } catch (Exception ignored) {}

        // Step 2: Query Exact Generation
        Optional<InfrastructureIncidentEntity> exactOpt = incidentRepository.findByFingerprintAndFirstSeenAt(fingerprint, startsAt);

        if (exactOpt.isPresent()) {
            InfrastructureIncidentEntity exact = exactOpt.get();
            String currentStatus = exact.getStatus();
            if (ACTIVE_STATUSES.contains(currentStatus)) {
                // Subsequent firing in active generation: advance last_seen_at
                if (exact.getLastSeenAt() == null || startsAt.isAfter(exact.getLastSeenAt())) {
                    exact.setLastSeenAt(startsAt);
                }
                exact.setSeverity(severity);
                exact.setTitle(title);
                exact.setDescription(description);
                if (labelsJson != null) exact.setLabels(labelsJson);
                exact.setUpdatedAt(Instant.now());
                incidentRepository.save(exact);
                log.info("Updated active incident fingerprint={} startsAt={} (triage preserved)", fingerprint, startsAt);
            } else {
                // Delayed duplicate firing for already terminal incident
                log.info("Safe discard: ALERTMANAGER_STALE_FIRING_DISCARDED for terminal incident fingerprint={} startsAt={}",
                        fingerprint, startsAt);
            }
            return;
        }

        // Exact generation not found -> Check latest historical incident
        Optional<InfrastructureIncidentEntity> latestOpt = incidentRepository.findLatestByFingerprint(fingerprint);
        if (latestOpt.isEmpty()) {
            // Brand-new alert family
            InfrastructureIncidentEntity incident = new InfrastructureIncidentEntity(
                    fingerprint, alertname, severity, service, title, description
            );
            incident.setFirstSeenAt(startsAt);
            incident.setLastSeenAt(startsAt);
            if (labelsJson != null) incident.setLabels(labelsJson);
            incident.setCreatedAt(startsAt);
            incident.setUpdatedAt(Instant.now());
            incidentRepository.save(incident);
            log.warn("Created fresh infrastructure incident fingerprint={} startsAt={}", fingerprint, startsAt);
        } else {
            InfrastructureIncidentEntity latest = latestOpt.get();
            if (startsAt.isBefore(latest.getFirstSeenAt())) {
                log.info("Safe discard: ALERTMANAGER_STALE_FIRING_DISCARDED (startsAt {} < latest firstSeenAt {})",
                        startsAt, latest.getFirstSeenAt());
                return;
            }

            // Check if latest generation is currently active (OPEN, ACKNOWLEDGED, INVESTIGATING)
            boolean isLatestActive = ACTIVE_STATUSES.contains(latest.getStatus());
            if (isLatestActive) {
                // F-08-01: Newer generation flared up while previous generation was still active.
                // In accordance with §4.3 Subcase B.2.d and Phase 08 supersession semantics:
                // 1. Instantiate the fresh OPEN incident with its own distinct UUID.
                // 2. Transition prior generation out of the partial unique index:
                //    - status = "SUPERSEDED" (distinct non-active lifecycle status)
                //    - superseded_at = startsAt
                //    - superseded_by_incident_id = newIncident.getId()
                //    - Preserve operator investigation state and notes
                //    - Do NOT populate alertmanager_resolved_at or operator resolved_at!
                // 3. Atomically persist prior generation transition before saving the fresh generation.

                InfrastructureIncidentEntity newIncident = new InfrastructureIncidentEntity(
                        fingerprint, alertname, severity, service, title, description
                );
                newIncident.setFirstSeenAt(startsAt);
                newIncident.setLastSeenAt(startsAt);
                newIncident.setStatus("OPEN");
                if (labelsJson != null) newIncident.setLabels(labelsJson);
                newIncident.setCreatedAt(startsAt);
                newIncident.setUpdatedAt(Instant.now());

                // Step 2a: Transition prior generation out of the partial unique index.
                // Do not link supersededByIncidentId yet to prevent FK violation before new row is inserted.
                latest.setStatus("SUPERSEDED");
                latest.setSupersededAt(startsAt);
                latest.setUpdatedAt(Instant.now());
                String existingNotes = latest.getResolutionNotes();
                String supersessionNote = "[SUPERSEDED]: Superseded by newer alert generation onset at " + startsAt;
                latest.setResolutionNotes(existingNotes == null || existingNotes.isBlank()
                        ? supersessionNote
                        : existingNotes + "\n" + supersessionNote);

                // Flush prior generation update so partial unique index releases active slot
                incidentRepository.saveAndFlush(latest);

                // Step 2b: Persist fresh generation into the freed unique index slot
                incidentRepository.save(newIncident);

                // Step 2c: Atomically link prior generation to fresh generation via FK
                latest.setSupersededByIncidentId(newIncident.getId());
                incidentRepository.saveAndFlush(latest);

                log.warn("Active incident {} superseded by newer generation {} fingerprint={} startsAt={}",
                        latest.getId(), newIncident.getId(), fingerprint, startsAt);
                return;
            }

            // Latest incident is terminal (RESOLVED or CLOSED)
            Instant eventBoundary = latest.getAlertmanagerResolvedAt() != null
                    ? latest.getAlertmanagerResolvedAt()
                    : (latest.getResolvedAt() != null
                            ? latest.getResolvedAt()
                            : (latest.getSupersededAt() != null
                                    ? latest.getSupersededAt()
                                    : latest.getCreatedAt()));

            if (!startsAt.isAfter(eventBoundary)) {
                log.info("Safe discard: ALERTMANAGER_STALE_FIRING_DISCARDED (startsAt {} <= eventBoundary {})",
                        startsAt, eventBoundary);
                return;
            }

            // Fresh recurring generation after complete resolution/closure!
            InfrastructureIncidentEntity incident = new InfrastructureIncidentEntity(
                    fingerprint, alertname, severity, service, title, description
            );
            incident.setFirstSeenAt(startsAt);
            incident.setLastSeenAt(startsAt);
            if (labelsJson != null) incident.setLabels(labelsJson);
            incident.setCreatedAt(startsAt);
            incident.setUpdatedAt(Instant.now());
            incidentRepository.save(incident);
            log.warn("Created fresh recurring generation for fingerprint={} startsAt={}", fingerprint, startsAt);
        }
    }

    private String resolveFingerprint(AlertmanagerAlert alert) {
        if (alert.getFingerprint() != null && !alert.getFingerprint().isBlank()) {
            return alert.getFingerprint();
        }
        String alertname = alert.getLabels().getOrDefault("alertname", "UnknownAlert");
        String service = alert.getLabels().getOrDefault("service", "platform");
        return "fp_" + Integer.toHexString(Objects.hash(alertname, service, alert.getLabels()));
    }

    private String mapSeverity(String inputSeverity) {
        if (inputSeverity == null || inputSeverity.isBlank()) {
            return "WARNING";
        }
        String upper = inputSeverity.toUpperCase(Locale.ROOT).trim();
        return switch (upper) {
            case "CRITICAL", "P1", "P1_CRITICAL", "FATAL" -> "CRITICAL";
            case "WARNING", "P2", "P2_WARNING" -> "WARNING";
            case "INFO", "P3", "P3_INFO" -> "INFO";
            default -> "WARNING";
        };
    }
}
