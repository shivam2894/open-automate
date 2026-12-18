package com.openautomate.dto.healing;

public record HealingProposalSummaryResponse(
        long total,
        long pendingApproval,
        long gitApplied,
        long approved,
        long rejected,
        long expired,
        long superseded,
        long affectedObjects
) {}
