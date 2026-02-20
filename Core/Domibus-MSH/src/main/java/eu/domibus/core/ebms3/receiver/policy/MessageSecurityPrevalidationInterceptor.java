package eu.domibus.core.ebms3.receiver.policy;

import eu.domibus.api.ebms3.model.ObjectFactory;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.security.SecurityProfileConfiguration;
import eu.domibus.common.ErrorCode;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.util.SoapUtil;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.xml.soap.*;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.binding.soap.interceptor.AbstractSoapInterceptor;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.ws.security.wss4j.WSS4JInInterceptor;
import org.springframework.stereotype.Component;

import java.util.NoSuchElementException;

/**
 * @author Silvia Perpegel
 * @since 5.2
 */
@Component("messageSecurityPrevalidationInterceptor")
public class MessageSecurityPrevalidationInterceptor extends AbstractSoapInterceptor {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(MessageSecurityPrevalidationInterceptor.class);

    private final SoapUtil soapUtil;
    private final SignaturePartsValidator signaturePartsValidator;
    private final EncryptionPartsValidator encryptionPartsValidator;

    public MessageSecurityPrevalidationInterceptor(SoapUtil soapUtil, SignaturePartsValidator signaturePartsValidator, EncryptionPartsValidator encryptionPartsValidator) {
        super(Phase.PRE_PROTOCOL);
        this.addBefore(WSS4JInInterceptor.class.getName());
        this.soapUtil = soapUtil;
        this.signaturePartsValidator = signaturePartsValidator;
        this.encryptionPartsValidator = encryptionPartsValidator;
    }

    @Override
    public void handleMessage(final SoapMessage message) throws Fault {
        // sanity check - this interceptor should only be applied for incoming SOAP responses
        if (!Boolean.TRUE.equals(message.get(Message.INBOUND_MESSAGE))) {
            LOG.warn("MessageSecurityPrevalidationInterceptor should only be applied for incoming messages, skipping pre-validation of security elements");
            return;
        }
        if (!Boolean.TRUE.equals(message.get(Message.REQUESTOR_ROLE))) {
            LOG.warn("MessageSecurityPrevalidationInterceptor should only be applied for SOAP responses, skipping pre-validation of security elements");
            return;
        }

        // sanity check - we should have a security profile configuration at this point in the interceptor chain, if not, we cannot do the pre-validation of security elements
        SecurityProfileConfiguration securityProfileConfiguration = (SecurityProfileConfiguration) message.getExchange().get(PModeConstants.SECURITY_PROFILE_CONFIGURATION);
        if (securityProfileConfiguration == null) {
            throwFault(message, ErrorCode.EbMS3ErrorCode.EBMS_0010, "No valid security configuration found");
            return;
        }

        if (!securityProfileConfiguration.isSignatureEnabled() && !securityProfileConfiguration.isEncryptionEnabled()) {
            LOG.debug("No signature or encryption validation is enabled, skipping pre-validation of security elements");
            return;
        }
        LOG.debug("Performing pre-validation of security elements");

        final SOAPMessage saajMessage = message.getContent(jakarta.xml.soap.SOAPMessage.class);
        if (saajMessage == null) {
            throwFault(message, ErrorCode.EbMS3ErrorCode.EBMS_0010, "SOAP Message reading error");
            return;
        }

        final SOAPEnvelope soapEnvelopeElement;
        final boolean isUserMessage;
        final boolean isSignalMessage;
        try {
            soapEnvelopeElement = saajMessage.getSOAPPart().getEnvelope();
            SOAPHeader soapHeader = soapEnvelopeElement.getHeader();
            if (soapHeader == null) { // this is likely a fault response
                LOG.debug("No SOAP Header found in the message, skipping pre-validation of security elements");
                return;
            }
            SOAPElement messagingElement = (SOAPElement)soapHeader.getChildElements(ObjectFactory._Messaging_QNAME).next();
            isUserMessage = messagingElement.getChildElements(ObjectFactory._UserMessage_QNAME).hasNext();
            isSignalMessage = messagingElement.getChildElements(ObjectFactory._SignalMessage_QNAME).hasNext();
        } catch (SOAPException | NullPointerException | NoSuchElementException e) {
            LOG.error("Could not read SOAP Message envelope for validation", e);
            throwFault(message, ErrorCode.EbMS3ErrorCode.EBMS_0010, "SOAP Message envelope reading error");
            return;
        }

        if (isUserMessage) {
            final String messageId = LOG.getMDC(DomibusLogger.MDC_MESSAGE_ID);
            boolean attachmentsPresent = soapUtil.attachmentExists(message);

            try {
                signaturePartsValidator.validateSignatureParts(message, soapEnvelopeElement, securityProfileConfiguration, attachmentsPresent, messageId);
                encryptionPartsValidator.validateEncryptionParts(message, soapEnvelopeElement, securityProfileConfiguration, attachmentsPresent, messageId);

            } catch (EbMS3Exception e) {
                throw new Fault(e);
            }
        }

        if (isSignalMessage) {
            // For signal messages, we skip the pre-validation of both signed parts and encrypted parts for now,
            // because:
            //
            // 1) For signed parts:
            // - the faults received as Soap responses appear to not be signed when the fault itself is related to a security misalignment - TODO: EDELIVERY-16217
            //
            // 2) For encrypted parts:
            // - Typically, there are no encrypted parts to check in the sync signal messages (received in a Soap response) as these messages don't contain a payload.
            //
            // - At this point in the interceptor chain, the encryptedData elements are already stripped from the SOAP message.
            // If we would like to pre-validate the encrypted parts for these signal messages too,
            // we would need to check the raw XML message content in the context and read it here to check the encrypted parts, which is not efficient.
            //
            LOG.debug("Skip pre-validation of security parts for SignalMessage");
        }
    }

    protected void throwFault(SoapMessage message, ErrorCode.EbMS3ErrorCode ebMS3ErrorCode, String errorMessage) {
        String messageId = LOG.getMDC(DomibusLogger.MDC_MESSAGE_ID);
        throw new Fault(EbMS3ExceptionBuilder.getInstance()
                .ebMS3ErrorCode(ebMS3ErrorCode)
                .message(errorMessage)
                .refToMessageId(StringUtils.isNotBlank(messageId) ? messageId : "unknown")
                .mshRole(MSHRole.SENDING)
                .build());
    }
}