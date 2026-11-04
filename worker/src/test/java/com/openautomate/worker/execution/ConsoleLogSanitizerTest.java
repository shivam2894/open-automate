package com.openautomate.worker.execution;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ConsoleLogSanitizerTest {

    @Test
    @DisplayName("Redacts Bearer authorization tokens in console logs")
    void testRedactBearerToken() {
        String log = "Auth header set: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.xyz.123";
        String sanitized = ConsoleLogSanitizer.sanitize(log);
        assertThat(sanitized).isEqualTo("Auth header set: Bearer [REDACTED]");
    }

    @Test
    @DisplayName("Redacts worker session tokens and upload tokens")
    void testRedactTokens() {
        String log = "Using owk_sess_9a8b7c6d5e4f and aut_upl_1122334455 for assignment";
        String sanitized = ConsoleLogSanitizer.sanitize(log);
        assertThat(sanitized).isEqualTo("Using owk_[REDACTED] and aut_[REDACTED] for assignment");
    }

    @Test
    @DisplayName("Redacts JSON passwords and secrets")
    void testRedactJsonSecrets() {
        String log = "Payload: {\"username\": \"admin\", \"password\": \"SuperSecret123!\", \"apiKey\": \"ak_9999\"}";
        String sanitized = ConsoleLogSanitizer.sanitize(log);
        assertThat(sanitized)
                .contains("\"username\": \"admin\"")
                .contains("\"password\": \"[REDACTED]\"")
                .contains("\"apiKey\": \"[REDACTED]\"");
    }

    @Test
    @DisplayName("Redacts query parameter secrets")
    void testRedactQueryParams() {
        String log = "Navigating to https://example.com/api?user=test&password=secretPassword&secret=abc";
        String sanitized = ConsoleLogSanitizer.sanitize(log);
        assertThat(sanitized).isEqualTo("Navigating to https://example.com/api?user=test&password=[REDACTED]&secret=[REDACTED]");
    }

    @Test
    @DisplayName("Truncates excessively long log lines")
    void testTruncateLongLine() {
        String longLog = "X".repeat(5000);
        String sanitized = ConsoleLogSanitizer.sanitize(longLog);
        assertThat(sanitized).hasSize(4096 + " ... [TRUNCATED]".length());
        assertThat(sanitized).endsWith("... [TRUNCATED]");
    }
}

