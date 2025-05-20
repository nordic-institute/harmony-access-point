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

    private AbstractMessageLegConfigurationFactory next;

    public AbstractMessageLegConfigurationFactory chain(AbstractMessageLegConfigurationFactory next) {
        this.next = next;
        return this.next;
    }

    public LegConfigurationExtractor extractMessageConfiguration(final SoapMessage soapMessage, final Ebms3Messaging ebms3Messaging) {
        LegConfigurationExtractor configurationExtractor = getConfiguration(soapMessage, ebms3Messaging);
        if (configurationExtractor == null) {
            LOG.debug("Leg configuration extractor not found in [{}], trying next factory.", this.getClass().getName());
            configurationExtractor = executeNextFactory(soapMessage, ebms3Messaging);
        }
        if (configurationExtractor == null) {
            throw new IllegalStateException("Leg configuration extractor not found in any factory.");
        }
        return configurationExtractor;
    }

    abstract protected LegConfigurationExtractor getConfiguration(final SoapMessage soapMessage, final Ebms3Messaging ebms3Messaging);

    private LegConfigurationExtractor executeNextFactory(SoapMessage soapMessage, Ebms3Messaging messaging) {
        if (next != null) {
            return next.extractMessageConfiguration(soapMessage, messaging);
        } else {
            LOG.info("Leg configuration extractor not found in any factory.");
            return null;
        }
    }

}
