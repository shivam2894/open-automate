package com.openautomate.dto.healing;

import jakarta.validation.constraints.Size;

public class ResolveHealingProposalRequest {

    private Long expectedVersion;

    @Size(max = 512)
    private String reason;

    private boolean promoteToPrimary = false;

    public Long getExpectedVersion() { return expectedVersion; }
    public void setExpectedVersion(Long expectedVersion) { this.expectedVersion = expectedVersion; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public boolean isPromoteToPrimary() { return promoteToPrimary; }
    public void setPromoteToPrimary(boolean promoteToPrimary) { this.promoteToPrimary = promoteToPrimary; }
}
