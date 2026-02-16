package eu.domibus.core.util;

import eu.domibus.api.ebms3.model.ObjectFactory;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.util.xml.XMLUtil;
import eu.domibus.core.logging.cxf.DomibusLoggingEventHelper;
import eu.domibus.core.logging.cxf.DomibusLoggingEventHelperImpl;
import eu.domibus.core.util.xml.XMLUtilImpl;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import mockit.*;
import mockit.integration.junit5.JMockitExtension;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.wss4j.dom.WSConstants;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.w3c.dom.Document;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.soap.*;
import javax.xml.transform.dom.DOMSource;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_LOGGING_EBMS3_ERROR_PRINT;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * @author idragusa
 * @since 3.2.5
 */
@ExtendWith(JMockitExtension.class)
public class SoapUtilTest {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SoapUtilTest.class);

    @Tested
    SoapUtil soapUtil;

    @Injectable
    XMLUtil xmlUtil;

    @Injectable
    DomibusLoggingEventHelper domibusLoggingEventHelper;

    @Injectable
    protected DomibusPropertyProvider domibusPropertyProvider;

    @Test
    public void getRawXMLMessageTest() throws Exception {

        final String expectedRawMessage = FileUtils.readFileToString(new File("target/test-classes/dataset/as4/RawXMLMessage.xml"), StandardCharsets.UTF_8);

        SOAPMessage soapMessage = SoapUtilTest.createSOAPMessage("SOAPMessage.xml");
        String rawXMLMessage = getSoapUtil().getRawXMLMessage(soapMessage);
        Assertions.assertEquals(expectedRawMessage, rawXMLMessage.replaceAll("\\s+", ""));

    }

    protected SoapUtil getSoapUtil() {
        return new SoapUtil(domibusPropertyProvider, new XMLUtilImpl(null), new DomibusLoggingEventHelperImpl());
    }

    public static SOAPMessage createSOAPMessage(String dataset) throws SOAPException, IOException, ParserConfigurationException, SAXException {

        MessageFactory factory = MessageFactory.newInstance(SOAPConstants.SOAP_1_2_PROTOCOL);
        SOAPMessage message = factory.createMessage();

        DocumentBuilderFactory dbFactory = DocumentBuilderFactory.newInstance();
        dbFactory.setNamespaceAware(true);
        DocumentBuilder builder = dbFactory.newDocumentBuilder();
        Document document = builder.parse(SoapUtilTest.class.getClassLoader().getResourceAsStream("dataset/as4/" + dataset));
        DOMSource domSource = new DOMSource(document);
        SOAPPart soapPart = message.getSOAPPart();
        soapPart.setContent(domSource);

        AttachmentPart attachment = message.createAttachmentPart();
        attachment.setContent(Base64.decodeBase64("PD94bWwgdmVyc2lvbj0iMS4wIiBlbmNvZGluZz0iVVRGLTgiPz4KPGhlbGxvPndvcmxkPC9oZWxsbz4=".getBytes()), "text/xml");
        attachment.setContentId("sbdh-order");
        message.addAttachmentPart(attachment);

        message.setProperty(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY, "blue_gw:red_gw:testService1:tc1Action::pushTestcase1tc1Action");
        try {
            SOAPHeader soapHeader = message.getSOAPHeader();
        } catch (Exception e) {
            LOG.error("Could not get SOAPHeader", e);
        }
        return message;
    }

    @Test
    public void testCreateSOAPMessage() throws SOAPException, IOException, ParserConfigurationException, SAXException {
        try {
            //   SOAPMessage soapMessage = SoapUtilTest.createSOAPMessage("SOAPMessage.xml");
            // soapMessage.getSOAPHeader().getElementsByTagNameNS(WSConstants.SIG_NS, WSConstants.SIG_LN).item(0);
            String rawXml = IOUtils.toString(this.getClass().getClassLoader().getResourceAsStream("dataset/as4/SOAPMessage5.xml"), StandardCharsets.UTF_8);
            SOAPMessage soapMessage = getSoapUtil().createSOAPMessage(rawXml);
            soapMessage.getSOAPHeader().getElementsByTagNameNS(WSConstants.SIG_NS, WSConstants.SIG_LN).item(0);
        } catch (SOAPException | IOException | ParserConfigurationException | SAXException e) {
            LOG.error(e.getMessage(), e);
            throw e;
        }
    }

    @Test
    public void testCreateSoapMessageFromUserMessageReceipt() throws Exception {
        String expectedRawMessage = IOUtils.toString(this.getClass().getClassLoader().getResourceAsStream("dataset/as4/UserMessageReceipt.xml"), StandardCharsets.UTF_8);
        SOAPMessage soapMessage = getSoapUtil().createSOAPMessage(expectedRawMessage);
        final SOAPElement messaging = (SOAPElement) soapMessage.getSOAPHeader().getChildElements(ObjectFactory._Messaging_QNAME).next();
        Assertions.assertNotNull(messaging);
    }

    @Test
    public void test_logRawXmlMessageWhenEbMS3Error(final @Mocked SOAPMessage soapMessage, final @Mocked SOAPPart soapPart) throws  Exception {
        final String rawXmlMessage = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"no\"?><env:Envelope xmlns:env=\"http://www.w3.org/2003/05/soap-envelope\"><env:Header><eb:Messaging xmlns:eb=\"http://docs.oasis-open.org/ebxml-msg/ebms/v3.0/ns/core/200704/\" env:mustUnderstand=\"true\"><eb:SignalMessage><eb:MessageInfo><eb:Timestamp>2020-06-03T12:59:13.453Z</eb:Timestamp><eb:MessageId>062005ed-a59a-11ea-9306-0242ac150004@domibus.eu</eb:MessageId></eb:MessageInfo><eb:Error category=\"CONTENT\" errorCode=\"EBMS:0004\" origin=\"ebMS\" severity=\"failure\" shortDescription=\"Other\"><eb:Description xml:lang=\"\">Other</eb:Description><eb:ErrorDetail>unknown error occurred</eb:ErrorDetail></eb:Error></eb:SignalMessage></eb:Messaging></env:Header><env:Body><env:Fault><env:Code><env:Value>env:Receiver</env:Value></env:Code><env:Reason><env:Text xml:lang=\"en\">An error occurred while processing your request. Please check the message header for more details.</env:Text></env:Reason></env:Fault></env:Body></env:Envelope>";

        new Expectations(soapUtil) {{
            domibusPropertyProvider.getBooleanProperty(DOMIBUS_LOGGING_EBMS3_ERROR_PRINT);
            result = true;

            soapMessage.getSOAPPart();
            result = soapPart;
            soapUtil.getRawXMLMessageForLogging(soapPart);
            result = rawXmlMessage;
        }};

        soapUtil.logRawXmlMessageWhenEbMS3Error(soapMessage);

        new Verifications() {{
            LOG.error(anyString, any);
        }};

    }

}
