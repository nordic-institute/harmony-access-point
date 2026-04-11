package eu.domibus.core.ebms3.receiver.leg;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.core.ebms3.mapper.Ebms3Converter;
import eu.domibus.core.pmode.provider.PModeProvider;
import org.apache.cxf.binding.soap.SoapMessage;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * @author Thomas Dussart
 * @since 3.3
 */

@Component
@Qualifier("userMessageLegConfigurationFactory")
@Scope(BeanDefinition.SCOPE_PROTOTYPE)
public class UserMessageLegConfigurationFactory extends AbstractMessageLegConfigurationFactory {

    private final PModeProvider pModeProvider;
    private final Ebms3Converter ebms3Converter;

    public UserMessageLegConfigurationFactory(PModeProvider pModeProvider, Ebms3Converter ebms3Converter) {
        this.pModeProvider = pModeProvider;
        this.ebms3Converter = ebms3Converter;
    }

    @Override
    protected LegConfigurationExtractor doGetConfigurationExtractor(SoapMessage soapMessage, Ebms3Messaging messaging) {
        LegConfigurationExtractor legConfigurationExtractor = null;
        if (messaging.getUserMessage() != null) {
            legConfigurationExtractor = new UserMessageLegConfigurationExtractor(soapMessage, messaging, pModeProvider, ebms3Converter);
        }
        return legConfigurationExtractor;
    }
}
