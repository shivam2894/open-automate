package com.openautomate.dto.admin;

import java.util.List;

public record AdminProjectPageResponse(
        List<AdminProjectSummaryResponse> content,
        long totalElements,
        int totalPages,
        int pageNumber,
        int pageSize
) {}
