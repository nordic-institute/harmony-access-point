package eu.domibus.api.monitoring;

import eu.domibus.api.monitoring.domain.MonitoringInfo;

import java.util.List;

/**
 * All Operations related to monitoring
 *
 * @author Soumya Chandran (azhikso)
 * @since 4.2
 */
public interface DomibusMonitoringService {
    String DB_STATUS_FILTER = "db";

    String JMS_STATUS_FILTER = "jmsBroker";

    // Existing filter kept for backward compatibility
    String QUARTZ_STATUS_FILTER = "quartzTrigger";
    // New simplified filter expected by ext endpoint
    String QUARTZ_STATUS_FILTER_SIMPLE = "quartz";

    String dbAccess = "Database";

    String jmsAccess = "JMSBroker";

    String PULL = "pull";

    MonitoringInfo getMonitoringDetails(List<String> filters);

}
