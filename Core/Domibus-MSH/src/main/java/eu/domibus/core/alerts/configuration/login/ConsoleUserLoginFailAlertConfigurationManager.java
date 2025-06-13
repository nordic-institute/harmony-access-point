package eu.domibus.core.alerts.configuration.login;

import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.alerts.configuration.common.AlertConfigurationManager;
import eu.domibus.core.alerts.configuration.common.AlertModuleConfigurationBase;
import eu.domibus.core.alerts.configuration.common.BaseConfigurationManager;
import eu.domibus.core.alerts.model.common.AlertType;
import eu.domibus.logging.DomibusLoggerFactory;
import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED;

/**
 * Custom manager for console users because we need to check for external authentication
 *
 * @author Ion Perpegel
 * @since 5.1
 */
@Component
@Scope(BeanDefinition.SCOPE_PROTOTYPE)
public class ConsoleUserLoginFailAlertConfigurationManager extends BaseConfigurationManager<AlertModuleConfigurationBase>
        implements AlertConfigurationManager {

    private static final Logger LOG = DomibusLoggerFactory.getLogger(ConsoleUserLoginFailAlertConfigurationManager.class);

    @Autowired
    private DomibusPropertyProvider domibusPropertyProvider;


    public ConsoleUserLoginFailAlertConfigurationManager(AlertType alertType) {
        super(alertType);
    }

    @Override
    protected AlertModuleConfigurationBase createNewInstance(AlertType alertType) {
        return new AlertModuleConfigurationBase(alertType);
    }

    @Override
    public AlertModuleConfigurationBase readConfiguration() {
        if (domibusPropertyProvider.getBooleanProperty(DOMIBUS_SECURITY_EXT_AUTH_PROVIDER_ENABLED)) {
            LOG.debug("[{}] module is inactive for the following reason: external authentication provider is enabled", alertType.getTitle());
            return createNewInstance(alertType);
        }

        return super.readConfiguration();
    }

}
