package eu.domibus.api.monitoring.domain;

/**
 * Status of a Quartz scheduler instance. Mirrors Quartz Scheduler lifecycle states.
 *
 * @author Breaz Ionut
 * @since 5.2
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
    /** Could not determine status due to error */
    ERROR
}
