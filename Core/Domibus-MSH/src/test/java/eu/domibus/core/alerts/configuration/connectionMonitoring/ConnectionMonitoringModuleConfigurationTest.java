package eu.domibus.core.alerts.configuration.connectionMonitoring;

import eu.domibus.api.model.MessageStatus;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static eu.domibus.core.monitoring.ConnectionMonitoringHelper.ALL_PARTIES;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class ConnectionMonitoringModuleConfigurationTest {

    @Test
    public void shouldGenerateAlertTest() {
        String partyA = "partyA";
        String partyB = "partyB";
        String partyC = "partyC";

        ConnectionMonitoringModuleConfiguration configuration = new ConnectionMonitoringModuleConfiguration();
        configuration.setEnabledParties(Arrays.asList(partyA + ">" + partyB, partyA + ">" + partyC));
        configuration.setActive(true);

        assertEquals(true, configuration.shouldGenerateAlert(MessageStatus.SEND_FAILURE, partyA, partyB));
        assertEquals(false, configuration.shouldGenerateAlert(MessageStatus.SEND_FAILURE, partyB, partyC));
        assertEquals(false, configuration.shouldGenerateAlert(MessageStatus.ACKNOWLEDGED, partyA, partyB));

        configuration.setEnabledParties(Arrays.asList(ALL_PARTIES));

        assertEquals(true, configuration.shouldGenerateAlert(MessageStatus.SEND_FAILURE, partyA, partyB));
        assertEquals(true, configuration.shouldGenerateAlert(MessageStatus.SEND_FAILURE, partyB, partyC));
    }
}
