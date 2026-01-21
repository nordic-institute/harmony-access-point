package eu.domibus.core.ebms3.sender.retry;

import eu.domibus.core.message.reliability.PartyStatusDao;
import eu.domibus.core.message.reliability.PartyStatusEntity;
import eu.domibus.core.monitoring.ConnectionMonitoringHelper;
import eu.domibus.core.property.DomibusPropertyResourceHelper;
import eu.domibus.messaging.XmlProcessingException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_MONITORING_CONNECTION_PARTY_ENABLED;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SMART_RETRY_ENABLED;
import static org.junit.jupiter.api.Assertions.*;

public class SmartRetryServiceIT extends eu.domibus.AbstractTomcatTestIT {

    @Autowired
    private SmartRetryService reliabilityService;

    @Autowired
    SmartRetryService smartRetryService;

    @Autowired
    private PartyStatusDao partyStatusDao;

    @Autowired
    DomibusPropertyResourceHelper domibusPropertyResourceHelper;

    @BeforeEach
    public void before() throws XmlProcessingException, IOException {
        uploadPMode(18001);
    }

    @AfterEach
    void tearDown() {
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_SMART_RETRY_ENABLED, true, "");
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_MONITORING_CONNECTION_PARTY_ENABLED, true, "");
    }

    @Test
    public void isPartyReachable() {
        String testedPartyName = "one";
        PartyStatusEntity success = createPartyStatus(testedPartyName, "SUCCESS");

        assertNotNull(partyStatusDao.findByName(testedPartyName));
        assertTrue(smartRetryService.isPartyReachable(testedPartyName));

        deleteParty(success);
    }

    @Test
    public void isPartyNotReachable() {
        String testedPartyName = "one";
        PartyStatusEntity error = createPartyStatus(testedPartyName, "ERROR");

        assertNotNull(partyStatusDao.findByName(testedPartyName));
        assertFalse(smartRetryService.isPartyReachable(testedPartyName));

        deleteParty(error);
    }

    @Test
    public void isPartyReachableFirstTime() {
        String testedPartyName = "one";

        assertNull(partyStatusDao.findByName(testedPartyName)); //does not exist
        assertTrue(smartRetryService.isPartyReachable(testedPartyName)); //assume it's reachable if status entry doesn't exist yet (optimistic retry)
    }

    @Test
    public void isSmartRetryEnabledForParty_true() {
        String testedPartyRed = "domibus-red";
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_MONITORING_CONNECTION_PARTY_ENABLED, true, ConnectionMonitoringHelper.ALL_PARTIES);
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_SMART_RETRY_ENABLED, true, testedPartyRed);

        assertTrue(reliabilityService.isSmartRetryEnabledForParty(testedPartyRed));
    }

    @Test
    public void isSmartRetryEnabledForParty_false_NoSmartRetry() {
        String testedPartyRed = "domibus-red";
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_SMART_RETRY_ENABLED, true, "");

        assertFalse(reliabilityService.isSmartRetryEnabledForParty(testedPartyRed));
    }

    @Test
    public void isSmartRetryEnabledForLongList() {
        String testedPartyRed = "domibus-red";
        String testedPartyBlue = "domibus-blue";
        String longListOfPartiesWithDuplicates = String.join(",", testedPartyRed, testedPartyBlue,
                testedPartyRed, testedPartyBlue,
                testedPartyRed, "", "", testedPartyBlue);
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_MONITORING_CONNECTION_PARTY_ENABLED, true, ConnectionMonitoringHelper.ALL_PARTIES);
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_SMART_RETRY_ENABLED, true, longListOfPartiesWithDuplicates);

        assertTrue(smartRetryService.isSmartRetryEnabledForParty(testedPartyRed));
        assertTrue(smartRetryService.isSmartRetryEnabledForParty(testedPartyBlue));
        assertFalse(smartRetryService.isSmartRetryEnabledForParty("random"));
    }

    private PartyStatusEntity createPartyStatus(String partyName, String status) {
        PartyStatusEntity partyStatusEntity = new PartyStatusEntity();
        partyStatusEntity.setPartyName(partyName);
        partyStatusEntity.setConnectivityStatus(status);
        partyStatusDao.create(partyStatusEntity);

        return partyStatusEntity;
    }

    private void deleteParty(PartyStatusEntity party){
        partyStatusDao.delete(party);
    }

}
