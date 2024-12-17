package eu.domibus.core.ebms3.sender.client;

import eu.domibus.api.crypto.TLSMshCertificateManager;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.pki.CertificateService;
import eu.domibus.api.pki.SecurityProfileProvider;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.Configuration;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.common.model.configuration.Security;
import eu.domibus.core.crypto.SecurityProfileServiceImpl;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.ws.policy.PolicyService;
import eu.domibus.core.message.nonrepudiation.UserMessageRawEnvelopeDao;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import mockit.Expectations;
import mockit.Injectable;
import mockit.Tested;
import mockit.Verifications;
import mockit.integration.junit5.JMockitExtension;
import org.apache.cxf.binding.soap.SoapFault;
import org.apache.cxf.configuration.jsse.TLSClientParameters;
import org.apache.cxf.endpoint.Client;
import org.apache.cxf.transport.http.HTTPConduit;
import org.apache.cxf.transports.http.configuration.HTTPClientPolicy;
import org.apache.neethi.Policy;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.xml.sax.SAXException;

import javax.xml.bind.JAXBException;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.soap.SOAPFault;
import javax.xml.soap.SOAPMessage;
import javax.xml.ws.Dispatch;
import javax.xml.ws.WebServiceException;
import javax.xml.ws.soap.SOAPFaultException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;

/**
 * @author Arun Raj
 * @since 3.3
 */
