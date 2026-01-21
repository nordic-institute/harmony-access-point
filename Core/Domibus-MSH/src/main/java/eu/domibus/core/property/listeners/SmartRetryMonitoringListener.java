package eu.domibus.core.property.listeners;

import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.core.ebms3.sender.retry.SmartRetryService;
import eu.domibus.ext.domain.ErrorDTO;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;

import java.util.List;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;
import static java.text.MessageFormat.format;

/**
 * Handles the change of the smart retry related properties.
 *
 * @author François Gautier
 * @since 5.2
 */
@Service
public class SmartRetryMonitoringListener implements DomibusPropertyChangeListener {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(SmartRetryMonitoringListener.class);

    private final SmartRetryService smartRetryService;

    public SmartRetryMonitoringListener(SmartRetryService smartRetryService) {
        this.smartRetryService = smartRetryService;
    }

    @Override
    public boolean handlesProperty(String propertyName) {
        return Strings.CI.equals(propertyName, DOMIBUS_SMART_RETRY_ENABLED) ||
                Strings.CI.equals(propertyName, DOMIBUS_MONITORING_CONNECTION_PARTY_ENABLED);
    }

    @Override
    public void propertyValueChanged(String domainCode, String propertyName, String propertyValue) {
        LOG.trace("Handling change of property [{}] to value [{}] for domain [{}]", propertyName, propertyValue, domainCode);
        List<ErrorDTO> errorDTOS = smartRetryService.validateSmartRetryProperties();
        if (CollectionUtils.isNotEmpty(errorDTOS)) {
            throw new DomibusPropertyException(
                    format("Invalid configuration for [{0}]: smart retry [{1}] requires connection monitoring [{2}] to be enabled.",
                            errorDTOS.stream().map(ErrorDTO::getMessage).toList(),
                                    DOMIBUS_SMART_RETRY_ENABLED,
                                    DOMIBUS_MONITORING_CONNECTION_PARTY_ENABLED));
        }
    }
}
