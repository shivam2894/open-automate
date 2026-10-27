package com.openautomate.dto.log;

/**
 * Summary metrics of matching log events across severities.
 */
public record LogSummaryDto(
        long totalMatches,
        long errorCount,
        long warnCount,
        long infoCount,
        long debugCount,
        long traceCount
) {}
