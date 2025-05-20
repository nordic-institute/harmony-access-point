package eu.domibus.core.ebms3.receiver.leg;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.api.pmode.PModeConstants;
import eu.domibus.api.security.SecurityProfile;
import eu.domibus.common.ErrorCode;
import eu.domibus.common.model.configuration.LegConfiguration;
import eu.domibus.core.ebms3.EbMS3Exception;
import eu.domibus.core.ebms3.EbMS3ExceptionBuilder;
import eu.domibus.core.message.MessageExchangeConfiguration;
import eu.domibus.core.pmode.provider.PModeProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.apache.cxf.binding.soap.SoapMessage;

/**
 * @author Thomas Dussart
 * @since 4.1
 */

public class ErrorSignalLegConfigurationExtractor extends AbstractSignalLegConfigurationExtractor {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(ErrorSignalLegConfigurationExtractor.class);

    private final PModeProvider pModeProvider;

    public ErrorSignalLegConfigurationExtractor(SoapMessage message, Ebms3Messaging messaging, PModeProvider pModeProvider) {
        super(message, messaging);
        this.pModeProvider = pModeProvider;
    }

    @Override
    protected String getMessageId() {
        return ebms3Messaging.getSignalMessage().getMessageInfo().getMessageId();
    }

    @Override
    protected void process(SecurityProfile securityProfile) throws EbMS3Exception {
        String refToMessageId = null;
        if (ebms3Messaging.getSignalMessage() != null && ebms3Messaging.getSignalMessage().getMessageInfo() != null) {
            refToMessageId = ebms3Messaging.getSignalMessage().getMessageInfo().getRefToMessageId();
        }

        String pmodeKey = (String) message.getExchange().get(PModeConstants.PMODE_KEY_CONTEXT_PROPERTY);
        LOG.trace("Extracting pmode key:[{}] from synchronous error signal in order to load the policy.", pmodeKey);
        if (StringUtils.isBlank(pmodeKey)) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message("Pmode key for synchronous error signal is null")
                    .refToMessageId(getMessageId())
                    .build();
        }

        MessageExchangeConfiguration exchangeConfig = MessageExchangeConfiguration.fromPmodeKey(pmodeKey);
        final LegConfiguration legConfiguration = this.pModeProvider.getLegConfigurationByName(exchangeConfig.getLeg());
        if (legConfiguration == null) {
            throw EbMS3ExceptionBuilder.getInstance()
                    .ebMS3ErrorCode(ErrorCode.EbMS3ErrorCode.EBMS_0003)
                    .message(String.format("Legconfiguration for synchronous error signal with pmode key:[%s] is null", pmodeKey))
                    .refToMessageId(refToMessageId)
                    .build();
        }
    }

//    @Override
//    public void accept(MessageLegConfigurationVisitor visitor) {
//        visitor.visit(this);
//    }


//    public void setpModeProvider(PModeProvider pModeProvider) {
//        this.pModeProvider = pModeProvider;
//    }
}
