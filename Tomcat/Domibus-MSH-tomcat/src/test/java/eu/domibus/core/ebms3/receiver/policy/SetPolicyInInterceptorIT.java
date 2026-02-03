package eu.domibus.core.ebms3.receiver.policy;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.core.message.SoapService;
import eu.domibus.messaging.XmlProcessingException;
import eu.domibus.test.common.SoapSampleUtil;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.interceptor.Fault;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_PROFILES_ACTIVE;
import static org.junit.jupiter.api.Assertions.fail;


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
}
