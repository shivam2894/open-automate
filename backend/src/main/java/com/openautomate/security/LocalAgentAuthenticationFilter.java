package com.openautomate.security;

import com.openautomate.dto.ApiErrorResponse;
import com.openautomate.service.localagent.LocalAgentAuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;

/**
 * Stateless authentication filter for Personal Local Agent endpoints:
 * - /api/v1/local-agents/auth/session (Bearer oat_pa_...)
 * - /api/v1/local-agents/runtime/** (Bearer owk_sess_... scoped to PERSONAL_AGENT)
 */
@Component
public class LocalAgentAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String SESSION_EXCHANGE_PATH = "/api/v1/local-agents/auth/session";
    private static final String RUNTIME_PREFIX = "/api/v1/local-agents/runtime/";

    private final LocalAgentAuthService authService;
    private final ObjectMapper objectMapper;

    @Autowired
    public LocalAgentAuthenticationFilter(
            @Lazy @Autowired(required = false) LocalAgentAuthService authService,
            @Autowired(required = false) ObjectMapper objectMapper) {
        this.authService = authService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String uri = request.getRequestURI();
        boolean isSessionExchange = SESSION_EXCHANGE_PATH.equals(uri);
        boolean isRuntimePath = uri != null && uri.startsWith(RUNTIME_PREFIX);
        boolean isCancelAckPath = isRuntimePath && "POST".equalsIgnoreCase(request.getMethod())
                && uri.endsWith("/cancel-ack");
        String cancelAckToken = request.getHeader("X-Cancel-Ack-Token");
        String authHeader = request.getHeader("Authorization");
        boolean isAgentCredential = authHeader != null && authHeader.startsWith(BEARER_PREFIX)
                && authHeader.substring(BEARER_PREFIX.length()).trim()
                        .startsWith(LocalAgentAuthService.AGENT_CREDENTIAL_PREFIX);

        if (!isSessionExchange && !isRuntimePath && !isAgentCredential) {
            filterChain.doFilter(request, response);
            return;
        }

        if (authService == null) {
            filterChain.doFilter(request, response);
            return;
        }

        Authentication existingAuth = SecurityContextHolder.getContext().getAuthentication();
        if (existingAuth != null && existingAuth.isAuthenticated()
                && !(existingAuth instanceof org.springframework.security.authentication.AnonymousAuthenticationToken)) {
            filterChain.doFilter(request, response);
            return;
        }

        boolean hasBearer = authHeader != null && authHeader.startsWith(BEARER_PREFIX);
        boolean hasCancelAckToken = isCancelAckPath && cancelAckToken != null && !cancelAckToken.isBlank();

        if (!hasBearer && !hasCancelAckToken) {
            writeUnauthorized(response, "Missing Bearer authorization for Personal Agent endpoint");
            return;
        }

        try {
            Authentication auth;
            if (isSessionExchange) {
                String rawToken = authHeader.substring(BEARER_PREFIX.length()).trim();
                auth = authService.authenticateLongLivedCredential(rawToken, request.getHeader("X-Worker-Id"));
            } else if (isRuntimePath) {
                if (hasBearer) {
                    String rawToken = authHeader.substring(BEARER_PREFIX.length()).trim();
                    try {
                        auth = authService.authenticateSessionToken(
                                rawToken,
                                request.getHeader("X-Worker-Id"),
                                request.getHeader("X-Worker-Incarnation-Id"));
                    } catch (BadCredentialsException sessionEx) {
                        if (!hasCancelAckToken) {
                            throw sessionEx;
                        }
                        auth = authService.authenticateCancelAckToken(
                                cancelAckToken.trim(),
                                extractWorkerIdFromRuntimeUri(uri),
                                extractAssignmentIdFromRuntimeUri(uri),
                                request.getHeader("X-Worker-Incarnation-Id"));
                    }
                } else {
                    auth = authService.authenticateCancelAckToken(
                            cancelAckToken.trim(),
                            extractWorkerIdFromRuntimeUri(uri),
                            extractAssignmentIdFromRuntimeUri(uri),
                            request.getHeader("X-Worker-Incarnation-Id"));
                }
            } else {
                String rawToken = authHeader.substring(BEARER_PREFIX.length()).trim();
                // oat_pa_ presented outside /auth/session: authenticate as ROLE_PERSONAL_AGENT
                // so Spring Security denies access to /api/v1/grid/** or user endpoints with 403.
                auth = authService.authenticateLongLivedCredential(rawToken, request.getHeader("X-Worker-Id"));
            }

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(auth);
            SecurityContextHolder.setContext(context);
            filterChain.doFilter(request, response);
        } catch (BadCredentialsException ex) {
            SecurityContextHolder.clearContext();
            writeUnauthorized(response, ex.getMessage());
        }
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiErrorResponse error = new ApiErrorResponse(
                HttpStatus.UNAUTHORIZED.value(),
                "Unauthorized",
                message,
                Instant.now());
        response.getWriter().write(objectMapper.writeValueAsString(error));
    }

    private String extractWorkerIdFromRuntimeUri(String uri) {
        if (uri == null || !uri.startsWith(RUNTIME_PREFIX)) {
            return null;
        }
        String rest = uri.substring(RUNTIME_PREFIX.length());
        int slash = rest.indexOf('/');
        return slash > 0 ? rest.substring(0, slash) : null;
    }

    private String extractAssignmentIdFromRuntimeUri(String uri) {
        if (uri == null || !uri.startsWith(RUNTIME_PREFIX)) {
            return null;
        }
        String[] parts = uri.substring(RUNTIME_PREFIX.length()).split("/");
        // {workerId}/assignments/{assignmentId}/cancel-ack
        if (parts.length >= 4 && "assignments".equals(parts[1]) && "cancel-ack".equals(parts[3])) {
            return parts[2];
        }
        return null;
    }
}
