package eu.domibus.core.message.pull;

import eu.domibus.api.model.MessageType;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.ebms3.sender.client.DispatchClientDefaultProvider;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.message.SoapEnvelopeValidator;
import eu.domibus.core.message.nonrepudiation.SaveRawEnvelopeInterceptor;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import jakarta.xml.soap.SOAPBody;
import jakarta.xml.soap.SOAPException;
import jakarta.xml.soap.SOAPMessage;
import jakarta.xml.ws.WebServiceException;
import org.apache.commons.lang3.BooleanUtils;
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
 *
 * Interceptor to validate the env:Body for outgoing UserMessages in case of a pull request.
 */
@Service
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

        MessageType messageType = (MessageType) message.getExchange().get(MSHDispatcher.MESSAGE_TYPE_OUT);

        if (messageType == MessageType.USER_MESSAGE) {
            LOG.debug("Validating the env:Body for outgoing UserMessage");

            SOAPMessage soapContent = message.getContent(SOAPMessage.class);
            SOAPBody soapBody = null;
            try {
                soapBody = soapContent.getSOAPBody();
            } catch (SOAPException e) {
                throw new WebServiceException("Error obtaining the SOAP Body from the outgoing message", e);
            }

            String outgoingUserMessageId = (String) message.getExchange().get(DispatchClientDefaultProvider.MESSAGE_ID);
            soapEnvelopeValidator.validateIfSoapBodyIsEmpty(soapBody, outgoingUserMessageId);
        }
    }

}
