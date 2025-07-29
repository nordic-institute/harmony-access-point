package eu.domibus.core.ebms3.receiver.leg;

import eu.domibus.api.ebms3.model.Ebms3Messaging;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.cxf.binding.soap.SoapMessage;

/**
 * @author Thomas Dussart
 * @since 3.3
 */

public abstract class AbstractMessageLegConfigurationFactory implements MessageLegConfigurationFactory {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(AbstractMessageLegConfigurationFactory.class);

    // TODO: remove the nextFactory field and the chain method EDELIVERY-15202
    private AbstractMessageLegConfigurationFactory nextFactory;

    public AbstractMessageLegConfigurationFactory chain(AbstractMessageLegConfigurationFactory next) {
        this.nextFactory = next;
        return this.nextFactory;
    }

    public LegConfigurationExtractor getConfigurationExtractor(final SoapMessage soapMessage, final Ebms3Messaging ebms3Messaging) {
        LegConfigurationExtractor configurationExtractor = doGetConfigurationExtractor(soapMessage, ebms3Messaging);
        if (configurationExtractor == null) {
            LOG.debug("Leg configuration extractor not found in [{}], trying next factory.", this.getClass().getName());
            configurationExtractor = executeNextFactory(soapMessage, ebms3Messaging);
        }
        if (configurationExtractor == null) {
            throw new IllegalStateException("Leg configuration extractor not found in any factory.");
        }
        return configurationExtractor;
    }

    abstract protected LegConfigurationExtractor doGetConfigurationExtractor(final SoapMessage soapMessage, final Ebms3Messaging ebms3Messaging);

    private LegConfigurationExtractor executeNextFactory(SoapMessage soapMessage, Ebms3Messaging messaging) {
        if (nextFactory != null) {
            return nextFactory.getConfigurationExtractor(soapMessage, messaging);
        } else {
            LOG.info("Leg configuration extractor not found in any factory.");
            return null;
        }
    }

}
