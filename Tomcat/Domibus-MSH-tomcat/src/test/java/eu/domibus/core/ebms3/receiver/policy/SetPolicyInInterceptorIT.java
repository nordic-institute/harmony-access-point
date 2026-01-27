package eu.domibus.core.ebms3.receiver.policy;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.message.SoapService;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.test.common.SoapSampleUtil;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.interceptor.Fault;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.w3c.dom.Element;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_PROFILES_ACTIVE;
import static org.junit.jupiter.api.Assertions.*;


/**
 * @author draguio
 * @since 3.3
 */
public class SetPolicyInInterceptorIT extends AbstractTomcatTestIT {

    @Autowired
    SoapSampleUtil soapSampleUtil;

    @Autowired
    protected SoapService soapService;

    @Autowired
    SetPolicyInServerInterceptor setPolicyInInterceptorServer;

    @BeforeEach
    public void before() throws IOException, XmlProcessingException {
        uploadPMode(SERVICE_PORT);
    }

    @Test
    public void testHandleMessage() throws IOException {
        String filename = "SOAPMessage2.xml";

        SoapMessage sm = soapSampleUtil.createSoapMessage(filename, UUID.randomUUID() + "@domibus.eu");

        setPolicyInInterceptorServer.handleMessage(sm);

        final SecurityProfileConfiguration securityProfileConfiguration = (SecurityProfileConfiguration) sm.getExchange().get(PModeConstants.SECURITY_PROFILE_CONFIGURATION);
        Assertions.assertEquals("http://www.w3.org/2001/04/xmldsig-more#rsa-sha256", securityProfileConfiguration.getSignatureInSignatureAlgorithm());
    }

    @Test
    public void testHandleMessageWithBinarySecurityToken() throws IOException, XmlProcessingException {
        String filename = "binarySecurityToken_incoming_message.xml";

        SoapMessage sm = soapSampleUtil.createSoapMessage(filename, UUID.randomUUID() + "@domibus.eu");

        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("profile=\"rsa\"", "profile=\"rsa_bst\"");
        uploadPMode(null, "dataset/pmode/PModeTemplate.xml", toReplace);


        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        try {
            //we enable 2 security profiles before activating the security profiles; this is needed so that the security profiles are correctly initialized
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_ski.enabled", "true");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst.enabled", "true");

            domibusPropertyProvider.setProperty(currentDomain, DOMIBUS_SECURITY_PROFILES_ACTIVE, "true");


            setPolicyInInterceptorServer.handleMessage(sm);

            final SecurityProfileConfiguration securityProfileConfiguration = (SecurityProfileConfiguration) sm.getExchange().get(PModeConstants.SECURITY_PROFILE_CONFIGURATION);
            Assertions.assertEquals("http://www.w3.org/2001/04/xmldsig-more#rsa-sha256", securityProfileConfiguration.getSignatureInSignatureAlgorithm());
            Assertions.assertEquals("rsa_bst", securityProfileConfiguration.getSecurityProfile().getCode());

        } finally {
            domibusPropertyProvider.setProperty(currentDomain, DOMIBUS_SECURITY_PROFILES_ACTIVE, "false");
            //we disable the 2 security profiles we enabled above
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_ski.enabled", "false");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst.enabled", "false");
        }
    }

    @Test
    public void testHandleMessageWithBinarySecurityTokenWhenNotMatchingSecurityProfileDefinedOnTheLeg() throws IOException, XmlProcessingException {
        String filename = "binarySecurityToken_incoming_message.xml";

        SoapMessage sm = soapSampleUtil.createSoapMessage(filename, UUID.randomUUID() + "@domibus.eu");

        Map<String, String> toReplace = new HashMap<>();
        toReplace.put("profile=\"rsa\"", "profile=\"rsa_profile_not_matching\"");
        uploadPMode(null, "dataset/pmode/PModeTemplate.xml", toReplace);


        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        try {
            //we enable 2 security profiles before activating the security profiles; this is needed so that the security profiles are correctly initialized
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_ski.enabled", "true");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst.enabled", "true");

            domibusPropertyProvider.setProperty(currentDomain, DOMIBUS_SECURITY_PROFILES_ACTIVE, "true");

            try {
                setPolicyInInterceptorServer.handleMessage(sm);
                fail("Should have thrown a Fault");
            } catch (Fault e) {
                Assertions.assertTrue(e.getMessage().contains("The matched legConfiguration security profile [rsa_profile_not_matching] does not match the security profile"));
            }

        } finally {
            domibusPropertyProvider.setProperty(currentDomain, DOMIBUS_SECURITY_PROFILES_ACTIVE, "false");
            //we disable the 2 security profiles we enabled above
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_ski.enabled", "false");
            domibusPropertyProvider.setProperty(currentDomain, "domibus.security.profile.rsa_bst.enabled", "false");
        }
    }

    @Test
    void testHandleMessageNull() throws IOException {

        String filename = "SOAPMessageNoMessaging.xml";
        SoapMessage sm = soapSampleUtil.createSoapMessage(filename, UUID.randomUUID() + "@domibus.eu");

        // handle message without adding any content
        Assertions.assertThrows(org.apache.cxf.interceptor.Fault.class, () -> setPolicyInInterceptorServer.handleMessage(sm));
    }

    @Test
    public void validateEmptySoapBody() throws IOException, EbMS3Exception {
        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        final String soapBodyInitialValue = domibusPropertyProvider.getProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED);
        try {
            domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED, "true");
            String filename = "SOAPMessage.xml";
            SoapMessage sm = soapSampleUtil.createSoapMessage(filename, UUID.randomUUID() + "@domibus.eu");
            final Element soapEnvelopeElement = soapService.getSoapEnvelope(sm);

            // handle message without adding any content
            setPolicyInInterceptorServer.validateSoapBody(soapEnvelopeElement, "123");
        } finally {
            domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED, soapBodyInitialValue);
        }
    }

    @Test
    public void validateSoapBodyWithContent() throws IOException, EbMS3Exception {
        final Domain currentDomain = domainContextProvider.getCurrentDomain();
        final String soapBodyInitialValue = domibusPropertyProvider.getProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED);
        try {
            domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED, "true");
            String filename = "SOAPMessageWithBodyContent.xml";
            SoapMessage sm = soapSampleUtil.createSoapMessage(filename, UUID.randomUUID() + "@domibus.eu");
            final Element soapEnvelopeElement = soapService.getSoapEnvelope(sm);

            // handle message without adding any content
            try {
                setPolicyInInterceptorServer.validateSoapBody(soapEnvelopeElement, "123");
                fail("Exception expected when validating a SOAP body with content");
            } catch (Exception e) {
                assertInstanceOf(Fault.class, e);
                final Throwable cause = e.getCause();
                assertInstanceOf(EbMS3Exception.class, cause);
                EbMS3Exception ebMS3Exception = (EbMS3Exception) cause;
                Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0010, ebMS3Exception.getEbMS3ErrorCode());
                Assertions.assertTrue(ebMS3Exception.getMessage().contains("SOAP Body must be empty according"));
            }
        } finally {
            domibusPropertyProvider.setProperty(currentDomain, DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED, soapBodyInitialValue);
        }
    }
}
