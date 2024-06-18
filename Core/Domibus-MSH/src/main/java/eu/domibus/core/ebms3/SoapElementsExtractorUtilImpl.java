package eu.domibus.core.ebms3;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.exceptions.XmlProcessingException;
import eu.domibus.api.security.SecurityProfileException;
import eu.domibus.api.util.SoapElementsExtractorUtil;
import eu.domibus.api.util.xml.XMLUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.helpers.IOUtils;
import org.apache.cxf.io.CachedOutputStream;
import org.apache.wss4j.common.WSS4JConstants;
import org.apache.wss4j.dom.WSConstants;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.namespace.QName;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;

/**
 * Utility class for extracting various elements from the SoapMessage
 *
 * @author Lucian Furca
 * @since 5.2
 */
@Component
public class SoapElementsExtractorUtilImpl implements SoapElementsExtractorUtil {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SoapElementsExtractorUtilImpl.class);

    protected final XMLUtil xmlUtil;
    public static final String WSSE_SECURITY = "wsse:Security";
    public static final String ALGORITHM_ATTRIBUTE = "Algorithm";
    public static final String ENCRYPTION_METHOD = "EncryptionMethod";
    public static final String AGREEMENT_METHOD = "AgreementMethod";
    public static final QName KEY_INFO = new QName("http://www.w3.org/2000/09/xmldsig#", "KeyInfo");
    public static final String SIGNATURE = "Signature";
    public static final String SIGNED_INFO = "SignedInfo";
    public static final String SIGNATURE_METHOD = "SignatureMethod";


    public SoapElementsExtractorUtilImpl(XMLUtil xmlUtil) {
        this.xmlUtil = xmlUtil;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getEncryptionAlgorithm(SoapMessage soapMessage) throws SecurityProfileException, XmlProcessingException {
        Node soapSecurityHeader = extractSecurityHeaderElement(soapMessage);
        return getEncryptionAlgorithm(soapSecurityHeader);
    }

    public String getEncryptionAlgorithm(Node soapSecurityHeader) throws SecurityProfileException {
        Element encryptedKeyElement = getChildElementByName(soapSecurityHeader, WSConstants.ENCRYPTED_KEY.getLocalPart());
        Element encryptionMethodElement = getChildElementByName(encryptedKeyElement, ENCRYPTION_METHOD);
        String encryptionMethodAlgorithm = encryptionMethodElement.getAttributes().getNamedItem(ALGORITHM_ATTRIBUTE).getNodeValue();
        if (encryptionMethodAlgorithm.equalsIgnoreCase(ENCRYPTION_METHOD_ALGORITHM_RSA)) {
            //RSA
            return encryptionMethodAlgorithm;
        } else if (encryptionMethodAlgorithm.equalsIgnoreCase(ENCRYPTION_METHOD_ALGORITHM_ECC)) {
            //ECC
            Element keyInfoElement = getChildElementByName(encryptedKeyElement, KEY_INFO.getLocalPart());
            Element agreementMethodElement = getChildElementByName(keyInfoElement, AGREEMENT_METHOD);
            return agreementMethodElement.getAttributes().getNamedItem(ALGORITHM_ATTRIBUTE).getLocalName();
        } else {
            String errorMessage = "Invalid encryption method algorithm: " + encryptionMethodAlgorithm +
                    ", it does not correspond to any security profile";
            LOG.error(errorMessage);
            throw new SecurityProfileException(errorMessage);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getSignatureAlgorithm(SoapMessage soapMessage) throws SecurityProfileException, XmlProcessingException {
        Node soapSecurityHeader = extractSecurityHeaderElement(soapMessage);
        return getSignatureAlgorithm(soapSecurityHeader);
    }

    public String getSignatureAlgorithm(Node soapSecurityHeader) throws SecurityProfileException {
        Element signatureElement = getNextSiblingElementByName(soapSecurityHeader.getFirstChild(), SIGNATURE);
        Element signedInfoElement = getChildElementByName(signatureElement, SIGNED_INFO);
        Element signatureMethodElement = getNextSiblingElementByName(signedInfoElement.getFirstChild(), SIGNATURE_METHOD);

        String signatureMethodAlgorithm = signatureMethodElement.getAttributes().getNamedItem(ALGORITHM_ATTRIBUTE).getNodeValue();
        switch (signatureMethodAlgorithm) {
            case WSS4JConstants.RSA_SHA256:
            case WSS4JConstants.ECDSA_SHA256:
                return signatureMethodAlgorithm;
            default:
                String errorMessage = "Invalid signature method algorithm " + signatureMethodAlgorithm +
                        ", it does not correspond to any security profile";
                LOG.error(errorMessage);
                throw new SecurityProfileException(errorMessage);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Element extractSecurityHeaderElement(SoapMessage soapMessage) throws XmlProcessingException, SecurityProfileException {
        String messageAsXmlString = getSoapMessageAsString(soapMessage);
        return extractSecurityHeaderElement(messageAsXmlString);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Element extractSecurityHeaderElement(String soapMessageAsXmlString) throws XmlProcessingException, SecurityProfileException {
        try (StringReader stringReader = new StringReader(soapMessageAsXmlString)){
            DocumentBuilderFactory dbFactory = xmlUtil.getDocumentBuilderFactoryNamespaceAware();
            DocumentBuilder builder = dbFactory.newDocumentBuilder();

            InputSource inputSource = new InputSource(stringReader);
            Document doc = builder.parse(inputSource);
            doc.getDocumentElement().normalize();

            NodeList securityHeaders = doc.getDocumentElement().getElementsByTagName(WSSE_SECURITY);
            if (securityHeaders.getLength() > 1) {
                String errorMessage = "Domibus does not support messages with multiple Security Headers";
                LOG.error(errorMessage);
                throw new SecurityProfileException(errorMessage);
            }
            Element securityHeader = (Element) securityHeaders.item(0);
            if (securityHeader == null) {
                String errorMessage = "Soap Security Header is null in message";
                LOG.error(errorMessage + ": " + soapMessageAsXmlString);
                throw new XmlProcessingException(errorMessage);
            }
            return securityHeader;
        } catch (ParserConfigurationException | SAXException | IOException e) {
            String errorMessage = "Could not extract security header from Soap Message";
            LOG.error(errorMessage + ": " + soapMessageAsXmlString);
            throw new XmlProcessingException(errorMessage);
        }
    }

    protected Element getChildElementByName(Node parentNode, String nodeName) throws XmlProcessingException {
        for (Node searchNode = parentNode.getFirstChild(); searchNode != null; searchNode = searchNode.getFirstChild()) {
            if (Node.ELEMENT_NODE == searchNode.getNodeType() && nodeName.equalsIgnoreCase(searchNode.getLocalName())) {
                return (Element) searchNode;
            }
        }
        LOG.error("[{}] element is null", nodeName);
        throw new XmlProcessingException("The xml element " + nodeName + " is null.");
    }

    protected Element getNextSiblingElementByName(Node parentNode, String nodeName) throws XmlProcessingException {
        for (Node searchNode = parentNode; searchNode != null; searchNode = searchNode.getNextSibling()) {
            if (Node.ELEMENT_NODE == searchNode.getNodeType() && nodeName.equalsIgnoreCase(searchNode.getLocalName())) {
                return (Element) searchNode;
            }
        }
        LOG.error("[{}] element is null", nodeName);
        throw new XmlProcessingException("The xml element " + nodeName + " is null.");
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getSoapMessageAsString(SoapMessage soapMessage) throws DomibusCoreException {
        String soapMessageAsText = null;
        try (InputStream inputStream = soapMessage.getContent(InputStream.class);
             CachedOutputStream outputStream = new CachedOutputStream()) {
            if (inputStream != null) {
                IOUtils.copy(inputStream, outputStream);

                outputStream.flush();

                soapMessage.setContent(InputStream.class, outputStream.getInputStream());

                String rawMessage = new String(outputStream.getBytes());
                soapMessageAsText = rawMessage.substring(rawMessage.indexOf("<env:Envelope"),
                        rawMessage.indexOf("</env:Envelope>") + "</env:Envelope>".length());
            }
        } catch (IOException e) {
            String errorMessage = "Could not retrieve the SOAP Message as an XML " + e;
            LOG.error(errorMessage);
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_007, errorMessage);
        }
        return soapMessageAsText;
    }
}