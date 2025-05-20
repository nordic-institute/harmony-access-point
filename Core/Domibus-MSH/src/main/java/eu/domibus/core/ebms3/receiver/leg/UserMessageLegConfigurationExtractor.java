package eu.domibus.core.ebms3.receiver.leg;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.model.MSHRole;
import eu.domibus.api.model.MessageType;
import eu.domibus.api.model.ProcessingType;
import eu.domibus.api.model.UserMessage;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.mapper.Ebms3Converter;
import eu.domibus.core.ebms3.sender.client.MSHDispatcher;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.cxf.binding.soap.SoapMessage;

import static eu.domibus.logging.DomibusLogger.MDC_MESSAGE_ID;
import static eu.domibus.logging.DomibusLogger.MDC_MESSAGE_ROLE;

/**
 * @author Thomas Dussart
 * @since 3.3
 * <p>
 * Loading legconfiguration for an incoming usermessage.
 */

public class UserMessageLegConfigurationExtractor extends AbstractLegConfigurationExtractor {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(UserMessageLegConfigurationExtractor.class);


    private final PModeProvider pModeProvider;
    private final Ebms3Converter ebms3Converter;

    public UserMessageLegConfigurationExtractor(SoapMessage message, Ebms3Messaging messaging, PModeProvider pModeProvider, Ebms3Converter ebms3Converter) {
        super(message, messaging);
        this.pModeProvider = pModeProvider;
        this.ebms3Converter = ebms3Converter;
    }

    @Override
    protected String getMessageId() {
        return ebms3Messaging.getUserMessage().getMessageInfo().getMessageId();
    }

    @Override
    public void extractMessageConfiguration(SecurityProfile securityProfile) throws EbMS3Exception {
        message.put(MSHDispatcher.MESSAGE_TYPE_IN, MessageType.USER_MESSAGE);
        message.put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.SIGNAL_MESSAGE);
        message.getExchange().put(MSHDispatcher.MESSAGE_TYPE_IN, MessageType.USER_MESSAGE);
        message.getExchange().put(MSHDispatcher.MESSAGE_TYPE_OUT, MessageType.SIGNAL_MESSAGE);

        final MessageExchangeConfiguration exchangeConfig = getMessageExchangeConfiguration(securityProfile);
        setUpMessage(exchangeConfig);
    }

    protected MessageExchangeConfiguration getMessageExchangeConfiguration(SecurityProfile securityProfile) throws EbMS3Exception {
        final UserMessage userMessage = ebms3Converter.convertFromEbms3(ebms3Messaging.getUserMessage());
        LOG.putMDC(MDC_MESSAGE_ID, userMessage.getMessageId());
        LOG.putMDC(MDC_MESSAGE_ROLE, userMessage.getMshRole().getRole().name());

        //TODO: EDELIVERY-14841: update DynamicDiscoveryPModeProvider.findUserMessageExchangeContext() to implement the method containing the SecurityProfile parameter as well
        //until then temporarily disable the support for multiple legs with same configuration but different security profiles

        ProcessingType processingType = ProcessingType.PUSH; // this is an incoming userMessage, so it is always PUSH

        // FIXME: This does not work for signalmessages,
        // but if this was a signalMessage we would not be here (in this LegConfigurationExtractor) anyway
        return this.pModeProvider.findUserMessageExchangeContext(userMessage, MSHRole.RECEIVING, processingType, securityProfile);
    }

//    @Override
//    public void accept(MessageLegConfigurationVisitor visitor) {
//        visitor.visit(this);
//    }

//    public void setpModeProvider(PModeProvider pModeProvider) {
//        this.pModeProvider = pModeProvider;
//    }
//
//    public void setEbms3Converter(Ebms3Converter ebms3Converter) {
//        this.ebms3Converter = ebms3Converter;
//    }
}
