package com.openautomate.worker.execution;

import java.util.regex.Pattern;

/**
 * Sanitizes browser console logs before transmission to the Control Plane.
 * Redacts secrets, authentication tokens, passwords, and sensitive query/JSON parameters.
 */
public class ConsoleLogSanitizer {

    private static final Pattern BEARER_PATTERN = Pattern.compile("Bearer\\s+[A-Za-z0-9_\\-\\.]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern WORKER_TOKEN_PATTERN = Pattern.compile("\\b(owk_[A-Za-z0-9_\\-]+)\\b");
    private static final Pattern UPLOAD_TOKEN_PATTERN = Pattern.compile("\\b(aut_[A-Za-z0-9_\\-]+)\\b");
    private static final Pattern JSON_SECRET_PATTERN = Pattern.compile(
            "\"(password|secret|token|apiKey|api_key|clientSecret|client_secret)\"\\s*:\\s*\"[^\"]*\"",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern QUERY_PARAM_SECRET_PATTERN = Pattern.compile(
            "([?&](?:password|secret|token|apiKey|api_key)=)[^&\\s]+",
            Pattern.CASE_INSENSITIVE
    );

    private static final int MAX_LINE_LENGTH = 4096;

    private ConsoleLogSanitizer() {
    }

    /**
     * Sanitizes a single console log line, replacing recognized sensitive tokens and patterns with redaction placeholders.
     * Truncates excessively long individual log lines to prevent log injection or denial-of-service.
     */
    public static String sanitize(String message) {
        if (message == null || message.isBlank()) {
            return message;
        }

        String result = message;
        if (result.length() > MAX_LINE_LENGTH) {
            result = result.substring(0, MAX_LINE_LENGTH) + " ... [TRUNCATED]";
        }

        result = BEARER_PATTERN.matcher(result).replaceAll("Bearer [REDACTED]");
        result = WORKER_TOKEN_PATTERN.matcher(result).replaceAll("owk_[REDACTED]");
        result = UPLOAD_TOKEN_PATTERN.matcher(result).replaceAll("aut_[REDACTED]");
        result = JSON_SECRET_PATTERN.matcher(result).replaceAll("\"$1\": \"[REDACTED]\"");
        result = QUERY_PARAM_SECRET_PATTERN.matcher(result).replaceAll("$1[REDACTED]");

        return result;
    }
}

