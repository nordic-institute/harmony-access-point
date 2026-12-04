package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.core.property.vault.DomibusVaultPropertyProvider;
import eu.domibus.core.property.vault.PropertyVaultHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.edelivery.vault.api.VaultApi;
import eu.europa.ec.edelivery.vault.api.VaultProperty;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.stereotype.Service;

/**
 * Responsible for retrieving the values for the internal properties
 *
 * @author Ion Perpegel
 * @since 5.0
 */
@Service
public class PropertyRetrieveManager {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PropertyRetrieveManager.class);

    private final ConfigurableEnvironment environment;
    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;
    private final PropertyProviderHelper propertyProviderHelper;
    private final DomibusVaultPropertyProvider domibusVaultPropertyProvider;
    private final PropertyVaultHelper propertyVaultHelper;
    private final HarmonyPasswordResolver harmonyPasswordResolver;

    public PropertyRetrieveManager(ConfigurableEnvironment environment,
                                   GlobalPropertyMetadataManager globalPropertyMetadataManager,
                                   PropertyProviderHelper propertyProviderHelper,
                                   PropertyVaultHelper propertyVaultHelper,
                                   DomibusVaultPropertyProvider domibusVaultPropertyProvider,
                                   HarmonyPasswordResolver harmonyPasswordResolver
    ) {
        this.environment = environment;
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
        this.propertyProviderHelper = propertyProviderHelper;
        this.domibusVaultPropertyProvider = domibusVaultPropertyProvider;
        this.propertyVaultHelper = propertyVaultHelper;
        this.harmonyPasswordResolver = harmonyPasswordResolver;
    }

    public String getInternalProperty(String propertyName) {
        // we do not use domainContextProvider.getCurrentDomain() to avoid cyclic dependency
        Domain currentDomain = propertyProviderHelper.getCurrentDomain();
        return getInternalProperty(currentDomain, propertyName);
    }

    /** Retrieves the effective text without the dispatcher cache. */
    public String getInternalProperty(Domain domain, String propertyName) {
        return HarmonyResolvedValue.textOf(resolveInternalProperty(domain, propertyName));
    }

    /** Retrieves the effective value and its decryption tier without the dispatcher cache. */
    public HarmonyResolvedValue resolveInternalProperty(Domain domain, String propertyName) {
        DomibusPropertyMetadata prop = globalPropertyMetadataManager.getPropertyMetadata(propertyName);

        //prop is only global, so the current domain doesn't matter
        if (prop.isOnlyGlobal()) {
            LOG.trace("Property [{}] is only global (so the current domain doesn't matter) thus retrieving the global value", propertyName);
            return getGlobalProperty(prop, domain);
        }

        //single-tenancy mode
        // using internal method to avoid cyclic dependency
        if (!propertyProviderHelper.isMultiTenantAware()) {
            LOG.trace("Single tenancy mode: thus retrieving the global value for property [{}]", propertyName);
            return getGlobalProperty(prop, domain);
        }

        //multi-tenancy mode
        //domain or super property or a combination of 2
        //we have a domain in context so try a domain property
        if (domain != null) {
            if (prop.isDomain()) {
                LOG.trace("In multi-tenancy mode, property [{}] has domain usage, thus retrieving the domain value.", propertyName);
                return getDomainOrDefaultValue(prop, domain);
            }
            throw new DomibusPropertyException(
                    String.format("Property [%s] is not applicable for a specific domain (it is global or super) for domain [%s].", propertyName, domain));
        }
        //current domain being null, it is super or global property (but not both)
        if (prop.isGlobal()) {
            LOG.trace("In multi-tenancy mode, property [{}] has global usage, thus retrieving the global value.", propertyName);
            return getGlobalProperty(prop, domain);
        }
        if (prop.isSuper()) {
            LOG.trace("In multi-tenancy mode, property [{}] has super usage, thus retrieving the super value.", propertyName);
            return getSuperOrDefaultValue(prop);
        }
        throw new DomibusPropertyException(
                String.format("Property [%s] is not applicable for global or super usage (as current domain is null).", propertyName));
    }

    /**
     * Retrieves the property value from the Vault if the property is a secret and the Vault is active. Otherwise it retrieves the property value from the environment.
     *
     * @param propertyKey The propertyName value is the property name including the domain as prefix eg for a property named domibus.property1 and domain domain1 the property key will be domain1.domibus.property1
     * @param domain      The current domain
     * @param prop        The property metadata
     * @return the property value
     */
    protected HarmonyResolvedValue getPropertyValue(String propertyKey, Domain domain, DomibusPropertyMetadata prop) {
        boolean isVaultActive = BooleanUtils.toBoolean(getGlobalOrDomainPropertyFromEnvironment(DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_ACTIVE, domain));
        if (!isVaultActive) {
            LOG.trace("Vault is not active, thus retrieving the property value from the environment.");
            return getPropertyValueFromEnvironment(propertyKey, prop);
        }

        //vault is active
        final VaultApi vaultProvider = domibusVaultPropertyProvider.getVaultProvider(domain);
        if (vaultProvider == null) {
            throw new DomibusPropertyException("Vault is active, but the vault provider is not found.");
        }

        final boolean shouldRetrievePropertyFromVault = propertyVaultHelper.isPropertyManagedInVault(
                propertyKey,
                prop,
                propertyName -> getGlobalOrDomainPropertyFromEnvironment(propertyName, domain));
        if (shouldRetrievePropertyFromVault) {
            LOG.trace("Property [{}] is a secret and should be retrieved from the Vault.", propertyKey);
            VaultProperty vaultProperty = vaultProvider.getSecret(propertyKey);

            String secretValue = null;
            if(vaultProperty != null) {
                LOG.trace("Retrieved secret value for property [{}].", propertyKey);
                secretValue = (String) vaultProperty.getValue();
            } else {
                LOG.warn("Property [{}] was not found in the Vault.", propertyKey);
            }

            return HarmonyResolvedValue.other(secretValue);
        }

        LOG.trace("Property [{}] is not a secret or is not stored in the Vault, thus retrieving the property value from the environment.", propertyKey);
        return getPropertyValueFromEnvironment(propertyKey, prop);
    }

    /**
     * Retrieves the value the property directly from the environment in order to avoid circular dependency
     *
     * @param propertyName  the property name
     * @param currentDomain the current domain
     * @return the value of the property
     */
    public String getGlobalOrDomainPropertyFromEnvironment(String propertyName, Domain currentDomain) {
        //single-tenancy mode
        //using internal method to avoid cyclic dependency
        if (!propertyProviderHelper.isMultiTenantAware()) {
            LOG.trace("Single tenancy mode: thus retrieving the global value for property [{}]", propertyName);
            return getPropertyValueFromEnvironment(propertyName);
        }

        DomibusPropertyMetadata prop = globalPropertyMetadataManager.getPropertyMetadata(propertyName);

        if (currentDomain != null) {
            String domainPropertyKey = propertyProviderHelper.getPropertyKeyForDomain(currentDomain, prop.getName());
            String domainPropertyValue = getPropertyValueFromEnvironment(domainPropertyKey);
            if (domainPropertyValue != null) {
                // found a value->return it
                LOG.trace("Returned specific value for property [{}] on domain [{}].", prop.getName(), currentDomain);
                return domainPropertyValue;
            }
            // didn't find a domain-specific value, try to fallback if acceptable
            if (prop.isWithFallback()) {
                // fall-back to the default value from global properties file
                domainPropertyValue = getPropertyValueFromEnvironment(propertyName);
                if (domainPropertyValue != null) {
                    // found a value->return it
                    LOG.trace("Returned fallback value for property [{}] on domain [{}].", prop.getName(), currentDomain);
                    return domainPropertyValue;
                }
            }
            return null;
        } else {
            return getPropertyValueFromEnvironment(propertyName);
        }
    }


    /**
     * Retrieves the value the property directly from the environment in order to avoid circular dependency. It uses the current domain from the context
     *
     * @param propertyName the property request details
     * @return the value of the property
     */
    public String getGlobalOrDomainPropertyFromEnvironment(String propertyName) {
        //multi-tenancy mode
        //domain property or global property
        Domain currentDomain = propertyProviderHelper.getCurrentDomain();
        return getGlobalOrDomainPropertyFromEnvironment(propertyName, currentDomain);
    }

    protected String getPropertyValueFromEnvironment(String propertyName) {
        return environment.getProperty(propertyName);
    }

    /**
     * Password values are read literally through HarmonyPasswordResolver, from every source.
     * Everything else keeps the standard recursive placeholder expansion.
     */
    protected HarmonyResolvedValue getPropertyValueFromEnvironment(String propertyName, DomibusPropertyMetadata prop) {
        if (prop.getTypeAsEnum() == DomibusPropertyMetadata.Type.PASSWORD) {
            return harmonyPasswordResolver.resolve(propertyName);
        }
        return HarmonyResolvedValue.other(getPropertyValueFromEnvironment(propertyName));
    }

    /**
     * Retrieves the value of the property from the environment
     *
     * @param prop   the property metadata
     * @param domain the current domain. Used to retrieve the Vault provider for the domain
     * @return the property value
     */
    protected HarmonyResolvedValue getGlobalProperty(DomibusPropertyMetadata prop, Domain domain) {
        return getPropertyValue(prop.getName(), domain, prop);
    }

    protected HarmonyResolvedValue getDomainOrDefaultValue(DomibusPropertyMetadata prop, Domain domain) {
        String propertyKey = propertyProviderHelper.getPropertyKeyForDomain(domain, prop.getName());
        return getPropValueOrDefault(propertyKey, prop, domain);
    }

    protected HarmonyResolvedValue getSuperOrDefaultValue(DomibusPropertyMetadata prop) {
        String propertyKey = propertyProviderHelper.getPropertyKeyForSuper(prop.getName());
        return getPropValueOrDefault(propertyKey, prop, null);
    }

    protected HarmonyResolvedValue getPropValueOrDefault(String propertyKey, DomibusPropertyMetadata prop, Domain domain) {
        HarmonyResolvedValue propValue = getPropertyValue(propertyKey, domain, prop);
        if (propValue != null) {
            // found a value->return it
            LOG.trace("Returned specific value for property [{}] on domain [{}].", prop.getName(), domain);
            return propValue;
        }
        // didn't find a domain-specific value, try to fallback if acceptable
        if (prop.isWithFallback()) {
            // fall-back to the default value from global properties file
            propValue = getPropertyValue(prop.getName(), domain, prop);
            if (propValue != null) {
                // found a value->return it
                LOG.trace("Returned fallback value for property [{}] on domain [{}].", prop.getName(), domain);
                return propValue;
            }
        }
        LOG.debug("Could not find a value for property [{}] on domain [{}].", prop.getName(), domain);
        return null;
    }
}
