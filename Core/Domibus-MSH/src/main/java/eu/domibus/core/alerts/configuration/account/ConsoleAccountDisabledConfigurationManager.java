package eu.domibus.core.alerts.configuration.account;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.alerts.configuration.common.AlertConfigurationManager;
import eu.domibus.core.alerts.model.common.AlertType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED;

/**
 * Default alert config manager generated automatically for an alert type ( if not overridden)
 *
 * @author Ion Perpegel
 * @since 5.1
 */
@Component
@Scope(BeanDefinition.SCOPE_PROTOTYPE)
public class ConsoleAccountDisabledConfigurationManager
        extends AccountDisabledConfigurationManager
        implements AlertConfigurationManager {

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;

    public ConsoleAccountDisabledConfigurationManager(AlertType alertType) {
        super(alertType);
    }

    @Override
    protected boolean checkingAuthProviderEnabled() {
        return domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED);
    }
}
