package eu.domibus.ext.domain.monitoring;

import java.io.Serializable;

/**
 * Status of a Quartz scheduler instance in EXT model. Mirrors API SchedulerStatus values.
 *
 * @author Breaz Ionut
 * @since 5.2
 */
public enum SchedulerStatusDTO implements Serializable {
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
