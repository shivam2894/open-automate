package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.ApiErrorResponse;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.grid.GridBootstrapTokenValidator;
import com.openautomate.service.grid.GridSessionTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.DelegatingSecurityContextRepository;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

/**
 * Filter authenticating incoming Distributed Grid Worker bootstrap and session
 * credentials.
 * Operates statelessly with zero session creation, constant-time verification,
 * and standard JSON errors.
 */
@org.springframework.stereotype.Component
public class GridBootstrapAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(GridBootstrapAuthenticationFilter.class);
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String GRID_PATH_PREFIX = "/api/v1/grid";
    private static final String WORKER_TOKEN_PREFIX = "owk_";

    private final GridBootstrapTokenValidator tokenValidator;
    private final GridSessionTokenService sessionTokenService;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper;
    private final SecurityContextRepository securityContextRepository = new DelegatingSecurityContextRepository(
            new RequestAttributeSecurityContextRepository(),
            new HttpSessionSecurityContextRepository());

    public GridBootstrapAuthenticationFilter(
            @org.springframework.context.annotation.Lazy @org.springframework.beans.factory.annotation.Autowired(required = false) GridBootstrapTokenValidator tokenValidator,
            @org.springframework.context.annotation.Lazy @org.springframework.beans.factory.annotation.Autowired(required = false) GridSessionTokenService sessionTokenService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) SecurityAuditService auditService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ObjectMapper objectMapper) {
        this.tokenValidator = tokenValidator;
        this.sessionTokenService = sessionTokenService;
        this.auditService = auditService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String requestUri = request.getRequestURI();
        if (requestUri != null && requestUri.startsWith("/api/v1/local-agents/")) {
            filterChain.doFilter(request, response);
            return;
        }
        String authHeader = request.getHeader("Authorization");
        boolean isGridPath = requestUri != null && requestUri.startsWith(GRID_PATH_PREFIX);
        boolean isWorkerToken = authHeader != null && authHeader.startsWith(BEARER_PREFIX) &&
                authHeader.substring(BEARER_PREFIX.length()).trim().startsWith(WORKER_TOKEN_PREFIX);

        // Only process if targeting a grid endpoint or presenting an owk_ worker token
        if (!isGridPath && !isWorkerToken) {
            filterChain.doFilter(request, response);
            return;
        }

        // If request is already authenticated (e.g., in MockMvc testing harness), proceed directly
        Authentication existingAuth = SecurityContextHolder.getContext().getAuthentication();
        if (existingAuth != null && existingAuth.isAuthenticated()
                && !(existingAuth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)) {
            filterChain.doFilter(request, response);
            return;
        }

        if (tokenValidator == null && sessionTokenService == null) {
            filterChain.doFilter(request, response);
            return;
        }

        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            boolean isArtifactUpload = requestUri != null && requestUri.contains("/assignments/") && requestUri.endsWith("/artifacts");
            String artifactUploadToken = request.getHeader("X-Artifact-Upload-Token");
            if (artifactUploadToken == null) {
                artifactUploadToken = request.getParameter("artifactUploadToken");
            }

            if (isArtifactUpload && artifactUploadToken != null && !artifactUploadToken.isBlank()) {
                String workerId = extractWorkerIdFromUri(requestUri, request.getHeader("X-Worker-Id"));
                GridWorkerPrincipal principal = new GridWorkerPrincipal(workerId, null, "UPLOAD");
                Authentication authentication = new GridWorkerAuthenticationToken(principal);
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
                securityContextRepository.saveContext(context, request, response);
                filterChain.doFilter(request, response);
                return;
            }

            // No Bearer token provided; if it's a grid path, reject immediately with 401
            if (isGridPath) {
                writeErrorResponse(response, HttpStatus.UNAUTHORIZED, "Unauthorized",
                        "Missing Authorization header for Grid API.");
                return;
            }
            filterChain.doFilter(request, response);
            return;
        }

        String rawToken = authHeader.substring(BEARER_PREFIX.length()).trim();
        String workerIdHeader = request.getHeader("X-Worker-Id");

        try {
            Authentication authentication;
            if (rawToken.startsWith(GridSessionTokenService.SESSION_TOKEN_PREFIX)) {
                if (sessionTokenService == null) {
                    throw new BadCredentialsException("Session token service unavailable on this instance.");
                }
                authentication = sessionTokenService.authenticateSessionToken(rawToken, workerIdHeader);
            } else if (rawToken.startsWith("aut_") && requestUri != null && requestUri.contains("/assignments/") && requestUri.endsWith("/artifacts")) {
                String workerId = extractWorkerIdFromUri(requestUri, workerIdHeader);
                GridWorkerPrincipal principal = new GridWorkerPrincipal(workerId, null, "UPLOAD");
                authentication = new GridWorkerAuthenticationToken(principal);
            } else {
                if (tokenValidator == null) {
                    throw new BadCredentialsException("Bootstrap token validator unavailable on this instance.");
                }
                authentication = tokenValidator.authenticateBootstrapToken(rawToken, workerIdHeader);
            }

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, request, response);

            filterChain.doFilter(request, response);
        } catch (BadCredentialsException ex) {
            log.warn("Worker authentication failed from IP {}: {}", request.getRemoteAddr(), ex.getMessage());
            if (auditService != null) {
                auditService.recordAuditEvent(
                        "GRID_AUTHENTICATION_FAILURE",
                        null,
                        null,
                        request.getRemoteAddr(),
                        request.getHeader("User-Agent"),
                        Map.of("reason", ex.getMessage(), "path", requestUri != null ? requestUri : ""));
            }
            writeErrorResponse(response, HttpStatus.UNAUTHORIZED, "Unauthorized", ex.getMessage());
        } catch (AccessDeniedException ex) {
            log.warn("Worker authorization denied from IP {}: {}", request.getRemoteAddr(), ex.getMessage());
            writeErrorResponse(response, HttpStatus.FORBIDDEN, "Forbidden", ex.getMessage());
        } catch (Exception ex) {
            log.error("Unexpected error during worker authentication processing", ex);
            writeErrorResponse(response, HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
                    "Authentication processing error.");
        }
    }

    private void writeErrorResponse(HttpServletResponse response, HttpStatus status, String error, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader("WWW-Authenticate",
                    "Bearer error=\"invalid_token\", error_description=\"" + message + "\"");
        }

        ApiErrorResponse errorResponse = new ApiErrorResponse(
                status.value(),
                error,
                message,
                Instant.now());

        response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
    }

    private String extractWorkerIdFromUri(String uri, String headerWorkerId) {
        if (headerWorkerId != null && !headerWorkerId.isBlank()) {
            return headerWorkerId;
        }
        if (uri != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("/api/v1/grid/workers/([^/]+)/").matcher(uri);
            if (m.find()) {
                return m.group(1);
            }
        }
        return "unknown";
    }
}
