package com.openautomate.dto.log;

import java.util.List;

/**
 * Paginated response containing filtered log entries, summary metrics, activity histogram,
 * and historical scan truncation status.
 */
public record LogPageResponse(
        List<LogEntryDto> content,
        int page,
        int size,
        long totalMatches,
        boolean hasMore,
        LogSummaryDto summary,
        List<LogHistogramBucketDto> histogram,
        boolean scanTruncated,
        int filesSearched,
        int archivesSearched
) {
    public LogPageResponse(List<LogEntryDto> content, int page, int size, long totalMatches,
                           boolean hasMore, LogSummaryDto summary, List<LogHistogramBucketDto> histogram,
                           boolean scanTruncated) {
        this(content, page, size, totalMatches, hasMore, summary, histogram, scanTruncated, 0, 0);
    }

    public LogPageResponse(List<LogEntryDto> content, int page, int size, long totalMatches,
                           boolean hasMore, LogSummaryDto summary, List<LogHistogramBucketDto> histogram) {
        this(content, page, size, totalMatches, hasMore, summary, histogram, false, 0, 0);
    }
}
