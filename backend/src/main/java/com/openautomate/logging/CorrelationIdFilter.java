package com.openautomate.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Enterprise Correlation ID Filter (Phase 1).
 *
 * Intercepts incoming HTTP requests, extracts or generates a sanitized
 * correlation ID, stores it in the Log4j 2 thread context for structured logging,
 * attaches it to the HTTP response header (X-Correlation-ID), and guarantees
 * thread-local cleanup in a finally block.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    public static final String REQUEST_ID_HEADER = "X-Request-ID";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String incomingId = request.getHeader(CORRELATION_ID_HEADER);
        if (incomingId == null || incomingId.isBlank()) {
            incomingId = request.getHeader(REQUEST_ID_HEADER);
        }

        String correlationId = LoggingContext.sanitizeCorrelationId(incomingId);
        LoggingContext.setCorrelationId(correlationId);

        // Echo back in response header for client traceability
        response.setHeader(CORRELATION_ID_HEADER, correlationId);

        try {
            filterChain.doFilter(request, response);
        } finally {
            LoggingContext.clear();
        }
    }
}
