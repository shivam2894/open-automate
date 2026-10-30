package com.openautomate.controller;

import com.openautomate.dto.metrics.SystemTelemetryResponse;
import com.openautomate.service.admin.SystemTelemetryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Controller exposing enterprise system health, runtime metrics, and telemetry
 * for the OpenAutomate Admin Console.
 * Strictly restricted to platform administrators with ROLE_ADMIN.
 */
@RestController
@RequestMapping("/api/v1/admin/metrics")
@PreAuthorize("hasRole('ADMIN')")
public class AdminMetricsController {

    private static final Logger log = LoggerFactory.getLogger(AdminMetricsController.class);

    private final SystemTelemetryService telemetryService;

    public AdminMetricsController(SystemTelemetryService telemetryService) {
        this.telemetryService = telemetryService;
    }

    /**
     * Retrieves comprehensive system metrics, Spring Boot Actuator telemetry,
     * JVM compute stats, database pool metrics, and time-series history.
     */
    @GetMapping
    public ResponseEntity<SystemTelemetryResponse> getFullTelemetry() {
        SystemTelemetryResponse telemetry = telemetryService.getFullTelemetry();
        return ResponseEntity.ok(telemetry);
    }

    /**
     * Quick health check endpoint returning subsystem health statuses.
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> getHealthSummary() {
        SystemTelemetryResponse telemetry = telemetryService.getFullTelemetry();
        Map<String, Object> summary = Map.of(
                "status", telemetry.getOverallStatus(),
                "uptimeSeconds", telemetry.getUptimeSeconds(),
                "timestamp", telemetry.getTimestamp(),
                "subsystems", telemetry.getSubsystems(),
                "node", telemetry.getNode()
        );
        return ResponseEntity.ok(summary);
    }

    /**
     * Triggers manual JVM garbage collection and returns reclaimed heap delta.
     */
    @PostMapping("/gc")
    public ResponseEntity<Map<String, Object>> triggerManualGc() {
        log.info("Admin initiated manual JVM Garbage Collection trigger");
        Map<String, Object> result = telemetryService.triggerManualGc();
        return ResponseEntity.ok(result);
    }
}

