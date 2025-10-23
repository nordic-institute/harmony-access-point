package eu.domibus.api.monitoring.domain;

/**
 * Stores Monitoring Service Status
 *
 * @author Soumya Chandran (azhikso)
 * @since 4.2
 */
public enum MonitoringStatus {

    /**
     * Domibus DB, JMS Broker are Up and accessible.
     */
    NORMAL,

    /**
     * To notify the ERROR status of Domibus DB/ JMS Broker.
     */
    ERROR,

    /**
     * A trigger with states BLOCKED in the Quartz code means that the job is currently executing.
     * There is no EXECUTING status in Quartz code.
     * The trigger appears in QRTZ_FIRED_TRIGGERS as BLOCKED in a clustered environment and EXECUTING in a non-clustered environment.
     */
    BLOCKED
}
