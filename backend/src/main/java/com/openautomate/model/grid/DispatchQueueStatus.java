package com.openautomate.model.grid;

/**
 * Lifecycle status of an item in the PostgreSQL execution dispatch queue.
 */
public enum DispatchQueueStatus {
    /** Task is waiting in queue for an eligible worker to claim it */
    QUEUED,

    /** Task has been atomically claimed by a worker, awaiting acknowledgment */
    CLAIMED,

    /** Task has been acknowledged by the worker and is actively executing */
    ASSIGNED,

    /** Task has completed execution successfully */
    COMPLETED,

    /** Task failed or was rejected and is awaiting exponential backoff visibility */
    RETRY_PENDING,

    /** Task exceeded maximum retry attempts (3) without successful completion */
    DEAD_LETTER,

    /** Task was cancelled before or during execution */
    CANCELLED
}