@ExtendWith(JMockitExtension.class)
public class MSHDispatcherTest {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MSHDispatcherTest.class);

    private static final String TEST_RESOURCES_DIR = "./src/test/resources";
    private static final String VALID_PMODE_CONFIG_URI = "samplePModes/domibus-configuration-valid.xml";
    private static final String COLON_SEPARATOR = ":";
    private static final String SENDER_BLUE_GW = "blue_gw";
    private static final String RECEIVER_RED_GW = "red_gw";
    private static final String NO_SEC_SERVICE = "noSecService";
    private static final String NO_SEC_ACTION = "noSecAction";
    private static final String LEG_NO_SECNO_SEC_ACTION = "pushNoSecnoSecAction";
    private static final String TEST_SERVICE1 = "testService1";
    private static final String TC1ACTION = "tc1Action";
    private static final String OAE = "OAE";
    private static final String PUSH_TESTCASE1_TC1ACTION = "pushTestcase1tc1Action";

    @Injectable
    PolicyService policyService;

    @Injectable
    TLSMshCertificateManager tlsMshCertificateManager;

    @Injectable
    PModeProvider pModeProvider;

    @Injectable
    UserMessageRawEnvelopeDao rawEnvelopeLogDao;

    @Injectable
    CertificateService certificateService;

    @Injectable
    LegConfiguration legConfiguration;

    @Injectable
    DomibusPropertyProvider domibusPropertyProvider;

    @Injectable
    Configuration configuration;

    @Injectable
    javax.xml.ws.Service service;

    @Injectable
    org.apache.cxf.jaxws.DispatchImpl<SOAPMessage> dispatch;

    @Injectable
    HTTPClientPolicy httpClientPolicy;

    @Injectable
    Client client;

    @Injectable
    HTTPConduit httpConduit;

    @Injectable
    TLSClientParameters tlsClientParameters;

    @Injectable
    DispatchClientProvider dispatchClientProvider;

    @Injectable
    DomainContextProvider domainContextProvider;

    @Injectable
    SecurityProfileServiceImpl securityProfileService;

    @Injectable
    SecurityProfileProvider securityProfileProvider;

    @Tested
    MSHDispatcher mshDispatcher;


    /**
     * Happy flow testing with actual data
     *
     * @param requestSoapMessage
     * @throws InvocationTargetException
     * @throws NoSuchMethodException
     * @throws IllegalAccessException
     * @throws JAXBException
     * @throws EbMS3Exception
     * @throws IOException
     * @throws ParserConfigurationException
     * @throws SAXException
     */
    @Test
    public void testDispatch_DoNothingSecurityPolicy_HappyFlow(@Injectable final SOAPMessage requestSoapMessage,
                                                               @Injectable final Policy policy,
                                                               @Injectable final Dispatch<SOAPMessage> dispatch,
                                                               @Injectable SecurityProfileConfiguration securityProfileConfiguration) throws InvocationTargetException, NoSuchMethodException, IllegalAccessException, JAXBException, EbMS3Exception, IOException, ParserConfigurationException, SAXException {
        final String endPoint = "http://localhost";
        final String algorithm = "RSA";
        final String pModeKey = "myPmodeKey";
        final boolean cacheable = true;
        final Domain domain = new Domain("default", "Default");

        new Expectations(mshDispatcher) {{
            domainContextProvider.getCurrentDomain();
            result = domain;

            mshDispatcher.isDispatchClientCacheActivated();
            result = cacheable;

            Security security = legConfiguration.getSecurity();
            securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(domain, security.getSecurityProfile());
            result = securityProfileConfiguration;

            dispatchClientProvider.getClient(domain.getCode(), endPoint, securityProfileConfiguration, pModeKey, cacheable).get();
            result = dispatch;
        }};

        mshDispatcher.dispatch(requestSoapMessage, endPoint, securityProfileConfiguration, legConfiguration, pModeKey);

        new Verifications() {{
            dispatch.invoke(requestSoapMessage);
        }};

    }

    /**
     * Even if receiver certificate chain validation raises exception, message sending should proceed.
     *
     * @param requestSoapMessage
     * @throws InvocationTargetException
     * @throws NoSuchMethodException
     * @throws IllegalAccessException
     * @throws JAXBException
     * @throws EbMS3Exception
     * @throws IOException
     * @throws ParserConfigurationException
     * @throws SAXException
     */

    @Test
    public void testDispatch_ExceptionDuringDispatch(@Injectable final SOAPMessage requestSoapMessage,
                                                     @Injectable final Policy policy,
                                                     @Injectable final Dispatch<SOAPMessage> dispatch,
                                                     @Injectable SecurityProfileConfiguration securityProfileConfiguration) throws InvocationTargetException, NoSuchMethodException, IllegalAccessException, JAXBException, EbMS3Exception, IOException, ParserConfigurationException, SAXException {
        final String endPoint = "http://localhost";
        final String algorithm = "RSA";
        final String pModeKey = "myPmodeKey";
        final boolean cacheable = false;
        final Domain domain = new Domain("default", "Default");

        new Expectations(mshDispatcher) {{
            domainContextProvider.getCurrentDomain();
            result = domain;

            Security security = legConfiguration.getSecurity();
            securityProfileProvider.getSecurityProfileConfigurationWithRSAAsDefault(domain, security.getSecurityProfile());
            result = securityProfileConfiguration;

            dispatchClientProvider.getClient(domain.getCode(), endPoint, securityProfileConfiguration, pModeKey, cacheable).get();
            result = dispatch;

            dispatch.invoke(requestSoapMessage);
            result = new WebServiceException();
        }};

        try {
            mshDispatcher.dispatch(requestSoapMessage, endPoint, securityProfileConfiguration, legConfiguration, pModeKey);
            Assertions.fail("Webservice Exception was expected");
        } catch (Exception e) {
            Assertions.assertTrue(e instanceof EbMS3Exception);
            Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0005, ((EbMS3Exception) e).getEbMS3ErrorCode());
        }

    }

    @Disabled //TODO: to be fixed with EDELIVERY-11863
    @Test
    public void testDispatch_WSSecurityExceptionDuringDispatch(@Injectable final SOAPMessage requestSoapMessage,
                                                               @Injectable final Policy policy,
                                                               @Injectable final Dispatch<SOAPMessage> dispatch,
                                                               @Injectable SOAPFault soapFault,
                                                               @Injectable SecurityProfileConfiguration securityProfileConfiguration) {
        final String endPoint = "http://localhost";
        final String algorithm = "algorithm";
        final String pModeKey = "myPmodeKey";
        final boolean cacheable = false;
        final Domain domain = new Domain("default", "Default");
        SOAPFaultException exception = new SOAPFaultException(soapFault);
        exception.initCause(new SoapFault("Test", new WSSecurityException(WSSecurityException.ErrorCode.INVALID_SECURITY, "test"), null));
        new Expectations(mshDispatcher) {{
            domainContextProvider.getCurrentDomain();
            result = domain;

            legConfiguration.getSecurity().getSignatureMethod().getAlgorithm();
            result = securityProfileConfiguration;

            dispatchClientProvider.getClient(domain.getCode(), endPoint, securityProfileConfiguration, pModeKey, cacheable).get();
            result = dispatch;

            dispatch.invoke(requestSoapMessage);
            result = exception;
        }};

        try {
            mshDispatcher.dispatch(requestSoapMessage, endPoint, securityProfileConfiguration, legConfiguration, pModeKey);
            Assertions.fail("Webservice Exception was expected");
        } catch (Exception e) {
            Assertions.assertTrue(e instanceof EbMS3Exception);
            Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0103, ((EbMS3Exception) e).getEbMS3ErrorCode());
        }

    }

    @Disabled //TODO: to be fixed with EDELIVERY-11863
    @Test
    public void testDispatch_SoapFaultDuringDispatch(@Injectable final SOAPMessage requestSoapMessage,
                                                     @Injectable final Policy policy,
                                                     @Injectable final Dispatch<SOAPMessage> dispatch,
                                                     @Injectable SOAPFault soapFault,
                                                     @Injectable SecurityProfileConfiguration securityProfileConfiguration) {
        final String endPoint = "http://localhost";
        final String algorithm = "algorithm";
        final String pModeKey = "myPmodeKey";
        final boolean cacheable = false;
        final Domain domain = new Domain("default", "Default");
        SOAPFaultException exception = new SOAPFaultException(soapFault);
        exception.initCause(new SoapFault("Test", null));
        new Expectations(mshDispatcher) {{
            domainContextProvider.getCurrentDomain();
            result = domain;

            dispatchClientProvider.getClient(domain.getCode(), endPoint, securityProfileConfiguration, pModeKey, cacheable).get();
            result = dispatch;

            dispatch.invoke(requestSoapMessage);
            result = exception;
        }};

        try {
            mshDispatcher.dispatch(requestSoapMessage, endPoint, securityProfileConfiguration, legConfiguration, pModeKey);
            Assertions.fail("Webservice Exception was expected");
        } catch (Exception e) {
            Assertions.assertTrue(e instanceof EbMS3Exception);
            Assertions.assertEquals(ErrorCode.EbMS3ErrorCode.EBMS_0005, ((EbMS3Exception) e).getEbMS3ErrorCode());
        }

    }
}

