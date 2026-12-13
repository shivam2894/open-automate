package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.ApiErrorResponse;
import com.openautomate.service.ApiTokenService;
import com.openautomate.service.auth.SecurityAuditService;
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
 * Filter authenticating incoming Bearer API tokens (Service Account and Personal Access Tokens).
 * Operates statelessly: zero session creation, zero cookie dependencies, constant-time verification.
 */
@org.springframework.stereotype.Component
public class ApiTokenAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ApiTokenAuthenticationFilter.class);
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String TOKEN_PREFIX = "oat_";

    private final ApiTokenService apiTokenService;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper;
    private final SecurityContextRepository securityContextRepository =
            new DelegatingSecurityContextRepository(
                    new RequestAttributeSecurityContextRepository(),
                    new HttpSessionSecurityContextRepository()
            );

    public ApiTokenAuthenticationFilter(
            @org.springframework.context.annotation.Lazy ApiTokenService apiTokenService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) SecurityAuditService auditService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ObjectMapper objectMapper) {
        this.apiTokenService = apiTokenService;
        this.auditService = auditService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String rawToken = authHeader.substring(BEARER_PREFIX.length()).trim();
        if (!rawToken.startsWith(TOKEN_PREFIX) || rawToken.startsWith("oat_pa_")) {
            // Not a Service Account oat_ token (e.g., Personal Agent oat_pa_ is handled by LocalAgentAuthenticationFilter)
            filterChain.doFilter(request, response);
            return;
        }

        try {
            Authentication authentication = apiTokenService.authenticateRawToken(rawToken);
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, request, response);

            filterChain.doFilter(request, response);
        } catch (BadCredentialsException ex) {
            log.warn("Machine token authentication failed from IP {}: {}", request.getRemoteAddr(), ex.getMessage());
            if (auditService != null) {
                auditService.recordAuditEvent(
                        "AUTHENTICATION_FAILURE",
                        null,
                        null,
                        request.getRemoteAddr(),
                        request.getHeader("User-Agent"),
                        Map.of("reason", ex.getMessage(), "path", request.getRequestURI())
                );
            }
            writeErrorResponse(response, HttpStatus.UNAUTHORIZED, "Unauthorized", ex.getMessage());
        } catch (AccessDeniedException ex) {
            log.warn("Machine token authorization denied from IP {}: {}", request.getRemoteAddr(), ex.getMessage());
            writeErrorResponse(response, HttpStatus.FORBIDDEN, "Forbidden", ex.getMessage());
        } catch (Exception ex) {
            log.error("Unexpected error during API token authentication", ex);
            writeErrorResponse(response, HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error", "Authentication processing error");
        }
    }

    private void writeErrorResponse(HttpServletResponse response, HttpStatus status, String error, String message)
            throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader("WWW-Authenticate", "Bearer error=\"invalid_token\", error_description=\"" + message + "\"");
        }

        ApiErrorResponse errorResponse = new ApiErrorResponse(
                status.value(),
                error,
                message,
                Instant.now()
        );

        response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
    }
}
