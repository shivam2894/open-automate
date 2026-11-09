package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Enforces an absolute maximum lifetime for HTTP sessions (12 hours).
 * Even if a session remains active (preventing idle timeout), it will be
 * invalidated
 * once the 12-hour ceiling is reached.
 */
@Component
public class SessionLifetimeFilter extends OncePerRequestFilter {

    public static final String SESSION_CREATED_AT_ATTR = "SESSION_CREATED_AT";
    public static final long MAX_ABSOLUTE_LIFETIME_MS = 12L * 60 * 60 * 1000; // 12 hours

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        HttpSession session = request.getSession(false);
        if (session != null) {
            Object createdAtObj = session.getAttribute(SESSION_CREATED_AT_ATTR);
            if (createdAtObj instanceof Long createdAt) {
                long age = Instant.now().toEpochMilli() - createdAt;
                if (age > MAX_ABSOLUTE_LIFETIME_MS) {
                    session.invalidate();
                    SecurityContextHolder.clearContext();

                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);

                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("timestamp", Instant.now().toString());
                    body.put("status", HttpServletResponse.SC_UNAUTHORIZED);
                    body.put("error", "Unauthorized");
                    body.put("code", "SESSION_LIFETIME_EXPIRED");
                    body.put("message",
                            "Session has expired due to 12-hour absolute lifetime limit. Please log in again.");
                    body.put("path", request.getRequestURI());

                    objectMapper.writeValue(response.getOutputStream(), body);
                    return;
                }
            }
        }

        filterChain.doFilter(request, response);
    }
}
