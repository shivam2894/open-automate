package com.openautomate.controller;

import com.openautomate.dto.log.LogEntryDto;
import com.openautomate.dto.log.LogPageResponse;
import com.openautomate.dto.log.LogQueryCriteria;
import com.openautomate.dto.log.LogSourceDto;
import com.openautomate.service.admin.LogExplorerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

/**
 * Administrative controller for exploring, streaming, analyzing, and exporting
 * enterprise application logs. Strictly restricted to platform administrators (ROLE_ADMIN).
 */
@RestController
@RequestMapping("/api/v1/admin/logs")
@PreAuthorize("hasRole('ADMIN')")
public class AdminLogController {

    private static final Logger log = LoggerFactory.getLogger(AdminLogController.class);

    private final LogExplorerService logExplorerService;

    public AdminLogController(LogExplorerService logExplorerService) {
        this.logExplorerService = logExplorerService;
    }

    /**
     * Lists all 16 configured functional log sources and their file availability.
     */
    @GetMapping("/sources")
    public ResponseEntity<List<LogSourceDto>> listSources() {
        return ResponseEntity.ok(logExplorerService.listSources());
    }

    /**
     * Performs a structured, paginated query across historical log files with summary metrics
     * and activity histogram.
     */
    @GetMapping("/query")
    public ResponseEntity<LogPageResponse> queryLogs(
            @RequestParam(required = false, defaultValue = "all") String source,
            @RequestParam(required = false) Set<String> levels,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String correlationId,
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) String testCaseId,
            @RequestParam(required = false) String suiteId,
            @RequestParam(required = false) String executionId,
            @RequestParam(required = false) String logger,
            @RequestParam(required = false) String nodeId,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "50") int size,
            @RequestParam(required = false, defaultValue = "DESC") String sortOrder) {

        LogQueryCriteria criteria = LogQueryCriteria.builder()
                .source(source)
                .levels(levels)
                .from(from)
                .to(to)
                .search(search)
                .correlationId(correlationId)
                .projectId(projectId)
                .testCaseId(testCaseId)
                .suiteId(suiteId)
                .executionId(executionId)
                .logger(logger)
                .nodeId(nodeId)
                .page(page)
                .size(size)
                .sortOrder(sortOrder)
                .build();

        LogPageResponse response = logExplorerService.queryLogs(criteria);
        return ResponseEntity.ok(response);
    }

    /**
     * Retrieves nearby records around a given timestamp within a log source for contextual diagnostics.
     */
    @GetMapping("/context")
    public ResponseEntity<List<LogEntryDto>> getNearbyEntries(
            @RequestParam String source,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant timestamp,
            @RequestParam(required = false, defaultValue = "10") int radius) {

        List<LogEntryDto> context = logExplorerService.getNearbyEntries(source, timestamp, radius);
        return ResponseEntity.ok(context);
    }

    /**
     * Establishes a live Server-Sent Events (SSE) tail for streaming new log records as they are appended.
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamLogs(
            @RequestParam(required = false, defaultValue = "all") String source,
            @RequestParam(required = false) Set<String> levels,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String correlationId,
            @RequestParam(required = false) String executionId) {

        log.debug("Opening live log tail: source={}, levels={}, correlationId={}", source, levels, correlationId);
        return logExplorerService.openLiveTail(source, levels, search, correlationId, executionId);
    }

    /**
     * Exports filtered log records as CSV or JSON with formula injection protection and bounded memory.
     */
    @GetMapping("/export")
    public ResponseEntity<StreamingResponseBody> exportLogs(
            @RequestParam(required = false, defaultValue = "all") String source,
            @RequestParam(required = false) Set<String> levels,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String correlationId,
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) String testCaseId,
            @RequestParam(required = false) String suiteId,
            @RequestParam(required = false) String executionId,
            @RequestParam(required = false) String logger,
            @RequestParam(required = false) String nodeId,
            @RequestParam(required = false, defaultValue = "DESC") String sortOrder,
            @RequestParam(required = false, defaultValue = "csv") String format) {

        LogQueryCriteria criteria = LogQueryCriteria.builder()
                .source(source)
                .levels(levels)
                .from(from)
                .to(to)
                .search(search)
                .correlationId(correlationId)
                .projectId(projectId)
                .testCaseId(testCaseId)
                .suiteId(suiteId)
                .executionId(executionId)
                .logger(logger)
                .nodeId(nodeId)
                .page(0)
                .size(LogExplorerService.MAX_EXPORT_LIMIT)
                .sortOrder(sortOrder)
                .build();

        boolean isJson = "json".equalsIgnoreCase(format);
        String extension = isJson ? "json" : "csv";
        String contentType = isJson ? "application/json; charset=UTF-8" : "text/csv; charset=UTF-8";
        String filename = "openautomate-logs-" + DateTimeFormatter.ISO_INSTANT.format(Instant.now()).replace(":", "-") + "." + extension;

        StreamingResponseBody responseBody = outputStream -> {
            logExplorerService.exportLogs(criteria, format, outputStream);
        };

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType(contentType))
                .header("X-Export-Limit", String.valueOf(LogExplorerService.MAX_EXPORT_LIMIT))
                .body(responseBody);
    }
}
