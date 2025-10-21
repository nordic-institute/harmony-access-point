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
     * For Quartz, a trigger with state BLOCKED means that job is currently executing.
     */
    BLOCKED

}
