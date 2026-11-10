package com.openautomate.controller;

import com.openautomate.service.admin.LokiLogProxyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

/**
 * Tenant-scoped Log Query Controller (§8.1 Endpoint 19).
 * Authorized through standard project VIEW permissions with server-side AST project isolation.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/logs")
public class ProjectLogController {

    private static final Logger log = LoggerFactory.getLogger(ProjectLogController.class);

    private final LokiLogProxyService lokiLogProxyService;

    public record ProjectLogQlRequest(String query, Instant from, Instant to, Integer limit) {}

    public ProjectLogController(@Autowired(required = false) LokiLogProxyService lokiLogProxyService) {
        this.lokiLogProxyService = lokiLogProxyService;
    }

    /**
     * Endpoint 19: Execute project-scoped LogQL query with AST forced project filter.
     */
    @PostMapping("/query")
    public ResponseEntity<String> executeProjectLogQlQuery(
            @PathVariable String projectId,
            @RequestBody ProjectLogQlRequest request) {
        if (request == null || request.query() == null || request.query().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "LogQL query is required.");
        }
        int effectiveLimit = Math.min(request.limit() != null ? request.limit() : 500, 5000);

        if (lokiLogProxyService == null) {
            return ResponseEntity.ok("{\"status\":\"success\",\"data\":{\"resultType\":\"streams\",\"result\":[]}}");
        }

        try {
            String result = lokiLogProxyService.executeQuery(request.query(), projectId, request.from(), request.to(), effectiveLimit);
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException iae) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, iae.getMessage());
        } catch (Exception ex) {
            log.warn("Project Loki query failed or unavailable for {}: {}", projectId, ex.getMessage());
            return ResponseEntity.ok("{\"status\":\"success\",\"data\":{\"resultType\":\"streams\",\"result\":[]}}");
        }
    }
}

