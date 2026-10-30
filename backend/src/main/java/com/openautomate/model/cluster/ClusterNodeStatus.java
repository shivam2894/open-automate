package com.openautomate.model.cluster;

/**
 * Lifecycle status of a clustered OpenAutomate node instance.
 */
public enum ClusterNodeStatus {
    /**
     * Node is active and periodically publishing heartbeats.
     */
    ACTIVE,

    /**
     * Node is undergoing graceful shutdown and not accepting new tasks.
     */
    DRAINING,

    /**
     * Node has completed graceful shutdown.
     */
    TERMINATED,

    /**
     * Node missed heartbeats beyond recovery timeout and was marked dead.
     */
    DEAD
}

