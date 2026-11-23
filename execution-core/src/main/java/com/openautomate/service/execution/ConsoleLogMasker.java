package com.openautomate.service.execution;

import java.util.regex.Pattern;

/**
 * Redacts secrets, authentication tokens, credentials, and sensitive parameters
 * from captured browser console messages and location strings before buffering or serialization.
 * Adheres to Phase 10 Canonical Contract §6.4.
 */
public final class ConsoleLogMasker {

    private static final Pattern BEARER_PATTERN = Pattern.compile(
            "Bearer\\s+[A-Za-z0-9\\-\\._~\\+\\/]+=*",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern QUERY_PARAM_PATTERN = Pattern.compile(
            "(?i)(password|token|secret|key|api_key|apiKey|access_token|accessToken)=([^&\\s]+)"
    );

    private static final Pattern JSON_SECRET_PATTERN = Pattern.compile(
            "\"(?i)([a-zA-Z0-9_-]*(?:password|secret|token|apiKey|api_key|accessToken|access_token|clientSecret|client_secret)[a-zA-Z0-9_-]*)\"\\s*:\\s*\"[^\"]*\""
    );

    private static final Pattern WORKER_TOKEN_PATTERN = Pattern.compile(
            "\\b(owk_[A-Za-z0-9_\\-]+)\\b"
    );

    private static final Pattern UPLOAD_TOKEN_PATTERN = Pattern.compile(
            "\\b(aut_[A-Za-z0-9_\\-]+)\\b"
    );

    public static final int MAX_LINE_LENGTH = 4096;

    private ConsoleLogMasker() {
    }

    /**
     * Sanitizes a console message or location string, replacing recognized sensitive
     * credentials and tokens with the canonical [MASKED] placeholder.
     *
     * @param input the raw text or location
     * @return the sanitized string, or null if input was null
     */
    public static String mask(String input) {
        if (input == null) {
            return null;
        }
        if (input.isBlank()) {
            return input;
        }

        String result = input;
        if (result.length() > MAX_LINE_LENGTH) {
            result = result.substring(0, MAX_LINE_LENGTH) + " ... [TRUNCATED]";
        }

        result = BEARER_PATTERN.matcher(result).replaceAll("Bearer [MASKED]");
        result = WORKER_TOKEN_PATTERN.matcher(result).replaceAll("owk_[MASKED]");
        result = UPLOAD_TOKEN_PATTERN.matcher(result).replaceAll("aut_[MASKED]");
        result = QUERY_PARAM_PATTERN.matcher(result).replaceAll("$1=[MASKED]");
        result = JSON_SECRET_PATTERN.matcher(result).replaceAll("\"$1\": \"[MASKED]\"");

        return result;
    }
}
