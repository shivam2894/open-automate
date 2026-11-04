package com.openautomate.controller;

import com.openautomate.security.GridWorkerPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.Instant;
import java.util.Map;

/**
 * Grid Handshake & Validation Controller (Milestone 11, Phase 11A).
 * Provides a minimal, secure startup validation handshake for standalone execution workers.
 */
@RestController
@RequestMapping("/api/v1/grid")
public class GridHandshakeController {

    @GetMapping("/handshake")
    @PreAuthorize("hasAuthority('ROLE_GRID_WORKER')")
    public ResponseEntity<Map<String, Object>> handshake(Principal principal) {
        String workerId = principal != null ? principal.getName() : "grid-worker";
        return ResponseEntity.ok(Map.of(
                "status", "VALID",
                "workerId", workerId,
                "role", GridWorkerPrincipal.ROLE_GRID_WORKER,
                "controlPlaneVersion", "0.1.0-SNAPSHOT",
                "timestamp", Instant.now().toString()
        ));
    }

    @PostMapping("/workers/validate-bootstrap")
    @PreAuthorize("hasAuthority('ROLE_GRID_WORKER')")
    public ResponseEntity<Map<String, Object>> validateBootstrap(Principal principal) {
        String workerId = principal != null ? principal.getName() : "grid-worker";
        return ResponseEntity.ok(Map.of(
                "status", "VALID",
                "workerId", workerId,
                "role", GridWorkerPrincipal.ROLE_GRID_WORKER,
                "controlPlaneVersion", "0.1.0-SNAPSHOT",
                "timestamp", Instant.now().toString()
        ));
    }
}

