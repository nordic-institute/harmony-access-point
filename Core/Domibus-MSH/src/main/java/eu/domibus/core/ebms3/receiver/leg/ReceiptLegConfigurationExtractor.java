package eu.domibus.core.ebms3.receiver.leg;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.message.acknowledge.MessageAcknowledgeException;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.message.MessageExchangeService;
import eu.domibus.core.message.UserMessageDao;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.cxf.binding.soap.SoapMessage;

/**
 * @author Thomas Dussart
 * @since 3.3
 */

public class ReceiptLegConfigurationExtractor extends AbstractSignalLegConfigurationExtractor {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ReceiptLegConfigurationExtractor.class);

    private final UserMessageDao userMessageDao;
    private final PModeProvider pModeProvider;

    public ReceiptLegConfigurationExtractor(SoapMessage message, Ebms3Messaging messaging, UserMessageDao userMessageDao,
                                            PModeProvider pModeProvider) {
        super(message, messaging);
        this.userMessageDao = userMessageDao;
        this.pModeProvider = pModeProvider;
    }

    @Override
    protected String getMessageId() {
        return ebms3Messaging.getSignalMessage().getMessageInfo().getMessageId();
    }

    @Override
    protected void process(SecurityProfile securityProfile) throws EbMS3Exception {
        LOG.debug("Extracting configuration for receipt");
        String messageId = ebms3Messaging.getSignalMessage().getMessageInfo().getRefToMessageId();
        //@thom check it the MessageAcknowledge service is not a better choice here. The getMessage is not exposed via the api.
        final UserMessage userMessage = userMessageDao.findByMessageId(messageId, MSHRole.SENDING);
        if (userMessage == null) {
            throw new MessageAcknowledgeException(DomibusCoreErrorCode.DOM_001, "Message with ID [" + messageId + "] does not exist");
        }
        MessageExchangeConfiguration exchangeConfig;
        if(userMessage.isSplitAndJoin()) {
            // FIXME: split and join with pull - EDELIVERY-4092
            exchangeConfig = pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, ProcessingType.PUSH);
            LOG.debug("Exchange context (split and join context): [{}]", exchangeConfig);
        } else {
            exchangeConfig = pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.SENDING, ProcessingType.PULL);
            LOG.debug("Exchange context (pull exchange): [{}]", exchangeConfig);
        }
        setUpMessage(exchangeConfig);
    }

//    @Override
//    public void accept(MessageLegConfigurationVisitor visitor) {
//        visitor.visit(this);
//    }

//    public void setUserMessageDao(UserMessageDao userMessageDao) {
//        this.userMessageDao = userMessageDao;
//    }
//
//    public void setpModeProvider(PModeProvider pModeProvider) {
//        this.pModeProvider = pModeProvider;
//    }
//
//    public void setMessageExchangeService(MessageExchangeService messageExchangeService) {
//        this.messageExchangeService = messageExchangeService;
//    }
}
