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

/**
 * @author Silvia Perpegel
 * @since 5.2
 */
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
    final String selfParty = "domibus-blue";
    final String selfPartyName = "blue_gw";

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
        // arrange - pmode setup - default pmode with an additional process with blue_gw as responder party
        setupPmodeWithDynamicInitiatorProcess();

        // act - simulate receiving a message from a yet unknown dynamic party (yellow_gw)
        final String dynamicPartyName = "yellow_gw";
        simulateReceivingPushMessageFromDynamicParty(dynamicPartyName);

        // assert - yellow_gw dynamic party is added to pmode parties
        List<Party> allPartiesInPmode = pmodeProvider.findAllParties();
        Party dynParty = allPartiesInPmode.stream().filter(p -> p.getName().equals(dynamicPartyName)).findFirst().orElse(null);
        assertNotNull(dynParty, "Dynamic party " + dynamicPartyName + " should be added to pmode parties");
        assertTrue(dynParty.isDynamic(), "Dynamic party should be marked as dynamic");
        assertEquals(dynamicPartyName, dynParty.getIdentifiers().get(0).getPartyId(), "Dynamic party identifier should be the same as its name");
        assertEquals("msh_endpoint", dynParty.getEndpoint(), "Dynamic party endpoint should be a placeholder");

        List<PartyResponseRo> allParties = partyResource.listParties(new PartyFilterRequestRO()); // pmode parties exposed via the party resource
        assertEquals(3, allParties.size(), "3 parties should be present in pmode after update");
        assertTrue(allParties.stream().anyMatch(p -> p.isDynamic() && p.getName().equals("yellow_gw")), "yellow_gw dynamic party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("blue_gw")), "blue_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("red_gw")), "red_gw static party should be present");
    }

    @Test
    public void testUpdatingPmodeWhenDynamicPartyExists() throws XmlProcessingException, IOException, EbMS3Exception {
        // arrange - pmode setup & receive a message from a yet unknown dynamic party (yellow_gw)
        setupPmodeWithDynamicInitiatorProcess();
        final String dynamicPartyName = "yellow_gw";
        simulateReceivingPushMessageFromDynamicParty(dynamicPartyName);

        // act - update the pmode with an inconsequential change
        uploadPMode(getCurrentPModeXml().replace("</parties>", "</parties>" + "<!-- this is an inconsequential change -->"));

        // assert - the dynamic party should still be present
        List<PartyResponseRo> allParties = partyResource.listParties(new PartyFilterRequestRO());
        assertEquals(3, allParties.size(), "3 parties should be present in pmode after update");
        assertTrue(allParties.stream().anyMatch(p -> p.isDynamic() && p.getName().equals("yellow_gw")), "yellow_gw dynamic party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("blue_gw")), "blue_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("red_gw")), "red_gw static party should be present");
    }

    @Test
    public void testAddingStaticPartyToPmodeWhenItExistsAsDynamic() throws XmlProcessingException, IOException, EbMS3Exception {
        // arrange - pmode setup & receive a message from a yet unknown dynamic party (yellow_gw)
        setupPmodeWithDynamicInitiatorProcess();
        final String dynamicPartyName = "yellow_gw";
        simulateReceivingPushMessageFromDynamicParty(dynamicPartyName);

        // act - update the pmode with a new static party yellow_gw (with the same name and identifier as the dynamic one)
        String staticPartyToAdd = "<party name=\"yellow_gw\" endpoint=\"http://localhost:8989/domibus/services/msh\" allowChunking=\"false\">\n" +
                "    <identifier partyId=\"yellow_gw\" partyIdType=\"partyTypeUrn\"/>\n" +
                "</party>";
        String pmodeXml = getCurrentPModeXml().replace("</parties>", staticPartyToAdd + "</parties>");
        uploadPMode(pmodeXml);

        // assert - check that the static party replaced the dynamic one
        List<PartyResponseRo> allParties = partyResource.listParties(new PartyFilterRequestRO());
        assertEquals(3, allParties.size(), "3 parties should be present in pmode after update");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("yellow_gw")), "yellow_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("blue_gw")), "blue_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("red_gw")), "red_gw static party should be present");
    }

    @Test
    public void testAddingStaticPartyToPmodeWhenSimilarPartyExistsAsDynamic() throws XmlProcessingException, IOException, EbMS3Exception {
        // arrange - pmode setup & receive a message from a yet unknown dynamic party (yellow_gw)
        setupPmodeWithDynamicInitiatorProcess();
        final String dynamicPartyName = "yellow_gw";
        simulateReceivingPushMessageFromDynamicParty(dynamicPartyName);

        // act - update the pmode with a new static party yellow_gw (with the same name as the dynamic one, different identifier)
        String staticPartyToAdd = "<party name=\"yellow_gw\" endpoint=\"http://localhost:8989/domibus/services/msh\" allowChunking=\"false\">\n" +
                "    <identifier partyId=\"domibus-yellow\" partyIdType=\"partyTypeUrn\"/>\n" +
                "</party>";
        String pmodeXml = getCurrentPModeXml().replace("</parties>", staticPartyToAdd + "</parties>");
        uploadPMode(pmodeXml);

        // assert - check that the static party replaced the dynamic one
        List<PartyResponseRo> allParties = partyResource.listParties(new PartyFilterRequestRO());
        assertEquals(3, allParties.size(), "3 parties should be present in pmode after update");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("yellow_gw")), "yellow_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("blue_gw")), "blue_gw static party should be present");
        assertTrue(allParties.stream().anyMatch(p -> !p.isDynamic() && p.getName().equals("red_gw")), "red_gw static party should be present");
    }

    // helper methods

    private void setupPmodeWithDynamicInitiatorProcess() throws IOException, EbMS3Exception {
        // first remove any dynamic parties that might be present from previous test runs to start with a clean slate
        try {
            List<PartyResponseRo> allParties = partyResource.listParties(new PartyFilterRequestRO());
            if (allParties.stream().anyMatch(p -> p.isDynamic())) {
                partyResource.updateParties(allParties.stream().filter(p -> !p.isDynamic()).toList());
            }
        } catch (Exception e) {
            // there was no pmode yet, so no parties either - ignore
        }

        // update pmode
        String defaultPmodeXml = getResourceFromClasspathAsString("dataset/pmode/PModeTemplate.xml");
        String dynamicProcessToAdd = "<process name=\"tc1DynamicProcess\" agreement=\"\" binding=\"push\" initiatorRole=\"defaultSenderRole\" mep=\"oneway\" responderRole=\"defaultReceiverRole\">\n" +
                "    <responderParties>\n" +
                "        <responderParty name=\"blue_gw\"/>\n" +
                "    </responderParties>\n" +
                "    <legs>\n" +
                "        <leg name=\"pushTestcase1tc1Action\"/>\n" +
                "    </legs>\n" +
                "</process>\n";
        String pmodeXml = defaultPmodeXml.replace("</businessProcesses>", dynamicProcessToAdd + "</businessProcesses>");
        uploadPMode(pmodeXml);

        List<Party> allPModeParties = pmodeProvider.findAllParties();
        assertEquals(2, allPModeParties.size(), "Initially only 2 parties should be present in pmode"); // sanity test
    }

    private void simulateReceivingPushMessageFromDynamicParty(String dynamicPartyName) throws XmlProcessingException, EbMS3Exception {
        final UserMessage userMessage = messageTestUtility.createSampleDefaultUserMessage();
        userMessage.getPartyInfo().getTo().getToPartyId().setValue(selfParty);
        userMessage.getPartyInfo().getFrom().getFromPartyId().setValue(dynamicPartyName);
        userMessage.setMessageId("message" + System.currentTimeMillis());

        assertNotNull(pmodeProvider.findUserMessageExchangeContext(userMessage, MSHRole.RECEIVING, ProcessingType.PUSH, null, DynamicDiscoveryValueSource.PARTY_TO));
    }

    private String getCurrentPModeXml() throws IOException, EbMS3Exception {
        return new String(adminGui.downloadPmode(adminGui.getCurrentPMode().getId(), true, true).getBody().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private void uploadPMode(String pmodeXml) throws IOException, EbMS3Exception {
        MultipartFile multipartFile = new MockMultipartFile("file", "pmode.xml", "text/xml", pmodeXml.getBytes());
        adminGui.uploadPMode(multipartFile, "test description - upload pmode");
    }

}
