package eu.domibus.core.monitoring;

import eu.domibus.web.rest.ro.ConnectionMonitorRO;

import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;


/**
 * @author Ion Perpegel
 * @since 4.2
 */
public interface ConnectionMonitoringService {

    /**
     * Sends test messages to all monitored parties.
     *
     * @param shouldStop if returns true, stop looping through messages
     */
    void sendTestMessages(BooleanSupplier shouldStop);

    /**
     * Retrieves the last known connection status for the given parties.
     *
     * @param senderPartyId
     * @param partyIds The party identifier array
     * @return Details about the connection status of the given parties.
     */
    Map<String, ConnectionMonitorRO> getConnectionStatus(String senderPartyId, List<String> partyIds);

    void sendTestMessageToMyself(BooleanSupplier shouldStop);

    void deleteReceivedTestMessageHistory(BooleanSupplier shouldStop);
}
