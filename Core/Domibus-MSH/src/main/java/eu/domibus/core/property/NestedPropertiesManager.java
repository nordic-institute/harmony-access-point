package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static eu.domibus.api.property.DomibusPropertyMetadata.NAME_SEPARATOR;

/**
 * Responsible with nested properties management
 *
 * @author Ion Perpegel
 * @since 5.0
 */
@Service
public class NestedPropertiesManager {
    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(NestedPropertiesManager.class);

    protected ConfigurableEnvironment environment;

    PropertyProviderHelper propertyProviderHelper;

    public NestedPropertiesManager(ConfigurableEnvironment environment, PropertyProviderHelper propertyProviderHelper) {
        this.environment = environment;
        this.propertyProviderHelper = propertyProviderHelper;
    }

    public List<String> getNestedProperties(DomibusPropertyMetadata propMeta) {
        return getNestedProperties(null, propMeta);
    }

    protected List<String> getNestedProperties(Domain domain, DomibusPropertyMetadata propertyMetadata) {
        String propertyPrefix = getPropertyPrefix(domain, propertyMetadata);
        LOG.debug("Getting nested properties for prefix [{}]", propertyPrefix);

        Set<String> result = getFirstLevelProperties(propertyPrefix);

        //adding the fallback properties in case of multi-tenancy
        if (propertyProviderHelper.isMultiTenantAware() && propertyMetadata.isWithFallback()) {
            String fallbackPropertyPrefix = propertyMetadata.getName() + ".";
            Set<String> fallbackPropertiesStartingWithPrefix = getFirstLevelProperties(fallbackPropertyPrefix);

            if(CollectionUtils.isNotEmpty(fallbackPropertiesStartingWithPrefix)) {
                LOG.debug("Adding fallback properties [{}] starting with prefix [{}]", fallbackPropertiesStartingWithPrefix, fallbackPropertyPrefix);
                result.addAll(fallbackPropertiesStartingWithPrefix);
            }
        }

        return new ArrayList<>(result);
    }

    private Set<String> getFirstLevelProperties(String propertyPrefix) {
        Set<String> propertiesStartingWithPrefix = propertyProviderHelper.filterPropertyNames(property -> StringUtils.startsWith(property, propertyPrefix));
        if (CollectionUtils.isEmpty(propertiesStartingWithPrefix)) {
            LOG.debug("No properties found starting with prefix [{}]", propertyPrefix);
            return new HashSet<>();
        }

        LOG.debug("Getting the first level properties only from properties [{}] starting with prefix [{}], ", propertiesStartingWithPrefix, propertyPrefix);
        Set<String> result = propertiesStartingWithPrefix.stream()
                .map(property -> StringUtils.substringAfter(property, propertyPrefix))
                .collect(Collectors.toSet());
        if (CollectionUtils.isNotEmpty(result)) {
            LOG.debug("Found first level properties [{}] starting with prefix [{}]", result, propertyPrefix);
        }
        return result;
    }

    protected String getPropertyPrefix(Domain domain, DomibusPropertyMetadata propertyMetadata) {
        String propPrefix = computePropertyPrefix(domain, propertyMetadata);
        if (propPrefix != null) {
            String result = propPrefix + NAME_SEPARATOR;
            LOG.debug("Calculated the property prefix as [{}] for domain [{}] and property [{}].", result, domain, propertyMetadata.getName());
            return result;
        }
        LOG.debug("Calculated the property prefix as null for domain [{}] and property [{}].", domain, propertyMetadata.getName());
        return null;
    }

    /**
     * Composes the property name based on the property usage, domain and name itself
     * <p>
     * Eg. Given domain code = digit and property prefix = jmsplugin.queue.reply.routing it will return digit.jmsplugin.queue.reply.routing
     *
     * @param domain           The domain for which the property
     * @param propertyMetadata
     * @return
     */
    protected String computePropertyPrefix(Domain domain, DomibusPropertyMetadata propertyMetadata) {
        String propertyName = propertyMetadata.getName();
        //prop is only global so the current domain doesn't matter
        if (propertyMetadata.isOnlyGlobal()) {
            LOG.trace("Property [{}] is only global (so the current domain doesn't matter) thus returning the original name.", propertyName);
            return propertyName;
        }

        //single-tenancy mode
        if (!propertyProviderHelper.isMultiTenantAware()) {
            LOG.trace("Single tenancy mode: thus returning the original name for property [{}]", propertyName);
            return propertyName;
        }

        //multi-tenancy mode
        //domain or super property or a combination of 2
        Domain currentDomain = domain != null ? domain : propertyProviderHelper.getCurrentDomain();
        //we have a domain in context so try a domain property
        if (currentDomain != null) {
            if (propertyMetadata.isDomain()) {
                LOG.trace("In multi-tenancy mode, property [{}] has domain usage, thus returning the property key for domain [{}].", propertyName, currentDomain);
                return propertyProviderHelper.getPropertyKeyForDomain(currentDomain, propertyName);
            }
            LOG.error("Property [{}] is not applicable for a specific domain so null was returned.", propertyName);
            return null;
        }
        //current domain being null, it is super or global property (but not both)
        if (propertyMetadata.isGlobal()) {
            LOG.trace("In multi-tenancy mode, property [{}] has global usage, thus thus returning the original name.", propertyName);
            return propertyName;
        }
        if (propertyMetadata.isSuper()) {
            LOG.trace("In multi-tenancy mode, property [{}] has super usage, thus returning the property key for super.", propertyName);
            return propertyProviderHelper.getPropertyKeyForSuper(propertyName);
        }
        LOG.error("Property [{}] is not applicable for super users so null was returned.", propertyName);
        return null;
    }

}
