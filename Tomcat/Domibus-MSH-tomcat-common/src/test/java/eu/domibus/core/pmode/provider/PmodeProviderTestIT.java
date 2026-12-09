package eu.domibus.core.pmode.provider;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.ebms3.model.Ebms3PartyId;
import eu.domibus.api.ebms3.model.Ebms3To;
import eu.domibus.api.model.AgreementRefEntity;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.mapper.Ebms3Converter;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.util.MessageUtil;
import eu.domibus.test.common.SoapSampleUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import jakarta.xml.soap.SOAPMessage;
import java.util.HashMap;
import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR;

public class PmodeProviderTestIT extends AbstractTomcatTestIT {

    @Autowired
    SoapSampleUtil soapSampleUtil;

    @Autowired
    MessageUtil messageUtil;

    @Autowired
    Ebms3Converter ebms3Converter;

    @BeforeEach
    public void setUp() throws Exception {
    }

    @AfterEach
    public void clean() {
    }

    @Test
    public void findUserMessageExchangeContextPUSH() throws Exception {
        uploadPMode("dataset/pmode/PModeTemplate.xml");

        UserMessage um = initUserMessage("dataset/pmode-matching/TC1Leg1_b2r.xml");

        MessageExchangeConfiguration result = pModeProvider.findUserMessageExchangeContext(um, MSHRole.SENDING, ProcessingType.PUSH);
        Assertions.assertNotNull(result);
    }

    @Test
    public void findProcessingTypePUSH() throws Exception {
        uploadPMode("dataset/pmode/PModeTemplate.xml");

        UserMessage um = initUserMessage("dataset/pmode-matching/TC1Leg1_b2r.xml");
        ProcessingType processingType = pModeProvider.findProcessingType(um);
        Assertions.assertEquals(ProcessingType.PUSH, processingType);

        um = initUserMessage("dataset/pmode-matching/Test_b2r.xml");
        processingType = pModeProvider.findProcessingType(um);
        Assertions.assertEquals(ProcessingType.PUSH, processingType);

        um = initUserMessage("dataset/pmode-matching/TC1Leg1_r2b.xml");
        processingType = pModeProvider.findProcessingType(um);
        Assertions.assertEquals(ProcessingType.PUSH, processingType);
    }

