package com.openautomate.controller;

import com.openautomate.model.localagent.LocalAgentErrorReportEntity;
import com.openautomate.repository.LocalAgentErrorReportRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

@RestController
public class LocalAgentErrorReportController {

    private static final Pattern SECRET_PATTERN = Pattern.compile(
            "(oat_pa_|oap_|oas_|owk_|Bearer\\s+)[A-Za-z0-9._-]+",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> VALID_STATUSES = Set.of("OPEN", "ACKNOWLEDGED", "RESOLVED");

    private final LocalAgentErrorReportRepository repository;

    public LocalAgentErrorReportController(LocalAgentErrorReportRepository repository) {
        this.repository = repository;
    }

    public record SubmitErrorReportRequest(
            String workerId,
            String platformOs,
            String osVersion,
            String architecture,
            String appVersion,
            String agentVersion,
            String action,
            String serverUrl,
            String friendlyMessage,
            String rawError,
            String userNote,
            Instant occurredAt
    ) {}

    public record UpdateStatusRequest(String status) {}

    @PostMapping("/api/v1/local-agents/error-reports")
    public ResponseEntity<Map<String, Object>> submitReport(@RequestBody SubmitErrorReportRequest req) {
        if (req == null || isBlank(req.rawError()) || isBlank(req.platformOs()) || isBlank(req.appVersion())) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "platformOs, appVersion, and rawError are required"
            ));
        }

        LocalAgentErrorReportEntity entity = new LocalAgentErrorReportEntity();
        entity.setWorkerId(trimTo(req.workerId(), 128));
        entity.setPlatformOs(trimTo(req.platformOs(), 64));
        entity.setOsVersion(trimTo(req.osVersion(), 128));
        entity.setArchitecture(trimTo(req.architecture(), 32));
        entity.setAppVersion(trimTo(req.appVersion(), 64));
        entity.setAgentVersion(trimTo(req.agentVersion(), 64));
        entity.setAction(trimTo(isBlank(req.action()) ? "Unknown Action" : req.action(), 128));
        entity.setServerUrl(trimTo(req.serverUrl(), 512));
        entity.setFriendlyMessage(trimTo(redact(isBlank(req.friendlyMessage()) ? req.rawError() : req.friendlyMessage()), 4000));
        entity.setRawError(trimTo(redact(req.rawError()), 16000));
        entity.setUserNote(trimTo(redact(req.userNote()), 2000));
        entity.setOccurredAt(req.occurredAt() != null ? req.occurredAt() : Instant.now());
        entity.setReportedAt(Instant.now());
        entity.setStatus("OPEN");

        LocalAgentErrorReportEntity saved = repository.save(entity);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "id", saved.getId().toString(),
                "status", saved.getStatus(),
                "reportedAt", saved.getReportedAt().toString()
        ));
    }

    @GetMapping("/api/v1/admin/local-agent-error-reports")
    public ResponseEntity<Map<String, Object>> listReports(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String platform,
            @RequestParam(required = false) String version,
            @RequestParam(required = false) String search) {

        List<LocalAgentErrorReportEntity> all = repository.findAllByOrderByReportedAtDesc();

        long openCount = all.stream().filter(r -> "OPEN".equalsIgnoreCase(r.getStatus())).count();
        long ackCount = all.stream().filter(r -> "ACKNOWLEDGED".equalsIgnoreCase(r.getStatus())).count();
        long resolvedCount = all.stream().filter(r -> "RESOLVED".equalsIgnoreCase(r.getStatus())).count();
        Set<String> platforms = new LinkedHashSet<>();
        Set<String> versions = new LinkedHashSet<>();
        for (LocalAgentErrorReportEntity r : all) {
            if (r.getPlatformOs() != null && !r.getPlatformOs().isBlank()) platforms.add(r.getPlatformOs());
            if (r.getAppVersion() != null && !r.getAppVersion().isBlank()) versions.add(r.getAppVersion());
        }

        String q = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> filtered = all.stream()
                .filter(r -> isBlank(status) || "ALL".equalsIgnoreCase(status) || status.equalsIgnoreCase(r.getStatus()))
                .filter(r -> isBlank(platform) || "ALL".equalsIgnoreCase(platform) || platform.equalsIgnoreCase(r.getPlatformOs()))
                .filter(r -> isBlank(version) || "ALL".equalsIgnoreCase(version) || version.equalsIgnoreCase(r.getAppVersion()))
                .filter(r -> q.isEmpty() || containsIgnoreCase(r.getRawError(), q)
                        || containsIgnoreCase(r.getFriendlyMessage(), q)
                        || containsIgnoreCase(r.getAction(), q)
                        || containsIgnoreCase(r.getPlatformOs(), q)
                        || containsIgnoreCase(r.getWorkerId(), q)
                        || containsIgnoreCase(r.getUserNote(), q))
                .limit(200)
                .map(this::toDto)
                .toList();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("reports", filtered);
        response.put("summary", Map.of(
                "total", all.size(),
                "open", openCount,
                "acknowledged", ackCount,
                "resolved", resolvedCount,
                "platforms", platforms,
                "versions", versions
        ));
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/api/v1/admin/local-agent-error-reports/{id}/status")
    public ResponseEntity<Map<String, Object>> updateStatus(
            @PathVariable UUID id,
            @RequestBody UpdateStatusRequest req,
            Authentication auth) {
        if (req == null || isBlank(req.status())) {
            return ResponseEntity.badRequest().body(Map.of("error", "status is required"));
        }
        String normalized = req.status().trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(normalized)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid status: " + normalized));
        }
        Optional<LocalAgentErrorReportEntity> opt = repository.findById(id);
        if (opt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        LocalAgentErrorReportEntity entity = opt.get();
        entity.setStatus(normalized);
        String actor = auth != null ? auth.getName() : "admin";
        if ("ACKNOWLEDGED".equals(normalized) || "RESOLVED".equals(normalized)) {
            entity.setAcknowledgedBy(actor);
        }
        if ("RESOLVED".equals(normalized)) {
            entity.setResolvedAt(Instant.now());
        } else {
            entity.setResolvedAt(null);
        }
        LocalAgentErrorReportEntity saved = repository.save(entity);
        return ResponseEntity.ok(toDto(saved));
    }

    private Map<String, Object> toDto(LocalAgentErrorReportEntity e) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", e.getId().toString());
        map.put("workerId", e.getWorkerId());
        map.put("platformOs", e.getPlatformOs());
        map.put("osVersion", e.getOsVersion());
        map.put("architecture", e.getArchitecture());
        map.put("appVersion", e.getAppVersion());
        map.put("agentVersion", e.getAgentVersion());
        map.put("action", e.getAction());
        map.put("serverUrl", e.getServerUrl());
        map.put("friendlyMessage", e.getFriendlyMessage());
        map.put("rawError", e.getRawError());
        map.put("userNote", e.getUserNote());
        map.put("status", e.getStatus());
        map.put("occurredAt", e.getOccurredAt() != null ? e.getOccurredAt().toString() : null);
        map.put("reportedAt", e.getReportedAt() != null ? e.getReportedAt().toString() : null);
        map.put("acknowledgedBy", e.getAcknowledgedBy());
        map.put("resolvedAt", e.getResolvedAt() != null ? e.getResolvedAt().toString() : null);
        return map;
    }

    private static String redact(String value) {
        if (value == null) return null;
        return SECRET_PATTERN.matcher(value).replaceAll("[REDACTED]");
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static boolean containsIgnoreCase(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static String trimTo(String s, int max) {
        if (s == null) return null;
        String trimmed = s.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }
}
