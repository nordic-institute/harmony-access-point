package eu.domibus.core.ebms3.receiver.interceptor;

import eu.domibus.api.message.MessageHeaderService;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.binding.soap.interceptor.AbstractSoapInterceptor;
import org.apache.cxf.headers.Header;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.apache.cxf.ws.security.wss4j.WSS4JInInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.w3c.dom.Element;
import java.util.List;
import org.springframework.stereotype.Service;

import static eu.domibus.messaging.MessageConstants.RAW_MESSAGE_XML;
/**
 * Interceptor that strips attributes CXF has inherited into AS4 message header children.
 * Background:
 * CXF sometimes propagates attributes from a parent Header element down to its child
 * elements. These extra attributes change the effective XML used for digest calculation,
 * which can cause signature or digest verification to fail.
 * What this interceptor does:
 * - Compares the message header currently present in the CXF message with the original
 *   raw XML representation (RAW_MESSAGE_XML).
 * - Removes attributes that appear only because CXF copied them into child header elements,
 *   restoring the header to the form expected by the digest/signature logic.
 * Notes:
 * - The comparison uses RAW_MESSAGE_XML as the canonical source of truth.
 * - Only attributes that are not present in the raw XML are removed.
 * - This processing could affect performance and should be avoided when the Header element of the messages does not contain attributes
 * - This was last tested with CXF 4.1.5 in Domibus 5.2
 * Example: If the received XML contains
 *    <S12:Envelope ...>
 *      <S12:Header xsi:schemaLocation="..." >
 *          <eb:Messaging id="_ebmessaging_N65541" >
 *   The CXF will add attribute xsi:schemaLocation to eb:Messaging
 *   This will break the digest calculation for eb:Messaging element.
 *   This interceptor fixes this problem by removing the added attribute xsi:schemaLocation from eb:Messaging.
 *
 * @author Breaz Ionut
 * @since 5.1.10
 */
@Service
public class HeaderAttributesStrippingInterceptor extends AbstractSoapInterceptor {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HeaderAttributesStrippingInterceptor.class);

    @Autowired
    protected MessageHeaderService messageHeaderService;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    public HeaderAttributesStrippingInterceptor() {
        super(Phase.PRE_PROTOCOL);
        // Ensure headers are already built by SAAJ before we process them
        addAfter(org.apache.cxf.binding.soap.saaj.SAAJInInterceptor.class.getName());
        // Explicitly guarantee it runs before WSS4JInInterceptor touches the message
        addBefore(WSS4JInInterceptor.class.getName());
    }

    @Override
    public void handleMessage(SoapMessage message) {
        if (!isStrippingEnabled()) {
            LOG.debug("HeaderAttributesStrippingInterceptor is disabled by configuration; skipping header attributes stripping.");
            return;
        }
        try {
            // CXF stores the SOAP headers in a list
            List<Header> cxfHeaders = message.getHeaders();
            if (cxfHeaders == null) {
                LOG.error("CXF SOAP message headers list is null; cannot process header attribute stripping.");
                return;
            }
            LOG.debug("Starting header attributes stripping; CXF header count={}", cxfHeaders.size());
            List<Element> cxfHeaderElements = new java.util.ArrayList<>();
            for (Header cxfHeader : cxfHeaders) {
                if (cxfHeader != null && cxfHeader.getObject() instanceof Element) {
                    cxfHeaderElements.add((Element) cxfHeader.getObject());
                } else {
                    Object obj = (cxfHeader == null) ? null : cxfHeader.getObject();
                    LOG.error("SOAP Header is not an org.w3c.dom.Element; header object type=[{}] value=[{}]",
                            (obj == null ? "null" : obj.getClass().getName()), obj);
                }
            }
            if (PhaseInterceptorChain.getCurrentMessage() == null || PhaseInterceptorChain.getCurrentMessage().getExchange() == null) {
                LOG.error("PhaseInterceptorChain current message or exchange is null; cannot access RAW_MESSAGE_XML for header attribute stripping.");
                return;
            }

            String rawXMLMessage = (String) PhaseInterceptorChain.getCurrentMessage().getExchange().get(RAW_MESSAGE_XML);
            if (rawXMLMessage == null || rawXMLMessage.isEmpty()) {
                LOG.error("RAW_MESSAGE_XML is null or empty; cannot strip header attributes.");
                return;
            }
            messageHeaderService.removeInheritedHeaderAttributes(cxfHeaderElements, rawXMLMessage);
            LOG.debug("Completed header attributes stripping for {} header elements.", cxfHeaderElements.size());
        } catch (Throwable ex) {
            LOG.error("Unexpected error while stripping inherited SOAP header attributes", ex);
        }
    }

    private boolean isStrippingEnabled() {
        // defaults to false in case not set or property cannot be read
        try {
            final Boolean enabled = domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_MSH_HEADER_ATTRIBUTES_STRIPPING_ENABLED);
            return BooleanUtils.isTrue(enabled);
        } catch (Throwable t) {
            LOG.warn("Could not read property [{}]; defaulting to false.", DomibusPropertyMetadataManagerSPI.DOMIBUS_MSH_HEADER_ATTRIBUTES_STRIPPING_ENABLED, t);
            return false;
        }
    }
}