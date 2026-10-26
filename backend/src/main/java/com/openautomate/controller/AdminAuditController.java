package com.openautomate.controller;

import com.openautomate.dto.audit.AuditPageResponse;
import com.openautomate.service.admin.SecurityAuditQueryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

@RestController
@RequestMapping("/api/v1/admin/audit-events")
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class AdminAuditController {

    private final SecurityAuditQueryService queryService;

    public AdminAuditController(SecurityAuditQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping
    public ResponseEntity<AuditPageResponse> searchAuditEvents(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String projectId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {

        AuditPageResponse response = queryService.queryAuditEvents(from, to, actor, eventType, projectId, page, size);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/export")
    public ResponseEntity<StreamingResponseBody> exportAuditEvents(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String projectId) {

        String filename = "audit-events-" + Instant.now().getEpochSecond() + ".csv";

        StreamingResponseBody stream = outputStream -> {
            try (Writer writer = new OutputStreamWriter(outputStream, StandardCharsets.UTF_8)) {
                queryService.exportAuditEventsCsv(from, to, actor, eventType, projectId, writer);
            }
        };

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .header("X-Export-Limit", String.valueOf(SecurityAuditQueryService.MAX_EXPORT_LIMIT))
                .body(stream);
    }
}
