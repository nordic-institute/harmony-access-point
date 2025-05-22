//package eu.domibus.core.ebms3.receiver.leg;
//
//import eu.domibus.api.ebms3.model.Ebms3Messaging;
//import eu.domibus.api.ebms3.model.Ebms3SignalMessage;
//import eu.domibus.core.pmode.provider.PModeProvider;
//import org.apache.commons.collections.CollectionUtils;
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
//@Qualifier("errorSignalConfigurationFactory")
//@Scope(BeanDefinition.SCOPE_PROTOTYPE)
//public class ErrorSignalConfigurationFactory extends AbstractMessageLegConfigurationFactory {
//
//    private final PModeProvider pModeProvider;
//
//    public ErrorSignalConfigurationFactory(PModeProvider pModeProvider) {
//        this.pModeProvider = pModeProvider;
//    }
//
//    @Override
//    protected LegConfigurationExtractor getConfiguration(SoapMessage soapMessage, Ebms3Messaging messaging) {
//        ErrorSignalLegConfigurationExtractor errorSignalLegConfigurationExtractor = null;
//        if (handleError(messaging.getSignalMessage())) {
//            errorSignalLegConfigurationExtractor = new ErrorSignalLegConfigurationExtractor(soapMessage, messaging, pModeProvider);
//        }
//        return errorSignalLegConfigurationExtractor;
//    }
//
//    protected boolean handleError(Ebms3SignalMessage signalMessage) {
//        if (CollectionUtils.isEmpty(signalMessage.getError())) {
//            return false;
//        }
//        return true;
//    }
//}
