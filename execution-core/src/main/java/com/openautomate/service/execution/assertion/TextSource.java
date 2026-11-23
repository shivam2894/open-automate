package com.openautomate.service.execution.assertion;

/**
 * Text extraction sources for VERIFY_TEXT assertions.
 */
public enum TextSource {
    INNER_TEXT,
    TEXT_CONTENT;

    public static TextSource fromString(String sourceStr, TextSource defaultSource) {
        if (sourceStr == null || sourceStr.isBlank()) {
            return defaultSource;
        }
        try {
            return TextSource.valueOf(sourceStr.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return defaultSource;
        }
    }
}
