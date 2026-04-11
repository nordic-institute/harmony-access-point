package eu.domibus.core.message.pull;

import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.sender.client.DispatchClientDefaultProvider;
import eu.domibus.core.message.SoapEnvelopeValidator;
import eu.domibus.core.message.nonrepudiation.SaveRawEnvelopeInterceptor;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.xml.soap.SOAPEnvelope;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.WebServiceException;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.binding.soap.interceptor.AbstractSoapInterceptor;
import org.apache.cxf.binding.soap.interceptor.SoapOutInterceptor;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.phase.Phase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * @author Cosmin Baciu
 * @since 5.2
 * <p>
 * Interceptor to validate the env:Body for outgoing UserMessages in case of a pull request.
 */
@Service("soapEnvelopeBodyValidatorOutInterceptor")
public class SoapEnvelopeBodyValidatorOutInterceptor extends AbstractSoapInterceptor {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SoapEnvelopeBodyValidatorOutInterceptor.class);

    @Autowired
    protected SoapEnvelopeValidator soapEnvelopeValidator;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    public SoapEnvelopeBodyValidatorOutInterceptor() {
        super(Phase.WRITE_ENDING);
        addBefore(SaveRawEnvelopeInterceptor.class.getName());
        addAfter(SoapOutInterceptor.SoapOutEndingInterceptor.class.getName());
    }

    @Override
    public void handleMessage(SoapMessage message) throws Fault {
        final Boolean isSoapBodyCheckEnabled = domibusPropertyProvider.getBooleanProperty(DomibusPropertyMetadataManagerSPI.DOMIBUS_EBMS3_SOAP_BODY_VALIDATION_ENABLED);
        if (BooleanUtils.isFalse(isSoapBodyCheckEnabled)) {
            LOG.debug("SOAP Body validation is disabled, skipping the check");
            return;
        }

        LOG.debug("Validating the env:Body for outgoing message");

        SOAPMessage soapContent = message.getContent(SOAPMessage.class);
        if (soapContent == null || soapContent.getSOAPPart() == null) {
            LOG.debug("No SOAP content found in the outgoing message, skipping the SOAP Body validation");
            return;
        }

        SOAPEnvelope soapEnvelope = null;
        try {
            soapEnvelope = soapContent.getSOAPPart().getEnvelope();
        } catch (SOAPException e) {
            throw new WebServiceException("Error obtaining the SOAP Body from the outgoing message", e);
        }

        if (soapEnvelope == null) {
            LOG.debug("No SOAP Body found in the outgoing message, skipping the SOAP Body validation");
            return;
        }

        String outgoingUserMessageId = getMessageId(message);
        try {
            soapEnvelopeValidator.validateIfSoapBodyIsEmpty(soapEnvelope, outgoingUserMessageId);
        } catch (EbMS3Exception e) {
            throw new Fault(e);
        }
    }

    protected String getMessageId(SoapMessage message) {
        String outgoingUserMessageId = (String) message.getExchange().get(DispatchClientDefaultProvider.MESSAGE_ID);
        if (StringUtils.isNotBlank(outgoingUserMessageId)) {
            LOG.debug("Using outgoing user message id [{}] from the exchange as message id for logging purposes", outgoingUserMessageId);
            return outgoingUserMessageId;
        }

        LOG.debug("Falling back to message id from MDC for logging purposes");
        return LOG.getMDC(DomibusLogger.MDC_MESSAGE_ID);
    }

}
