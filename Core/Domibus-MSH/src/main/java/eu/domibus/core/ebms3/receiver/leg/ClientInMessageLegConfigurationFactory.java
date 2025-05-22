//package eu.domibus.core.ebms3.receiver.leg;
//
//import eu.domibus.api.ebms3.model.Ebms3Messaging;
//import eu.domibus.logging.DomibusLogger;
//import eu.domibus.logging.DomibusLoggerFactory;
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
//@Qualifier("clientInMessageLegConfigurationFactory")
//@Scope(BeanDefinition.SCOPE_PROTOTYPE)
//public class ClientInMessageLegConfigurationFactory implements MessageLegConfigurationFactory {
//    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ClientInMessageLegConfigurationFactory.class);
//
//    private final UserMessageLegConfigurationFactory userMessageLegConfigurationFactory;
//
//    private final ClientInReceiptLegConfigurationFactory clientInReceiptLegConfigurationFactory;
//
//    private final ErrorSignalConfigurationFactory errorSignalConfigurationFactory;
//
//    public ClientInMessageLegConfigurationFactory(UserMessageLegConfigurationFactory userMessageLegConfigurationFactory, ClientInReceiptLegConfigurationFactory clientInReceiptLegConfigurationFactory, ErrorSignalConfigurationFactory errorSignalConfigurationFactory) {
//        this.userMessageLegConfigurationFactory = userMessageLegConfigurationFactory;
//        this.clientInReceiptLegConfigurationFactory = clientInReceiptLegConfigurationFactory;
//        this.errorSignalConfigurationFactory = errorSignalConfigurationFactory;
//
//        init();
//    }
//
//
//    void init() {
//        userMessageLegConfigurationFactory.
//                chain(clientInReceiptLegConfigurationFactory).
//                chain(errorSignalConfigurationFactory);
//    }
//
//    @Override
//    public LegConfigurationExtractor extractMessageConfiguration(SoapMessage soapMessage, Ebms3Messaging messaging) {
//        LegConfigurationExtractor legConfigurationExtractor = userMessageLegConfigurationFactory.extractMessageConfiguration(soapMessage, messaging);
//        if (legConfigurationExtractor == null) {
//            LOG.error("LegConfigurationExtractor not found for incoming message with id [{}]", messaging.getId());
//        }
//        return legConfigurationExtractor;
//    }
//}
