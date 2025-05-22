//package eu.domibus.core.ebms3.receiver.leg;
//
//import eu.domibus.api.ebms3.model.Ebms3Messaging;
//import eu.domibus.core.message.MessageExchangeService;
//import eu.domibus.core.message.UserMessageDao;
//import eu.domibus.core.pmode.provider.PModeProvider;
//import org.apache.cxf.binding.soap.SoapMessage;
//import org.springframework.beans.factory.annotation.Qualifier;
//import org.springframework.beans.factory.config.BeanDefinition;
//import org.springframework.context.annotation.Scope;
//import org.springframework.stereotype.Component;
//
///**
// * @author Thomas Dussart
// * @since 3.3
// */
//
//@Component
//@Qualifier("clientInReceiptLegConfigurationFactory")
//@Scope(BeanDefinition.SCOPE_PROTOTYPE)
//public class ClientInReceiptLegConfigurationFactory extends AbstractMessageLegConfigurationFactory {
//
//    private final UserMessageDao userMessageDao;
//    private final PModeProvider pModeProvider;
//
//    public ClientInReceiptLegConfigurationFactory(UserMessageDao userMessageDao, PModeProvider pModeProvider) {
//        this.userMessageDao = userMessageDao;
//        this.pModeProvider = pModeProvider;
//    }
//
//    @Override
//    protected LegConfigurationExtractor getConfiguration(SoapMessage soapMessage, Ebms3Messaging messaging) {
//        ReceiptLegConfigurationExtractor receiptLegConfigurationExtractor = null;
//        if (messaging.getSignalMessage().getReceipt() != null) {
//            receiptLegConfigurationExtractor = new ReceiptLegConfigurationExtractor(soapMessage, messaging, userMessageDao, pModeProvider);
//        }
//        return receiptLegConfigurationExtractor;
//    }
//}
