package eu.domibus.core.monitoring;

import eu.domibus.api.party.PartyService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.core.pmode.provider.PModeProvider;

import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.integration.junit5.JMockitExtension;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Arrays;
import java.util.List;

@ExtendWith(JMockitExtension.class)
public class ConnectionMonitoringHelperTest {

    @Tested
    ConnectionMonitoringHelper connectionMonitoringHelper;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    PartyService partyService;

    @Injectable
    PModeProvider pModeProvider;

    @Test
    public void transformToNewFormatTest() {
        String selfParty = "self";
        String partyId1 = "partyId1";
        String partyId2 = "partyId2";
        String enabledPair = "self>partyId1,self>partyId2";
        List<String> senderPartyIds = Arrays.asList(selfParty);
        List<String> destinationPartyIds = Arrays.asList(partyId1, partyId2);

        new Expectations() {{
            partyService.getGatewayPartyIdentifier();
            result = selfParty;

            partyService.getGatewayPartyIdentifiers();
            result = senderPartyIds;

            partyService.findPushToPartyNamesForTest();
            result = destinationPartyIds;
        }};

        String res = connectionMonitoringHelper.fixParties(Arrays.asList(partyId1, partyId2));
        Assertions.assertEquals(enabledPair, res);
    }

    /**
     * The party-list normalization writes around what the operator configured. When the property is
     * governed by an environment feed, the write funnel refuses with the typed lock exception: the
     * helper states the consequence (possibly stale monitoring entries) and continues, it neither
     * fails the caller nor retries.
     */
    @Test
    public void ensureCorrectValueForProperty_environmentLockedProperty_continuesOnTheConfiguredList() {
        String propertyName = "domibus.monitoring.connection.party.enabled";

        new Expectations() {{
            domibusPropertyProvider.getProperty(propertyName);
            result = "partyId1,partyId2";
            domibusPropertyProvider.getCommaSeparatedPropertyValues(propertyName);
            result = Arrays.asList("partyId1", "partyId2");
            partyService.getGatewayPartyIdentifier();
            result = "self";
            partyService.getGatewayPartyIdentifiers();
            result = Arrays.asList("self");
            partyService.findPushToPartyNamesForTest();
            result = Arrays.asList("partyId1", "partyId2");
            domibusPropertyProvider.setProperty(propertyName, "self>partyId1,self>partyId2");
            result = new HarmonyPropertyLockedException(propertyName, "OPERATOR", "HARMONY_MONITORED_PARTIES",
                    HarmonyPropertyLockedException.Reason.DECLARED, null);
            times = 1;
        }};

        Assertions.assertDoesNotThrow(() -> connectionMonitoringHelper.ensureCorrectValueForProperty(propertyName));
    }
}
