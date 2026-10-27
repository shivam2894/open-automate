package com.openautomate.dto.log;

import java.time.Instant;

/**
 * Time bucket for log activity visualization histogram.
 */
public record LogHistogramBucketDto(
        Instant bucketStart,
        Instant bucketEnd,
        long total,
        long error,
        long warn,
        long info,
        long debug,
        long trace
) {}
