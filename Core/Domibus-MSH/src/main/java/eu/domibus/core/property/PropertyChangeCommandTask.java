package eu.domibus.core.property;

import eu.domibus.api.cluster.Command;
import eu.domibus.api.cluster.CommandProperty;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.core.clustering.CommandTask;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * @author Cosmin Baciu
 * @since 4.2
 */
@Service
public class PropertyChangeCommandTask implements CommandTask {

    private static final DomibusLogger LOGGER = DomibusLoggerFactory.getLogger(PropertyChangeCommandTask.class);

    private final PropertyChangeManager propertyChangeManager;
    protected final DomainContextProvider domainContextProvider;

    public PropertyChangeCommandTask(PropertyChangeManager propertyChangeManager, DomainContextProvider domainContextProvider) {
        this.propertyChangeManager = propertyChangeManager;
        this.domainContextProvider = domainContextProvider;
    }

    @Override
    public boolean canHandle(String command) {
        return StringUtils.equalsIgnoreCase(Command.DOMIBUS_PROPERTY_CHANGE, command);
    }

    @Override
    public void execute(Map<String, String> properties) {
        LOGGER.debug("Property value change command");

        final String propName = properties.get(CommandProperty.PROPERTY_NAME);
        Domain domain = domainContextProvider.getCurrentDomainSafely();
        try {
            // the signal is an invalidation: this node reloads the durable store and re-resolves
            // through the ladder (the change listeners fire here too), never re-persisting it. The
            // store row's presence or absence is the change, so no transported value is needed
            propertyChangeManager.applyClusterPropertyChange(domain, propName);
            LOGGER.info("Applied cluster property change for [{}] on domain [{}]", propName, domain);
        } catch (Exception ex) {
            LOGGER.error("Error applying cluster property change for [{}] on domain [{}]", propName, domain, ex);
        }
    }
}
