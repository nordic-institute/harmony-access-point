package eu.domibus.api.monitoring.domain;

/**
 * Status of a Quartz scheduler instance. Mirrors Quartz Scheduler lifecycle states.
 */
public enum SchedulerStatus {
    /** Scheduler has been started and is running */
    STARTED,
    /** Scheduler is in standby mode */
    STAND_BY,
    /** Scheduler has been shut down */
    SHUT_DOWN,
    /** Scheduler was not started yet */
    NOT_STARTED,
    /** Could not determine due to error */
    ERROR
}
