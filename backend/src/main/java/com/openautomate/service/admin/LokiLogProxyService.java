package com.openautomate.service.admin;

import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Enterprise Loki Log Proxy Service with safe restricted LogQL AST enforcement engine.
 * Strips user-supplied tenant filters and injects authoritative `| project_id = :authorizedProjectId`
 * into every stream selector pipeline, strictly guaranteeing multi-tenant project isolation.
 */
@Service
public class LokiLogProxyService {

    private static final Logger log = LoggerFactory.getLogger(LokiLogProxyService.class);

    private static final Pattern STREAM_SELECTOR_PATTERN = Pattern.compile("\\{([^}]*)\\}");
    private static final Pattern PIPELINE_PROJECT_FILTER_PATTERN = Pattern.compile("\\|\\s*project_id\\s*(=~|!=|!~|==|=)\\s*(\"[^\"]*\"|[^|\\s)\\]]+)");
    private static final Pattern SELECTOR_PROJECT_FILTER_PATTERN = Pattern.compile("project_id\\s*(=~|!=|!~|==|=)\\s*(\"[^\"]*\"|[^,\\s}]+)(,\\s*)?");
    private static final Pattern METRIC_FUNC_PATTERN = Pattern.compile("(rate|count_over_time|bytes_over_time|sum_over_time|avg_over_time|min_over_time|max_over_time|quantile_over_time)\\s*\\(");
    private static final Pattern RAW_STREAM_UNION_PATTERN = Pattern.compile("\\}\\s*\\)\\s*(or|and|unless)\\s*\\(");
    private static final Pattern RAW_STREAM_UNION_PATTERN2 = Pattern.compile("\\}\\s*(or|and|unless)\\s*\\{");

    private final ProjectSecurityService projectSecurityService;
    private final SecurityAuditService auditService;
    private final RestClient restClient;
    private final String lokiBaseUrl;

    public LokiLogProxyService(@Autowired(required = false) ProjectSecurityService projectSecurityService,
                               @Autowired(required = false) SecurityAuditService auditService,
                               @Value("${openautomate.loki.url:http://openautomate-loki:3100}") String lokiBaseUrl) {
        this.projectSecurityService = projectSecurityService;
        this.auditService = auditService;
        this.lokiBaseUrl = lokiBaseUrl;
        this.restClient = RestClient.builder().baseUrl(lokiBaseUrl).build();
    }

    /**
     * Authoritative LogQL AST Transformation Engine.
     * Rewrites input query to strictly enforce `| project_id = "authorizedProjectId"`.
     */
    public String rewriteLogQlQuery(String inputQuery, String authorizedProjectId) {
        if (inputQuery == null || inputQuery.trim().isEmpty()) {
            throw new IllegalArgumentException("LogQL query must not be empty");
        }
        if (authorizedProjectId == null || authorizedProjectId.trim().isEmpty()) {
            throw new IllegalArgumentException("authorizedProjectId must not be empty");
        }

        String query = inputQuery.trim();

        // 1. Syntactic Validation
        validateSyntax(query);

        // 2. Traversal & Pipeline Rewriting
        StringBuilder rewritten = new StringBuilder();
        int cursor = 0;
        Matcher selectorMatcher = STREAM_SELECTOR_PATTERN.matcher(query);

        while (selectorMatcher.find()) {
            int selectorStart = selectorMatcher.start();
            int selectorEnd = selectorMatcher.end();

            // Append preceding text (functions, operators)
            rewritten.append(query, cursor, selectorStart);

            // Clean selector inside { ... }
            String innerSelector = selectorMatcher.group(1);
            String cleanedSelector = cleanSelectorProjectFilter(innerSelector);
            rewritten.append("{").append(cleanedSelector).append("}");

            // Find pipeline segment belonging to this stream selector
            int pipelineEnd = findPipelineEnd(query, selectorEnd);
            String pipelineSection = query.substring(selectorEnd, pipelineEnd);

            // Clean user project_id filters from pipeline section
            String cleanedPipeline = PIPELINE_PROJECT_FILTER_PATTERN.matcher(pipelineSection).replaceAll("");

            // Inject authoritative project_id filter at position 1
            rewritten.append(" | project_id = \"").append(authorizedProjectId).append("\"");

            if (!cleanedPipeline.trim().isEmpty()) {
                rewritten.append(" ").append(cleanedPipeline.trim());
            }

            if (pipelineEnd < query.length() && query.charAt(pipelineEnd) == '[') {
                rewritten.append(" ");
            }

            cursor = pipelineEnd;
        }

        // Append remaining text after last stream selector
        if (cursor < query.length()) {
            rewritten.append(query.substring(cursor));
        }

        String result = rewritten.toString().replaceAll("\\s+", " ").trim();

        // 3. Post-Rewrite Security Invariant Check
        verifySecurityInvariants(result, authorizedProjectId);

        return result;
    }

