package com.openautomate.model.schedule;

/**
 * Defines recovery policy for overdue schedule occurrences discovered upon server restart or downtime.
 */
public enum MisfirePolicy {
    /**
     * Discard all missed intervals; advance next_run_at directly to the next future cron interval.
     */
    IGNORE,

    /**
     * Trigger exactly one catch-up execution representing the earliest missed occurrence,
     * and advance next_run_at directly to the next future cron interval.
     */
    FIRE_ONCE_ON_RESTART,

    /**
     * Sequentially execute each missed interval in chronological order, clamped to safety ceiling of 5.
     */
    FIRE_ALL_MISSED
}
