package eu.domibus.core.pmode.provider;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.model.DynamicDiscoveryValueSource;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.common.model.configuration.Party;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.party.PartyResponseRo;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.test.common.MessageTestUtility;
import eu.domibus.web.rest.PModeResource;
import eu.domibus.web.rest.PartyResource;
import eu.domibus.web.rest.ro.PartyFilterRequestRO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY;
import static org.junit.jupiter.api.Assertions.*;


public class DynamicDiscoveryPModeProviderTestIT extends AbstractTomcatTestIT {

    @Autowired
    private DomainContextProvider domainContextProvider;

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    @Autowired
    private PModeProvider pmodeProvider;

    @Autowired
    private PModeResource adminGui;

    @Autowired
    private PartyResource partyResource;

    final private MessageTestUtility messageTestUtility = new MessageTestUtility();

    @BeforeEach
    public void setUp() throws Exception {
        domibusPropertyProvider.setProperty(domainContextProvider.getCurrentDomain(), DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "true");
    }

    @AfterEach
    public void clean() {
        domibusPropertyProvider.setProperty(domainContextProvider.getCurrentDomain(), DOMIBUS_DYNAMICDISCOVERY_USE_DYNAMIC_DISCOVERY, "false");
    }

    @Test
    public void testAddingDynamicPartyWithDynamicSender() throws XmlProcessingException, IOException, EbMS3Exception {
        // arrange
        final String selfParty = "domibus-blue";
        final String selfPartyName = "blue_gw";
        uploadPMode();

        // add a dynamic initiator process into the current pmode, for this test
        String dynamicProcessToAdd = "<process name=\"tc1DynamicProcess\" agreement=\"\" binding=\"push\" initiatorRole=\"defaultSenderRole\" mep=\"oneway\" responderRole=\"defaultReceiverRole\">\n" +
                "    <responderParties>\n" +
                "        <responderParty name=\"blue_gw\"/>\n" +
                "    </responderParties>\n" +
                "    <legs>\n" +
                "        <leg name=\"pushTestcase1tc1Action\"/>\n" +
                "    </legs>\n" +
                "</process>\n";
        String pmodeXml = getCurrentPModeXml().replace("</businessProcesses>", dynamicProcessToAdd + "</businessProcesses>");
        uploadPMode(pmodeXml);

        List<Party> allParties = pmodeProvider.findAllParties();
        assertEquals(2, allParties.size(), "Initially only 2 parties should be present in pmode");


        // act - simulate receiving a message from a yet unknown dynamic party (yellow_gw)
        final String dynamicPartyName = "yellow_gw";

        final UserMessage userMessage = messageTestUtility.createSampleDefaultUserMessage();
        userMessage.getPartyInfo().getTo().getToPartyId().setValue(selfParty);
        userMessage.getPartyInfo().getFrom().getFromPartyId().setValue(dynamicPartyName);
        userMessage.setMessageId("message1");

        assertNotNull(pmodeProvider.findUserMessageExchangeContext(userMessage, MSHRole.RECEIVING, ProcessingType.PUSH, null, DynamicDiscoveryValueSource.PARTY_TO));


        // assert - yellow_gw party is added to pmode parties
        allParties = pmodeProvider.findAllParties();
        Party dynParty = allParties.stream().filter(p -> p.getName().equals(dynamicPartyName)).findFirst().orElse(null);
        assertNotNull(dynParty, "Dynamic party " + dynamicPartyName + " should be added to pmode parties");
        assertTrue(dynParty.isDynamic(), "Dynamic party should be marked as dynamic");
        assertEquals(dynamicPartyName, dynParty.getIdentifiers().get(0).getPartyId(), "Dynamic party identifier should be the same as its name");
        assertEquals("msh_endpoint", dynParty.getEndpoint(), "Dynamic party endpoint should be a placeholder");
    }


    @Test
    public void testAddingStaticPartyToPmodeWhenItExistsAsDynamic() throws XmlProcessingException, IOException, EbMS3Exception {
        // arrange - add yellow_gw dynamic party (by simulating receiving a message from it)
        testAddingDynamicPartyWithDynamicSender();
        List<PartyResponseRo> allParties = partyResource.listParties(new PartyFilterRequestRO());
        assertEquals(3, allParties.size(), "Initially 3 parties should be present in pmode (including the dynamic one)");
        assertTrue(allParties.stream().anyMatch(p -> p.isDynamic() && p.getName().equals("yellow_gw")), "yellow_gw dynamic party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("blue_gw")), "blue_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("red_gw")), "red_gw static party should be present");


        // act - update the pmode with an inconsequential change
        uploadPMode(getCurrentPModeXml().replace("</parties>", "<!-- this is an inconsequential change -->" + "</parties>"));

        // assert - the dynamic party should still be present
        allParties = partyResource.listParties(new PartyFilterRequestRO());
        assertEquals(3, allParties.size(), "3 parties should be present in pmode after update");
        assertTrue(allParties.stream().anyMatch(p -> p.isDynamic() && p.getName().equals("yellow_gw")), "yellow_gw dynamic party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("blue_gw")), "blue_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("red_gw")), "red_gw static party should be present");


        // act - update the pmode with a new static party yellow_gw (with the same identifier as the dynamic one)
        String staticPartyToAdd = "<party name=\"yellow_gw\" endpoint=\"http://localhost:8989/domibus/services/msh\" allowChunking=\"false\">\n" +
                "    <identifier partyId=\"domibus-yellow\" partyIdType=\"partyTypeUrn\"/>\n" +
                "</party>";
        String pmodeXml = getCurrentPModeXml().replace("</parties>", staticPartyToAdd + "</parties>");
        uploadPMode(pmodeXml);

        // assert - check that the static party replaced the dynamic one
        allParties = partyResource.listParties(new PartyFilterRequestRO());
        assertEquals(3, allParties.size(), "3 parties should be present in pmode after update");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("yellow_gw")), "yellow_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("blue_gw")), "blue_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("red_gw")), "red_gw static party should be present");
    }

    // helper methods
    private String getCurrentPModeXml() throws IOException, EbMS3Exception {
        return new String(adminGui.downloadPmode(adminGui.getCurrentPMode().getId(), true, true).getBody().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private void uploadPMode(String pmodeXml) throws IOException, EbMS3Exception {
        MultipartFile multipartFile = new MockMultipartFile("file", "pmode.xml", "text/xml", pmodeXml.getBytes());
        adminGui.uploadPMode(multipartFile, "test description - upload pmode");
    }

}
