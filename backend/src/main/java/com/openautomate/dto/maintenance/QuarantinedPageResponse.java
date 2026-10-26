package com.openautomate.dto.maintenance;

import java.util.List;

/**
 * Paginated response wrapper for quarantined directory inventory queries.
 */
public record QuarantinedPageResponse(
        List<QuarantinedDirectoryInfo> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last
) {}