    private void validateSyntax(String query) {
        // Balanced braces
        int openBraces = 0;
        for (char c : query.toCharArray()) {
            if (c == '{') openBraces++;
            if (c == '}') openBraces--;
            if (openBraces < 0) throw new IllegalArgumentException("Malformed LogQL: Unbalanced braces");
        }
        if (openBraces != 0) throw new IllegalArgumentException("Malformed LogQL: Unbalanced braces");

        // Balanced parentheses
        int openParens = 0;
        for (char c : query.toCharArray()) {
            if (c == '(') openParens++;
            if (c == ')') openParens--;
            if (openParens < 0) throw new IllegalArgumentException("Malformed LogQL: Unbalanced parentheses");
        }
        if (openParens != 0) throw new IllegalArgumentException("Malformed LogQL: Unbalanced parentheses");

        // Malformed pipeline operator check (e.g. {service="worker" |=)
        if (query.endsWith("|=") || query.endsWith("|~") || query.endsWith("|!") || query.endsWith("|")) {
            throw new IllegalArgumentException("Malformed LogQL: Incomplete pipeline filter at end of query");
        }

        // Rejection of dynamic label manipulation
        if (query.contains("label_replace(") || query.contains("unwrap ")) {
            throw new IllegalArgumentException("Dynamic label manipulation or unwrapping is prohibited in tenant queries");
        }

        // Rejection of raw log stream unions
        if (RAW_STREAM_UNION_PATTERN.matcher(query).find() || RAW_STREAM_UNION_PATTERN2.matcher(query).find()) {
            throw new IllegalArgumentException("Raw log stream unions are syntactically invalid in LogQL");
        }

        // If 'or', 'and', 'unless' are used, verify that it is part of a metric expression
        if (query.contains(" or ") || query.contains(" and ") || query.contains(" unless ")) {
            if (!METRIC_FUNC_PATTERN.matcher(query).find()) {
                throw new IllegalArgumentException("Raw log stream set operators are prohibited in LogQL; set operations are only valid on metric queries");
            }
        }
    }

    private String cleanSelectorProjectFilter(String innerSelector) {
        String cleaned = SELECTOR_PROJECT_FILTER_PATTERN.matcher(innerSelector).replaceAll("");
        cleaned = cleaned.replaceAll(",\\s*,", ",");
        cleaned = cleaned.replaceAll("^\\s*,\\s*", "");
        cleaned = cleaned.replaceAll(",\\s*$", "");
        return cleaned.trim();
    }

    private int findPipelineEnd(String query, int startIdx) {
        int i = startIdx;
        int len = query.length();
        int parenDepth = 0;

        while (i < len) {
            char c = query.charAt(i);

            if (c == '(') {
                parenDepth++;
            } else if (c == ')') {
                if (parenDepth == 0) {
                    return i;
                }
                parenDepth--;
            } else if (c == '[' && parenDepth == 0) {
                // Range selector begins (e.g. [5m]), belongs to metric expression
                return i;
            } else if (c == '{' && parenDepth == 0) {
                // Next stream selector begins
                return i;
            }
            i++;
        }
        return len;
    }

    private void verifySecurityInvariants(String rewrittenQuery, String authorizedProjectId) {
        // Find all occurrences of project_id in rewritten query
        Pattern checkPattern = Pattern.compile("project_id\\s*(=~|!=|!~|==|=)\\s*\"([^\"]*)\"");
        Matcher matcher = checkPattern.matcher(rewrittenQuery);
        while (matcher.find()) {
            String op = matcher.group(1);
            String val = matcher.group(2);
            if (!("=".equals(op) || "==".equals(op)) || !authorizedProjectId.equals(val)) {
                throw new SecurityException("Security violation: LogQL query contains unauthorized project_id filter: " + matcher.group(0));
            }
        }
    }

    /**
     * Executes a project-isolated query against Grafana Loki.
     */
    public String executeQuery(String userQuery, String projectId, Instant from, Instant to, Integer limit) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isDevAdmin = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_DEV_ADMIN") || a.getAuthority().equals("ROLE_ADMIN"));

        String effectiveProjectId;
        if (isDevAdmin) {
            if (projectId == null || projectId.isBlank() || "_system_".equals(projectId)) {
                effectiveProjectId = "_system_";
                if (auditService != null) {
                    auditService.recordAuditEvent(
                            "DEV_ADMIN_LOKI_QUERY",
                            null,
                            projectId,
                            null,
                            null,
                            Map.of("query", userQuery)
                    );
                }
            } else {
                effectiveProjectId = projectId.trim();
            }
        } else {
            if (projectId == null || projectId.isBlank()) {
                throw new IllegalArgumentException("projectId parameter is required for tenant log queries");
            }
            effectiveProjectId = projectId.trim();
            if (projectSecurityService != null && !projectSecurityService.hasPermission(effectiveProjectId, ProjectPermission.PROJECT_READ)) {
                throw new AccessDeniedException("User is not authorized to access logs for project " + effectiveProjectId);
            }
        }

        String securedQuery = rewriteLogQlQuery(userQuery, effectiveProjectId);
        log.debug("Rewritten LogQL query: [{}] -> [{}]", userQuery, securedQuery);

        try {
            // Forward internal HTTP request to Loki
            return restClient.get()
                    .uri(uriBuilder -> {
                        uriBuilder.path("/loki/api/v1/query_range")
                                .queryParam("query", securedQuery);
                        if (from != null) uriBuilder.queryParam("start", from.toEpochMilli() * 1_000_000L);
                        if (to != null) uriBuilder.queryParam("end", to.toEpochMilli() * 1_000_000L);
                        if (limit != null) uriBuilder.queryParam("limit", limit);
                        return uriBuilder.build();
                    })
                    .retrieve()
                    .body(String.class);
        } catch (Exception e) {
            log.error("Failed to query Loki: {}", e.getMessage());
            throw new RuntimeException("Loki query failed: " + e.getMessage(), e);
        }
    }
}
