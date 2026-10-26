package com.openautomate.dto.audit;

import java.util.List;

public record AuditPageResponse(
        List<SecurityAuditEventResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last
) {}
