package com.openautomate.controller;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Exposes read-only health/readiness/liveness probes on the primary HTTP port (8080)
 * while keeping full Actuator metrics/prometheus/beans/env isolated on the management port (8081).
 */
@RestController
@RequestMapping("/actuator/health")
public class ActuatorHealthBridgeController {

    private final ObjectProvider<HealthEndpoint> healthEndpointProvider;

    public ActuatorHealthBridgeController(ObjectProvider<HealthEndpoint> healthEndpointProvider) {
        this.healthEndpointProvider = healthEndpointProvider;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        return evaluate(null);
    }

    @GetMapping("/readiness")
    public ResponseEntity<Map<String, Object>> readiness() {
        return evaluate("readiness");
    }

    @GetMapping("/liveness")
    public ResponseEntity<Map<String, Object>> liveness() {
        return evaluate("liveness");
    }

    private ResponseEntity<Map<String, Object>> evaluate(String group) {
        HealthEndpoint endpoint = healthEndpointProvider.getIfAvailable();
        if (endpoint == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("status", Status.DOWN.getCode()));
        }

        HealthDescriptor descriptor = (group == null)
                ? endpoint.health()
                : endpoint.healthForPath(group);

        if (descriptor == null && group != null) {
            descriptor = endpoint.health();
        }

        Status status = (descriptor != null && descriptor.getStatus() != null)
                ? descriptor.getStatus()
                : Status.UNKNOWN;

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", status.getCode());

        if (Status.UP.equals(status)) {
            return ResponseEntity.ok(body);
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }
}

