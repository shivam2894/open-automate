package com.openautomate.dto.grid;

import java.time.Instant;

/**
 * Response body for execution task lease renewal.
 */
public class AssignmentHeartbeatResponseDto {

    private boolean renewed;
    private Instant newLeaseExpiresAt;
    private boolean cancellationRequested;

    public AssignmentHeartbeatResponseDto() {
    }

    public AssignmentHeartbeatResponseDto(boolean renewed, Instant newLeaseExpiresAt, boolean cancellationRequested) {
        this.renewed = renewed;
        this.newLeaseExpiresAt = newLeaseExpiresAt;
        this.cancellationRequested = cancellationRequested;
    }

    public boolean isRenewed() {
        return renewed;
    }

    public void setRenewed(boolean renewed) {
        this.renewed = renewed;
    }

    public Instant getNewLeaseExpiresAt() {
        return newLeaseExpiresAt;
    }

    public void setNewLeaseExpiresAt(Instant newLeaseExpiresAt) {
        this.newLeaseExpiresAt = newLeaseExpiresAt;
    }

    public boolean isCancellationRequested() {
        return cancellationRequested;
    }

    public void setCancellationRequested(boolean cancellationRequested) {
        this.cancellationRequested = cancellationRequested;
    }
}

