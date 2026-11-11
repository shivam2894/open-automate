package com.openautomate.controller;

import com.openautomate.repository.InfrastructureIncidentJpaRepository;
import com.openautomate.repository.entity.InfrastructureIncidentEntity;
import com.openautomate.security.SecurityUser;
import com.openautomate.service.auth.SecurityAuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Authoritative Administrative REST Controller for Incident Management (§8.1 Endpoints 11, 12, 14, 15, 16, 17).
 * Strictly requires ROLE_DEV_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/admin/incidents")
@PreAuthorize("hasAuthority('ROLE_DEV_ADMIN')")
public class AdminIncidentController {

    private static final Logger log = LoggerFactory.getLogger(AdminIncidentController.class);

    private final InfrastructureIncidentJpaRepository incidentRepository;
    private final SecurityAuditService auditService;

    public AdminIncidentController(
            InfrastructureIncidentJpaRepository incidentRepository,
            @Autowired(required = false) SecurityAuditService auditService) {
        this.incidentRepository = incidentRepository;
        this.auditService = auditService;
    }

    /**
     * Endpoint 11: List durable incidents filtered by status and severity.
     */
    @GetMapping
    public ResponseEntity<Page<InfrastructureIncidentEntity>> listIncidents(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String severity,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 100));
        Page<InfrastructureIncidentEntity> result;

        if (status != null && !status.isBlank() && severity != null && !severity.isBlank()) {
            result = incidentRepository.findByStatusAndSeverityOrderByFirstSeenAtDesc(status.toUpperCase(), severity.toUpperCase(), pageable);
        } else if (status != null && !status.isBlank()) {
            result = incidentRepository.findByStatusOrderByFirstSeenAtDesc(status.toUpperCase(), pageable);
        } else if (severity != null && !severity.isBlank()) {
            result = incidentRepository.findBySeverityOrderByFirstSeenAtDesc(severity.toUpperCase(), pageable);
        } else {
            result = incidentRepository.findAllByOrderByFirstSeenAtDesc(pageable);
        }

        return ResponseEntity.ok(result);
    }

    /**
     * Endpoint 12: Retrieve incident details, logs/traces links, post-mortem notes.
     */
    @GetMapping("/{id}")
    public ResponseEntity<InfrastructureIncidentEntity> getIncident(@PathVariable UUID id) {
        InfrastructureIncidentEntity incident = incidentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found: " + id));
        return ResponseEntity.ok(incident);
    }

    /**
     * Endpoint 14: Acknowledge active incident. Emits INCIDENT_ACKNOWLEDGED.
     */
    @PostMapping("/{id}/acknowledge")
    @Transactional
    public ResponseEntity<InfrastructureIncidentEntity> acknowledgeIncident(
            @PathVariable UUID id,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        InfrastructureIncidentEntity incident = incidentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found: " + id));

        if (!"OPEN".equals(incident.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot acknowledge incident in status: " + incident.getStatus());
        }

        incident.setStatus("ACKNOWLEDGED");
        incident.setAcknowledgedAt(Instant.now());
        if (user != null) {
            incident.setAcknowledgedBy(user.getId());
        }
        incident.setUpdatedAt(Instant.now());
        incidentRepository.save(incident);

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "INCIDENT_ACKNOWLEDGED",
                    user != null ? user.getId() : null,
                    "infrastructure_incidents",
                    id.toString(),
                    request.getRemoteAddr(),
                    Map.of("fingerprint", incident.getFingerprint())
            );
        }

        log.info("Incident {} acknowledged by {}", id, user != null ? user.getUsername() : "dev_admin");
        return ResponseEntity.ok(incident);
    }

    /**
     * Endpoint 15: Mark incident under active operator investigation. Emits INCIDENT_INVESTIGATION_STARTED.
     */
    @PostMapping("/{id}/investigate")
    @Transactional
    public ResponseEntity<InfrastructureIncidentEntity> investigateIncident(
            @PathVariable UUID id,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        InfrastructureIncidentEntity incident = incidentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found: " + id));

        if (!"OPEN".equals(incident.getStatus()) && !"ACKNOWLEDGED".equals(incident.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot investigate incident in status: " + incident.getStatus());
        }

        incident.setStatus("INVESTIGATING");
        incident.setUpdatedAt(Instant.now());
        incidentRepository.save(incident);

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "INCIDENT_INVESTIGATION_STARTED",
                    user != null ? user.getId() : null,
                    "infrastructure_incidents",
                    id.toString(),
                    request.getRemoteAddr(),
                    Map.of("fingerprint", incident.getFingerprint())
            );
        }

        log.info("Incident {} marked as INVESTIGATING by {}", id, user != null ? user.getUsername() : "dev_admin");
        return ResponseEntity.ok(incident);
    }

    /**
     * Endpoint 16: Mark incident resolved with mitigation summary. Emits INCIDENT_RESOLVED.
     */
    @PostMapping("/{id}/resolve")
    @Transactional
    public ResponseEntity<InfrastructureIncidentEntity> resolveIncident(
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, String> body,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        InfrastructureIncidentEntity incident = incidentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found: " + id));

        if ("CLOSED".equals(incident.getStatus()) || "SUPERSEDED".equals(incident.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot resolve a " + incident.getStatus() + " incident: " + id);
        }

        String notes = (body != null) ? body.get("resolutionNotes") : null;
        incident.setStatus("RESOLVED");
        incident.setResolvedAt(Instant.now());
        if (user != null) {
            incident.setResolvedBy(user.getId());
        }
        if (notes != null && !notes.isBlank()) {
            incident.setResolutionNotes(notes.trim());
        }
        incident.setUpdatedAt(Instant.now());
        incidentRepository.save(incident);

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "INCIDENT_RESOLVED",
                    user != null ? user.getId() : null,
                    "infrastructure_incidents",
                    id.toString(),
                    request.getRemoteAddr(),
                    Map.of("fingerprint", incident.getFingerprint(), "resolutionNotes", notes != null ? notes : "")
            );
        }

        log.info("Incident {} resolved by {}", id, user != null ? user.getUsername() : "dev_admin");
        return ResponseEntity.ok(incident);
    }

    /**
     * Endpoint 17: Close incident and record final post-mortem notes. Emits INCIDENT_CLOSED.
     */
    @PostMapping("/{id}/close")
    @Transactional
    public ResponseEntity<InfrastructureIncidentEntity> closeIncident(
            @PathVariable UUID id,
            @RequestBody(required = false) Map<String, String> body,
            @AuthenticationPrincipal SecurityUser user,
            HttpServletRequest request) {
        InfrastructureIncidentEntity incident = incidentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found: " + id));

        if (!"RESOLVED".equals(incident.getStatus()) && !"SUPERSEDED".equals(incident.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only RESOLVED or SUPERSEDED incidents can be CLOSED. Current status: " + incident.getStatus());
        }

        String postMortem = (body != null) ? body.get("postMortemNotes") : null;
        incident.setStatus("CLOSED");
        incident.setClosedAt(Instant.now());
        if (user != null) {
            incident.setClosedBy(user.getId());
        }
        if (postMortem != null && !postMortem.isBlank()) {
            incident.setPostMortemNotes(postMortem.trim());
        }
        incident.setUpdatedAt(Instant.now());
        incidentRepository.save(incident);

        if (auditService != null) {
            auditService.recordAuditEvent(
                    "INCIDENT_CLOSED",
                    user != null ? user.getId() : null,
                    "infrastructure_incidents",
                    id.toString(),
                    request.getRemoteAddr(),
                    Map.of("fingerprint", incident.getFingerprint(), "postMortemNotes", postMortem != null ? postMortem : "")
            );
        }

        log.info("Incident {} closed by {}", id, user != null ? user.getUsername() : "dev_admin");
        return ResponseEntity.ok(incident);
    }
}

