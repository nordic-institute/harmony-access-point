package eu.domibus.core.property.vault;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.core.multitenancy.dao.DomainDao;
import eu.domibus.core.property.CorePropertyMetadataManagerImpl;
import eu.domibus.core.property.NestedPropertiesManager;
import eu.domibus.core.property.PropertyRetrieveManager;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.edelivery.vault.api.VaultApi;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.stereotype.Service;

import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static eu.domibus.api.property.DomibusPropertyMetadata.NAME_SEPARATOR;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * Provides the Vault instance for the domain
 *
 *  @author Cosmin Baciu
 *  @since 5.2
 */
@Service
public class DomibusVaultPropertyProvider {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusVaultPropertyProvider.class);

    CorePropertyMetadataManagerImpl corePropertyMetadataManager;
    NestedPropertiesManager nestedPropertiesManager;
    PropertyRetrieveManager propertyRetrieveManager;
    DomainDao domainDao;
    ConfigurableEnvironment configurableEnvironment;

    protected Map<String, VaultApi> instances = new HashMap<>();
    protected boolean initialized;

    public DomibusVaultPropertyProvider(@Lazy PropertyRetrieveManager propertyRetrieveManager,
                                        DomainDao domainDao,
                                        NestedPropertiesManager nestedPropertiesManager,
                                        CorePropertyMetadataManagerImpl corePropertyMetadataManager,
                                        ConfigurableEnvironment configurableEnvironment) {
        this.propertyRetrieveManager = propertyRetrieveManager;
        this.domainDao = domainDao;
        this.nestedPropertiesManager = nestedPropertiesManager;
        this.corePropertyMetadataManager = corePropertyMetadataManager;
        this.configurableEnvironment = configurableEnvironment;
    }

    public VaultApi getVaultProvider(Domain domain) {
        if (!initialized) {
            initialize();
            initialized = true;
        }

        String domainCode = null;//for global properties the domain code is null
        if (domain != null) {
            domainCode = domain.getCode();
        }

        if (MapUtils.isEmpty(instances)) {
            LOG.trace("No Vault providers found");
            return null;
        }

        return instances.get(domainCode);
    }

    protected void initialize() {
        LOG.info("Initializing Vault providers");

        createVaultProviders();

        LOG.info("Finished initializing Vault providers");
    }

    private void createVaultProviders() {
        //create the vault for global properties eg database password
        createVault(null);

        //create a vault for each domain
        for (Domain domain : domainDao.findAll()) {
            createVault(domain.getCode());
        }
    }

    private void createVault(String domainCode) {
        LOG.info("Initializing Vault for domain [{}]", domainCode);

        //we set the domain on the context to avoid using different methods(with or without domain) for getting the properties
        Domain domain = null;
        if (domainCode != null) {
            LOG.debug("Setting the domain [{}] in the context", domainCode);
            setCurrentDomain(domainCode);
            domain = new Domain(domainCode, domainCode);
        } else {
            LOG.debug("Clearing current domain from MDC context");
            //we clear the domain to make sure that we don't have the domain set already in the context by a previous thread
            clearCurrentDomain();
        }

        final boolean isVaultActive = BooleanUtils.toBoolean(propertyRetrieveManager.getGlobalOrDomainPropertyFromEnvironment(DOMIBUS_PROPERTY_VAULT_ACTIVE));
        if (BooleanUtils.isNotTrue(isVaultActive)) {
            LOG.debug("Vault is not enabled for domain [{}], so no Vault created", domainCode);
            return;
        }

        VaultApi instance = createVaultInstance(domain);
        //if there is no domain on the context we add the Vault with a null key
        instances.put(domainCode, instance);

        LOG.info("Finished initializing Vault for domain [{}]", domainCode);

        //we clear the domain set in the context after we finish the operations on the domain
        clearCurrentDomain();
    }

    public VaultApi createVaultInstance(Domain domain) {
        LOG.debug("Creating the Vault for domain [{}]", domain);
        final String vaultImplementationClass = propertyRetrieveManager.getGlobalOrDomainPropertyFromEnvironment(DOMIBUS_PROPERTY_VAULT_IMPLEMENTATION);

        if (StringUtils.isBlank(vaultImplementationClass)) {
            LOG.error("No Vault implementation class specified for domain [{}]", domain);
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_015, "No Vault implementation class specified for domain [" + domain + "]");
        }

        try {
            LOG.debug("Loading Vault implementation class: [{}]", vaultImplementationClass);
            Class<?> clazz = Thread.currentThread().getContextClassLoader().loadClass(vaultImplementationClass);

            if (!VaultApi.class.isAssignableFrom(clazz)) {
                LOG.error("The provided class [{}] does not implement VaultApi interface", vaultImplementationClass);
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_015, "The provided class [" + vaultImplementationClass + "] does not implement VaultApi interface");
            }

            @SuppressWarnings("unchecked")
            Class<? extends VaultApi> vaultClass = (Class<? extends VaultApi>) clazz;

            VaultApi vaultInstance = vaultClass.getDeclaredConstructor().newInstance();

            Properties properties = getVaultProperties(domain);

            LOG.info("Initializing Vault for domain [{}]", domain);
            vaultInstance.initVault(properties);
            LOG.info("Finished initializing Vault for domain [{}]", domain);

            LOG.info("Successfully created Vault instance of type [{}] for domain [{}]", vaultImplementationClass, domain);

            return vaultInstance;
        } catch (ClassNotFoundException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_015, "Could not find Vault implementation class [" + vaultImplementationClass + "]", e);
        } catch (InstantiationException | IllegalAccessException | NoSuchMethodException |
                 InvocationTargetException e) {
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_015, "Could not instantiate Vault implementation class [" + vaultImplementationClass + "]", e);
        }
    }

    protected Properties getVaultProperties(Domain domain) {
        Properties properties = new Properties();

        List<String> nestedProperties = null;
        final String domibusPropertyVaultPropertyPrefix = DOMIBUS_PROPERTY_VAULT_PROPERTY;
        final DomibusPropertyMetadata domibusPropertyVaultPropertyPrefixMetadata = corePropertyMetadataManager.getKnownProperty(domibusPropertyVaultPropertyPrefix);
        if (domain != null) {
            nestedProperties = nestedPropertiesManager.getNestedProperties(domain, domibusPropertyVaultPropertyPrefixMetadata);
        } else {
            nestedProperties = nestedPropertiesManager.getNestedProperties(domibusPropertyVaultPropertyPrefixMetadata);
        }
        nestedProperties.forEach(nestedProp -> {
            String propertyName = domibusPropertyVaultPropertyPrefix + NAME_SEPARATOR + nestedProp;
            final String propertyValue = propertyRetrieveManager.getGlobalOrDomainPropertyFromEnvironment(propertyName);
            LOG.debug("Adding property [{}] to the Vault properties", propertyName);
            properties.put(nestedProp, propertyValue);
        });

        return properties;
    }

    protected void clearCurrentDomain() {
        LOG.removeMDC(DomibusLogger.MDC_DOMAIN);
    }

    protected void setCurrentDomain(String domainCode) {
        LOG.putMDC(DomibusLogger.MDC_DOMAIN, domainCode);
    }
}
