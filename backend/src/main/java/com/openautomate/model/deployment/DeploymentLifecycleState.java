package com.openautomate.model.deployment;

/**
 * Authoritative lifecycle state enum for OpenAutomate execution worker grid capacity.
 * Maps directly to Prometheus enum gauge `openautomate_worker_grid_capacity_state`.
 */
public enum DeploymentLifecycleState {
    UNPROVISIONED(0),
    ACTIVE(1),
    DRAINING(2),
    DECOMMISSIONED(3);

    private final int stateCode;

    DeploymentLifecycleState(int stateCode) {
        this.stateCode = stateCode;
    }

    public int getStateCode() {
        return stateCode;
    }

    public static DeploymentLifecycleState fromStateCode(int code) {
        for (DeploymentLifecycleState state : values()) {
            if (state.stateCode == code) {
                return state;
            }
        }
        throw new IllegalArgumentException("Unknown DeploymentLifecycleState code: " + code);
    }
}

