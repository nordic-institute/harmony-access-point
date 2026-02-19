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
import jakarta.xml.soap.SOAPEnvelope;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.binding.soap.interceptor.AbstractSoapInterceptor;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.ws.security.wss4j.WSS4JInInterceptor;
import org.springframework.stereotype.Component;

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
        SecurityProfileConfiguration securityProfileConfiguration = (SecurityProfileConfiguration) message.getExchange().get(PModeConstants.SECURITY_PROFILE_CONFIGURATION);
        if (securityProfileConfiguration == null) {
            throwFault(message, ErrorCode.EbMS3ErrorCode.EBMS_0010, "No valid security configuration found");
            return;
        }

        if (securityProfileConfiguration.isSignatureEnabled() || securityProfileConfiguration.isEncryptionEnabled()) {
            LOG.debug("Performing pre-validation of security elements");

            final SOAPMessage saajMessage = message.getContent(jakarta.xml.soap.SOAPMessage.class);
            if (saajMessage == null) {
                throwFault(message, ErrorCode.EbMS3ErrorCode.EBMS_0010, "SOAP Message reading error");
                return;
            }

            final SOAPEnvelope soapEnvelopeElement;
            try {
                soapEnvelopeElement = saajMessage.getSOAPPart().getEnvelope();
            } catch (SOAPException e) {
                LOG.error("Could not read SOAP Message envelope for validation", e);
                throwFault(message, ErrorCode.EbMS3ErrorCode.EBMS_0010, "SOAP Message envelope reading error");
                return;
            }

            final String messageId = LOG.getMDC(DomibusLogger.MDC_MESSAGE_ID);
            boolean attachmentsPresent = soapUtil.attachmentExists(message);

            if (securityProfileConfiguration.isSignatureEnabled()) {
                LOG.debug("Signature validation is enabled, validating signature parts");
                try {
                    signaturePartsValidator.validateSignatureParts(message, soapEnvelopeElement, securityProfileConfiguration, attachmentsPresent, messageId);
                } catch (EbMS3Exception e) {
                    throw new Fault(e);
                }
            }

            if (securityProfileConfiguration.isEncryptionEnabled()) {
                final boolean isUserMessage;
                try {
                    isUserMessage = soapEnvelopeElement.getHeader() != null && soapEnvelopeElement.getHeader().getChildElements(ObjectFactory._UserMessage_QNAME).hasNext();
                } catch (SOAPException e) {
                    LOG.error("Could not read SOAP Message envelope for validation", e);
                    throwFault(message, ErrorCode.EbMS3ErrorCode.EBMS_0010, "SOAP Message envelope reading error");
                    return;
                }

                if (isUserMessage) {
                    LOG.debug("Encryption validation is enabled, validating encryption parts for UserMessage");
                    try {
                        encryptionPartsValidator.validateEncryptionParts(message, soapEnvelopeElement, securityProfileConfiguration, attachmentsPresent, messageId);
                    } catch (EbMS3Exception e) {
                        throw new Fault(e);
                    }
                } else {
                    // Typically, there are no encrypted parts to check in the sync signal messages received.
                    //
                    // At this point in the interceptor chain, the encryptedData elements are already stripped from the SOAP message,
                    // so we cannot check the encrypted parts for signal messages here.
                    // If we would like to pre-validate the encrypted parts for these signal messages too,
                    // we would need to check the raw XML message content in the context and read it here to check the encrypted parts, which is not efficient.
                    //
                    // For now, we skip the pre-validation of encrypted parts for signal messages.
                    LOG.debug("Skip pre-validation of encryption parts for SignalMessage");
                }
            }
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