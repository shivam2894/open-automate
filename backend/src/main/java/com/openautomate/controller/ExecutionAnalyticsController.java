package com.openautomate.controller;

import com.openautomate.dto.analytics.EntityHistoricalAnalyticsResponse;
import com.openautomate.dto.analytics.ProjectExecutionAnalyticsResponse;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.analytics.ExecutionAnalyticsService;
import com.openautomate.service.auth.ProjectSecurityService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

/**
 * REST controller for project-scoped execution analytics and historical trends.
 * Enforces strict project isolation and ProjectSecurityService authorization.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/analytics")
public class ExecutionAnalyticsController {

    private final ExecutionAnalyticsService analyticsService;
    private final ProjectSecurityService securityService;

    @Autowired
    public ExecutionAnalyticsController(ExecutionAnalyticsService analyticsService,
                                        ProjectSecurityService securityService) {
        this.analyticsService = analyticsService;
        this.securityService = securityService;
    }

    /**
     * Retrieves aggregated execution analytics for a project within a time window.
     */
    @GetMapping("/executions")
    public ResponseEntity<ProjectExecutionAnalyticsResponse> getProjectAnalytics(
            @PathVariable("projectId") String projectId,
            @RequestParam(value = "timeRange", defaultValue = "7d") String timeRange,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        securityService.requirePermission(projectId, ProjectPermission.EXECUTION_READ);
        ProjectExecutionAnalyticsResponse response = analyticsService.getProjectExecutionAnalytics(projectId, timeRange, from, to);
        return ResponseEntity.ok(response);
    }

    /**
     * Retrieves historical trend metrics for a specific test case within a project.
     */
    @GetMapping("/test-cases/{testCaseId}")
    public ResponseEntity<EntityHistoricalAnalyticsResponse> getTestCaseHistory(
            @PathVariable("projectId") String projectId,
            @PathVariable("testCaseId") String testCaseId,
            @RequestParam(value = "timeRange", defaultValue = "7d") String timeRange,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        securityService.requirePermission(projectId, ProjectPermission.EXECUTION_READ);
        EntityHistoricalAnalyticsResponse response = analyticsService.getTestCaseHistory(projectId, testCaseId, timeRange, from, to);
        return ResponseEntity.ok(response);
    }

    /**
     * Retrieves historical trend metrics for a specific test suite within a project.
     */
    @GetMapping("/suites/{suiteId}")
    public ResponseEntity<EntityHistoricalAnalyticsResponse> getSuiteHistory(
            @PathVariable("projectId") String projectId,
            @PathVariable("suiteId") String suiteId,
            @RequestParam(value = "timeRange", defaultValue = "7d") String timeRange,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        securityService.requirePermission(projectId, ProjectPermission.EXECUTION_READ);
        EntityHistoricalAnalyticsResponse response = analyticsService.getSuiteHistory(projectId, suiteId, timeRange, from, to);
        return ResponseEntity.ok(response);
    }
}
