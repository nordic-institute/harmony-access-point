package eu.domibus.core.message.nonrepudiation;

import eu.domibus.api.model.MessageType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.message.UserMessageContextKeyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapMessage;
import org.apache.cxf.binding.soap.interceptor.AbstractSoapInterceptor;
import org.apache.cxf.binding.soap.interceptor.SoapOutInterceptor;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.phase.Phase;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.xml.soap.SOAPMessage;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_NONREPUDIATION_AUDIT_ACTIVE;

/**
 * Interceptor to save the raw xml envelope of a signal message.
 * The non repudiation mechanism needs the raw message at the end of the interceptor queue,
 * as it needs the security header added
 *
 * @author Ion Perpegel
 * @since 5.0
 */
@Service
public class SaveRawEnvelopeInterceptor extends AbstractSoapInterceptor {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SaveRawEnvelopeInterceptor.class);

    @Autowired
    NonRepudiationService nonRepudiationService;

    @Autowired
    protected UserMessageContextKeyProvider userMessageContextKeyProvider;

    @Autowired
    protected DomibusPropertyProvider domibusPropertyProvider;

    public SaveRawEnvelopeInterceptor() {
        super(Phase.WRITE_ENDING);
        addAfter(SoapOutInterceptor.SoapOutEndingInterceptor.class.getName());
    }

    @Override
    public void handleMessage(SoapMessage message) throws Fault {
        if (!domibusPropertyProvider.getBooleanProperty(DOMIBUS_NONREPUDIATION_AUDIT_ACTIVE)) {
            LOG.debug("Skip saving the outgoing message raw xml envelope: {} is not set", DOMIBUS_NONREPUDIATION_AUDIT_ACTIVE);
            return;
        }

        LOG.debug("Saving raw xml envelope of outgoing message");

        final SOAPMessage jaxwsMessage = message.getContent(SOAPMessage.class);

        String userMessageId = (String) message.getExchange().get(UserMessage.MESSAGE_ID_CONTEXT_PROPERTY);
        String userMessageEntityIdValue = (String) message.getExchange().get(UserMessage.USER_MESSAGE_ID_KEY_CONTEXT_PROPERTY);
        boolean duplicateMessage = BooleanUtils.toBoolean(userMessageContextKeyProvider.getKeyFromTheCurrentMessage(UserMessage.USER_MESSAGE_DUPLICATE_KEY));

        if (StringUtils.isBlank(userMessageEntityIdValue) || duplicateMessage) {
            LOG.debug("Skip saving the outgoing message raw xml envelope");
            return;
        }

        try {
            Long userMessageEntityId = Long.valueOf(userMessageEntityIdValue);
            MessageType messageType = (MessageType) message.getExchange().get(MSHDispatcher.MESSAGE_TYPE_OUT);

            if (messageType == MessageType.USER_MESSAGE) {
                nonRepudiationService.saveUserMessageRawEnvelope(jaxwsMessage, userMessageEntityId);
            } else {
                nonRepudiationService.saveSignalMessageRawEnvelope(jaxwsMessage, userMessageEntityId);
            }
            LOG.debug("Saved the outgoing message envelope for user message id [{}], entity id [{}]", userMessageId, userMessageEntityId);
        } catch (Exception e) { //saving the raw envelope should not prevent the successful exchange of messages
            LOG.error("Could not save outgoing message raw envelope for message entity id [{}]", userMessageEntityIdValue, e);
        }
    }

}
