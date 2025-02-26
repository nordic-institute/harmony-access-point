package eu.domibus.core.message.test;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.core.message.dictionary.PartyIdDao;
import eu.domibus.core.message.testservice.TestService;
import eu.domibus.core.message.testservice.TestServiceException;
import eu.domibus.messaging.MessagingProcessingException;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.web.rest.ro.TestServiceMessageInfoRO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class TestServiceIT extends AbstractTomcatTestIT {

    @Autowired
    private TestService testService;

    @Autowired
    PartyIdDao partyIdDao;

    @BeforeEach
    public void before() throws XmlProcessingException, IOException, SQLException {
//        Server.createWebServer("-web", "-webAllowOthers", "-webPort", "8082").start();
        uploadPMode();
    }

    @Test
    public void submitTest() throws MessagingProcessingException, IOException, SQLException {

        String pModePartyType = "urn:oasis:names:tc:ebcore:partyid-type:unregistered";
        String anotherPartyType = "urn:oasis:names:tc:ebcore:partyid-type:eudamed";
        String senderParty = "domibus-blue";
        String receiverParty = "domibus-red";

        partyIdDao.findOrCreateParty(senderParty, pModePartyType);
        partyIdDao.findOrCreateParty(receiverParty, pModePartyType);
        partyIdDao.findOrCreateParty(senderParty, anotherPartyType);
        partyIdDao.findOrCreateParty(receiverParty, anotherPartyType);

        testService.submitTest(senderParty, receiverParty);

        TestServiceMessageInfoRO res = testService.getLastTestSentWithErrors(senderParty, receiverParty);
        assertNotNull(res);
        assertNull(res.getErrorInfo());

        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("partyIdType name=\"partyTypeUrn\" value=\"urn:oasis:names:tc:ebcore:partyid-type:unregistered\"",
                "partyIdType name=\"partyTypeUrn\" value=\"urn:oasis:names:tc:ebcore:partyid-type:eudamed\"");
        uploadPMode(SERVICE_PORT, toReplace);

        assertThrows(TestServiceException.class, () -> testService.getLastTestSentWithErrors(senderParty, receiverParty));
    }
}
