package eu.domibus.core.message;

import eu.domibus.api.ebms3.model.Ebms3MessagingWithSecurityProfileMetadata;
import eu.domibus.api.ebms3.model.ObjectFactory;
import eu.domibus.api.util.xml.XMLUtil;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.util.MessageUtil;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.xml.soap.SOAPException;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.interceptor.StaxInInterceptor;
import org.apache.neethi.builders.converters.ConverterException;
import org.apache.neethi.builders.converters.StaxToDOMConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.TransformerException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import static org.apache.cxf.helpers.IOUtils.copy;


/**
 * @author Thomas Dussart
 * @since 3.3
 */

@Service
public class SoapServiceImpl implements SoapService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SoapServiceImpl.class);

    @Autowired
    protected MessageUtil messageUtil;

    @Autowired
    protected SoapUtil soapUtil;

    @Autowired
    protected XMLUtil xmlUtil;


    public Ebms3MessagingWithSecurityProfileMetadata getMessageWithSecurityProfileMetadata(Element soapEnvelope) throws EbMS3Exception {
        final Node messagingNode = getMessagingNode(soapEnvelope);

        if (messagingNode == null) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0009)
                    .message("Messaging header is empty!")
                    .build();
        }

        try {
            return messageUtil.getMessagingAndSecurityProfileMetadataWithDom(soapEnvelope, messagingNode);
        } catch (SOAPException e) {
            LOG.error("Error unmarshalling Messaging header", e);
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0009)
                    .message("Messaging header is empty!")
                    .cause(e)
                    .build();
        }
    }

    public String getMessagingAsRAWXmlForLogging(final SoapMessage message) throws IOException, EbMS3Exception, TransformerException {
        final Node messagingNode = getMessagingNode(message);

        return soapUtil.getRawXMLMessageForLogging(messagingNode);
    }

    private Node getMessagingNode(SoapMessage message) throws IOException, EbMS3Exception {
        final Element soapEnvelope = getSoapEnvelope(message);
        return getMessagingNode(soapEnvelope);
    }

    private Node getMessagingNode(Element soapEnvelope) {
        return soapEnvelope.getElementsByTagNameNS(ObjectFactory._Messaging_QNAME.getNamespaceURI(), ObjectFactory._Messaging_QNAME.getLocalPart()).item(0);
    }

    @Override
    public Element getSoapEnvelope(SoapMessage message) throws IOException, EbMS3Exception {
        final InputStream inputStream = message.getContent(InputStream.class);
        final ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        //we use apache cxf IOUtils.copy intentionally here - do not replace it with other libraries
        copy(inputStream, byteArrayOutputStream);
        final byte[] data = byteArrayOutputStream.toByteArray();
        message.setContent(InputStream.class, new ByteArrayInputStream(data));
        new StaxInInterceptor().handleMessage(message);
        final XMLStreamReader xmlStreamReader = message.getContent(XMLStreamReader.class);
        if (xmlStreamReader == null) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0009)
                    .message("Messaging header is missing!")
                    .build();
        }
        final Element soapEnvelope = convert(xmlStreamReader);
        message.removeContent(XMLStreamReader.class);
        message.setContent(InputStream.class, new ByteArrayInputStream(data));
        return soapEnvelope;
    }

    protected Element convert(XMLStreamReader reader) {
        try {
            DocumentBuilderFactory dbf = xmlUtil.getDocumentBuilderFactory();
            Document doc = dbf.newDocumentBuilder().newDocument();
            StaxToDOMConverter.readDocElements(doc, doc, reader);
            return doc.getDocumentElement();
        } catch (ParserConfigurationException | XMLStreamException ex) {
            throw new ConverterException(ex);
        }
    }

    @Override
    public boolean isSoapBodyEmptyOrNull(final Element soapEnvelope) {
        final NodeList nodeList = soapEnvelope.getElementsByTagNameNS("http://www.w3.org/2003/05/soap-envelope", "Body");
        if (nodeList == null || nodeList.getLength() == 0) {
            LOG.debug("No SOAP Body element found");
            return true;
        }
        final Node itemBody = nodeList.item(0);

        boolean soapBodyEmpty = true;
        if (itemBody == null) {
            LOG.debug("SOAP Body element is null");
            return true;
        }
        for (Node node = itemBody.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node.getNodeType() == Node.ELEMENT_NODE) {
                soapBodyEmpty = false;
                LOG.debug("SOAP Body element has child element: [{}]", node.getLocalName());
                break;
            }
            if (node.getNodeType() == Node.TEXT_NODE
                    && node.getTextContent() != null
                    && !node.getTextContent().trim().isEmpty()) {
                soapBodyEmpty = false;
                LOG.debug("SOAP Body element has text content");
                break;
            }
        }

        return soapBodyEmpty;
    }
}


