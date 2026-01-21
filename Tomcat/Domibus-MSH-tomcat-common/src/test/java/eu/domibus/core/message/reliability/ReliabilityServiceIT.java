package eu.domibus.core.message.reliability;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.core.ebms3.sender.retry.SmartRetryService;
import eu.domibus.core.property.DomibusPropertyResourceHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.domibus.messaging.XmlProcessingException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SMART_RETRY_ENABLED;
import static org.junit.jupiter.api.Assertions.*;

@Disabled
public class ReliabilityServiceIT extends AbstractTomcatTestIT {

    private final static DomibusLogger LOG = DomibusLoggerFactory.getLogger(ReliabilityServiceIT.class);

    @Autowired
    private ReliabilityService reliabilityService;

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
    public void isSmartRetryEnabledForParty() {
        String testedPartyRed = "domibus-red";
        String testedPartyBlue = "domibus-blue";
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_SMART_RETRY_ENABLED, true, testedPartyRed);

        assertTrue(smartRetryService.isSmartRetryEnabledForParty(testedPartyRed));
        assertFalse(smartRetryService.isSmartRetryEnabledForParty(testedPartyBlue));
    }

    @Test
    public void isSmartRetryEnabledForLongList() {
        String testedPartyRed = "domibus-red";
        String testedPartyBlue = "domibus-blue";
        String longListOfPartiesWithDuplicates = String.join(",", testedPartyRed, testedPartyBlue,
                testedPartyRed, testedPartyBlue,
                testedPartyRed, "", "", testedPartyBlue);
        domibusPropertyResourceHelper.setPropertyValue(DOMIBUS_SMART_RETRY_ENABLED, true, longListOfPartiesWithDuplicates.toString());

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
