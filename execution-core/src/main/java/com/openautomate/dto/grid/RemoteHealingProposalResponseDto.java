package com.openautomate.dto.grid;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.UUID;

/**
 * Control Plane response for remote Self-Healing proposal publication.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RemoteHealingProposalResponseDto {

    private boolean published;
    private UUID proposalId;
    private String status;
    private String errorMessage;

    public RemoteHealingProposalResponseDto() {
    }

    public RemoteHealingProposalResponseDto(boolean published, UUID proposalId, String status, String errorMessage) {
        this.published = published;
        this.proposalId = proposalId;
        this.status = status;
        this.errorMessage = errorMessage;
    }

    public boolean isPublished() { return published; }
    public void setPublished(boolean published) { this.published = published; }
    public UUID getProposalId() { return proposalId; }
    public void setProposalId(UUID proposalId) { this.proposalId = proposalId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
}
