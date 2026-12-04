package com.openautomate.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Strict WebSocket handshake origin policy (Stage 7B / F7-03).
 * Rejects wildcards, malformed URIs, non-HTTP(S) schemes, and paths/queries/fragments.
 * Fails closed in production if no valid explicit origins are configured.
 */
public final class WebSocketOriginPolicy {

    public static final List<String> DEFAULT_DEV_ORIGINS = List.of(
            "http://localhost:5173",
            "http://127.0.0.1:5173",
            "http://localhost:5174",
            "http://127.0.0.1:5174",
            "http://localhost:5175",
            "http://127.0.0.1:5175",
            "http://localhost:3000",
            "http://127.0.0.1:3000"
    );

    private WebSocketOriginPolicy() {
    }

    public static List<String> resolveAllowedOrigins(String rawConfiguredOrigins, boolean isProdProfile) {
        Set<String> resolved = new LinkedHashSet<>();

        if (rawConfiguredOrigins != null && !rawConfiguredOrigins.isBlank()) {
            Arrays.stream(rawConfiguredOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(WebSocketOriginPolicy::validateAndNormalizeOrigin)
                    .forEach(resolved::add);
        }

        if (!isProdProfile) {
            resolved.addAll(DEFAULT_DEV_ORIGINS);
        }

        if (isProdProfile && resolved.isEmpty()) {
            throw new IllegalStateException(
                    "Production WebSocket origin allowlist is empty. Configure openautomate.websocket.allowed-origins "
                            + "(or OPENAUTOMATE_WEBSOCKET_ALLOWED_ORIGINS / OPENAUTOMATE_CORS_ALLOWED_ORIGINS) with explicit HTTPS origin(s)."
            );
        }

        return List.copyOf(resolved);
    }

    public static String validateAndNormalizeOrigin(String rawOrigin) {
        if (rawOrigin == null || rawOrigin.isBlank()) {
            throw new IllegalArgumentException("WebSocket origin must not be blank");
        }
        String trimmed = rawOrigin.trim();
        if (trimmed.contains("*")) {
            throw new IllegalArgumentException("Wildcard WebSocket origins are not permitted: " + trimmed);
        }

        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("Malformed WebSocket origin: " + trimmed, ex);
        }

        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : null;
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("WebSocket origin must use http or https scheme: " + trimmed);
        }
        if (uri.getHost() == null || uri.getHost().isBlank() || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("WebSocket origin must specify a valid host without userinfo: " + trimmed);
        }
        if ((uri.getRawPath() != null && !uri.getRawPath().isEmpty())
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("WebSocket origin must not include path, query, or fragment: " + trimmed);
        }

        String host = uri.getHost().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        return port == -1 ? scheme + "://" + host : scheme + "://" + host + ":" + port;
    }

    public static boolean isOriginAllowed(String candidateOrigin, List<String> allowedOrigins) {
        if (candidateOrigin == null || candidateOrigin.isBlank() || allowedOrigins == null || allowedOrigins.isEmpty()) {
            return false;
        }
        try {
            String normalized = validateAndNormalizeOrigin(candidateOrigin);
            return allowedOrigins.contains(normalized);
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
