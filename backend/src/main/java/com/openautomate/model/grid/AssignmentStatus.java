package com.openautomate.model.grid;

/**
 * Status of a specific dispatch attempt in the execution worker assignments ledger.
 */
public enum AssignmentStatus {
    /** Assignment has been created and dispatched to the worker */
    ASSIGNED,

    /** Assignment has been acknowledged by the worker and is in progress */
    RUNNING,

    /** Assignment was completed successfully by the worker */
    COMPLETED,

    /** Assignment failed due to an error, timeout, or worker rejection */
    FAILED,

    /** Assignment was superseded by a newer claim generation and fenced */
    FENCED,

    /** Assignment was cancelled by a user or suite abort */
    CANCELLED
}