    @Test
    public void findProcessingTypePULL() throws Exception {
        uploadPMode("dataset/pmode/PMode_pull.xml");

        UserMessage um = initUserMessage("dataset/pmode-matching/TC13Leg1_b2r.xml");
        ProcessingType processingType = pModeProvider.findProcessingType(um);
        Assertions.assertEquals(ProcessingType.PULL, processingType);

        um = initUserMessage("dataset/pmode-matching/TC22Leg1_b2r.xml");
        processingType = pModeProvider.findProcessingType(um);
        Assertions.assertEquals(ProcessingType.PULL, processingType);

        um = initUserMessage("dataset/pmode-matching/TC22Leg1_NoTo.xml");
        processingType = pModeProvider.findProcessingType(um);
        Assertions.assertEquals(ProcessingType.PULL, processingType);

        try {
            um = initUserMessage("dataset/pmode-matching/TC13Leg1_b2r_mpcsplit.xml");
            processingType = pModeProvider.findProcessingType(um);
            Assertions.fail("Expected EbMS3Exception when MPC split separator is not defined (property: " + DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR + ")");
        } catch (EbMS3Exception ex) {
            domibusPropertyProvider.setProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR, "EORI");

            processingType = pModeProvider.findProcessingType(um);
            Assertions.assertEquals(ProcessingType.PULL, processingType);

            domibusPropertyProvider.setProperty(DOMIBUS_PULL_MPC_INITIATOR_SEPARATOR, "");
        }
    }

    @Test
    public void findProcessingTypeTestAgreement() throws Exception {
        // um1 does not have AgreementRef
        UserMessage um1 = initUserMessage("dataset/pmode-matching/TC1Leg1_b2r.xml");

        // um2 has AgreementRef with empty value
        UserMessage um2 = initUserMessage("dataset/pmode-matching/TC1Leg1_b2r.xml");
        um2.setAgreementRef(new AgreementRefEntity());
        um2.getAgreementRef().setValue("");
        um2.getAgreementRef().setType("");

        // um3 has AgreementRef with non-empty value
        UserMessage um3 = initUserMessage("dataset/pmode-matching/TC1Leg1_b2r.xml");
        um3.setAgreementRef(new AgreementRefEntity());
        um3.getAgreementRef().setValue("A1");
        um3.getAgreementRef().setType("");


        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("PROCESS_AGREEMENT_PLACEHOLDER", "");
        uploadPMode("dataset/pmode/PMode_emptyAgreement.xml", toReplace);

        ProcessingType processingType = pModeProvider.findProcessingType(um1);
        Assertions.assertEquals(ProcessingType.PUSH, processingType);

        processingType = pModeProvider.findProcessingType(um2);
        Assertions.assertEquals(ProcessingType.PUSH, processingType);

        try {
            processingType = pModeProvider.findProcessingType(um3);
            Assertions.fail("Expected agreement-related exception");
        } catch (EbMS3Exception ex) {
            Assertions.assertTrue(ex.getMessage().contains("[agreement1]"));
        }

        toReplace.put("PROCESS_AGREEMENT_PLACEHOLDER", "agreementEmpty");
        uploadPMode("dataset/pmode/PMode_emptyAgreement.xml", toReplace);

        processingType = pModeProvider.findProcessingType(um1);
        Assertions.assertEquals(ProcessingType.PUSH, processingType);

        processingType = pModeProvider.findProcessingType(um2);
        Assertions.assertEquals(ProcessingType.PUSH, processingType);

        try {
            processingType = pModeProvider.findProcessingType(um3);
            Assertions.fail("Expected agreement-related exception");
        } catch (EbMS3Exception ex) {
            Assertions.assertTrue(ex.getMessage().contains("[agreement1]"));
        }

        toReplace.put("PROCESS_AGREEMENT_PLACEHOLDER", "agreement1");
        uploadPMode("dataset/pmode/PMode_emptyAgreement.xml", toReplace);

        try {
            pModeProvider.findProcessingType(um1);
            Assertions.fail("Expected agreement-related exception");
        } catch (EbMS3Exception ex) {
            Assertions.assertTrue(ex.getMessage().contains("agreement"));
        }

        try {
            pModeProvider.findProcessingType(um2);
            Assertions.fail("Expected agreement-related exception");
        } catch (EbMS3Exception ex) {
            Assertions.assertTrue(ex.getMessage().contains("agreement"));
        }

        processingType = pModeProvider.findProcessingType(um3);
        Assertions.assertEquals(ProcessingType.PUSH, processingType);

    }


    private UserMessage initUserMessage(String resourcePath) throws Exception {
        // this way of initializing user messages for tests works for both as4 messages and submissions
        // but for submissions we need to handle a few edge cases manually (eg missing To party)

        SOAPMessage soapMessage = soapSampleUtil.createSOAPMessage(resourcePath, "1234");
        final Ebms3Messaging ebms3Messaging = messageUtil.getMessagingWithDom(soapMessage);

        boolean noToParty = ebms3Messaging.getUserMessage().getPartyInfo().getTo() == null;
        if (noToParty) {
            Ebms3To dummyTo = new Ebms3To();
            dummyTo.setRole("http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/defaultRole");
            Ebms3PartyId dummyPartyId = new Ebms3PartyId();
            dummyPartyId.setValue("dummy");
            dummyPartyId.setType("dummy");
            dummyTo.getPartyId().add(dummyPartyId);
            ebms3Messaging.getUserMessage().getPartyInfo().setTo(dummyTo); // just to avoid NPE in the conversion
        }

        UserMessage um = ebms3Converter.convertFromEbms3(ebms3Messaging.getUserMessage());

        if (noToParty) {
            um.getPartyInfo().setTo(null);
        }

        return um;
    }

    private void uploadPMode(String pModeFilepath) throws Exception {
        pModeTestService.uploadPMode(null, pModeFilepath, null);
    }

    private void uploadPMode(String pModeFilepath, Map<String, String> toReplace) throws Exception {
        pModeTestService.uploadPMode(null, pModeFilepath, toReplace);
    }

}
