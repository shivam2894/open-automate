package com.openautomate.service.execution.assertion;

/**
 * Standardized comparison modes for Phase 7 assertion evaluation.
 */
public enum AssertionComparisonMode {
    EQUALS,
    CONTAINS,
    NOT_CONTAINS,
    MATCHES_REGEX,
    EXISTS,
    ABSENT,
    GREATER_THAN,
    LESS_THAN,
    AT_LEAST,
    AT_MOST;

    public static AssertionComparisonMode fromString(String modeStr, AssertionComparisonMode defaultMode) {
        if (modeStr == null || modeStr.isBlank()) {
            return defaultMode;
        }
        try {
            return AssertionComparisonMode.valueOf(modeStr.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return defaultMode;
        }
    }
}
