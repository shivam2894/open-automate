package com.openautomate.model.grid;

/**
 * Lifecycle status of a Distributed Grid Execution Worker.
 */
public enum WorkerStatus {
    /** Worker registered and awaiting initial heartbeat / assignment */
    REGISTERED,

    /** Worker is actively heartbeating and healthy, available for test execution */
    ONLINE,

    /** Worker is currently executing assignments at or near capacity */
    BUSY,

    /** Worker is draining active assignments and will not accept new executions */
    DRAINING,

    /** Worker has missed expected heartbeats and is deemed unresponsive */
    OFFLINE,

    /** Worker incarnation has deregistered or been superseded by a newer incarnation */
    TERMINATED
}

