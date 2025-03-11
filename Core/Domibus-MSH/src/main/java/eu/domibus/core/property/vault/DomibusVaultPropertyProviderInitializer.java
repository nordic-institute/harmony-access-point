package eu.domibus.core.property.vault;

import eu.domibus.api.exceptions.DomibusCoreErrorCode;
import eu.domibus.api.exceptions.DomibusCoreException;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainContextProvider;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.edelivery.vault.api.VaultApi;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.lang.reflect.InvocationTargetException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static eu.domibus.api.property.DomibusPropertyMetadata.NAME_SEPARATOR;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * Handles the initialization of the Vault providers
 *
 * @since 5.2
 */
@Service
public class DomibusVaultPropertyProviderInitializer {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DomibusVaultPropertyProviderInitializer.class);

    private final DomainService domainService;
    private final DomibusPropertyProvider domibusPropertyProvider;
    private final DomainContextProvider domainContextProvider;

    protected Map<Domain, VaultApi> instances = new HashMap<>();

    public DomibusVaultPropertyProviderInitializer(DomainService domainService,
                                                   DomibusPropertyProvider domibusPropertyProvider,
                                                   DomainContextProvider domainContextProvider) {
        this.domainService = domainService;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domainContextProvider = domainContextProvider;
    }

    public Map<Domain, VaultApi> initialize() {
        LOG.info("Initializing Vault providers");

        createVaultProviders();

        LOG.info("Finished initializing Vault providers");

        return instances;
    }

    private void createVaultProviders() {
        //create the vault for global properties eg database password
        createVault(null);

        //create a vault for each domain
        for (Domain domain : domainService.getDomains()) {
            createVault(domain);
        }
    }

    private void createVault(Domain domain) {
        LOG.info("Initializing Vault for domain [{}]", domain);

        //we set the domain on the context to avoid using different methods(with or without domain) for getting the properties
        if (domain != null) {
            LOG.debug("Setting the domain [{}] in the context", domain);
            domainContextProvider.setCurrentDomain(domain);
        } else {
            LOG.debug("Setting the domain [{}] to null", domain);
            //we clear the domain to make sure that we don't have the domain set already in the context by a previous thread
            domainContextProvider.clearCurrentDomain();
        }

        final Boolean eArchiveActive = domibusPropertyProvider.getBooleanProperty(DOMIBUS_PROPERTY_VAULT_ACTIVE);
        if (BooleanUtils.isNotTrue(eArchiveActive)) {
            LOG.debug("Vault is not enabled for domain [{}], so no Vault created", domain);
            return;
        }

        VaultApi instance = createVaultInstance(domain);
        //if there is no domain on the context we add the Vault with a null key
        instances.put(domain, instance);

        LOG.info("Finished initializing Vault for domain [{}]", domain);

        //we clear the domain set in the context after we finish the operations on the domain
        domainContextProvider.clearCurrentDomain();
    }

    public VaultApi createVaultInstance(Domain domain) {
        LOG.debug("Creating the Vault for domain [{}]", domain);
        final String vaultImplementationClass = domibusPropertyProvider.getProperty(DOMIBUS_PROPERTY_VAULT_IMPLEMENTATION);

        if (StringUtils.isBlank(vaultImplementationClass)) {
            LOG.error("No Vault implementation class specified for domain [{}]", domain);
            throw new DomibusCoreException(DomibusCoreErrorCode.DOM_015, "No Vault implementation class specified for domain [" + domain + "]");
        }

        try {
            LOG.debug("Loading Vault implementation class: [{}]", vaultImplementationClass);
            Class<?> clazz = Class.forName(vaultImplementationClass);

            if (!VaultApi.class.isAssignableFrom(clazz)) {
                LOG.error("The provided class [{}] does not implement VaultApi interface", vaultImplementationClass);
                throw new DomibusCoreException(DomibusCoreErrorCode.DOM_015, "The provided class [" + vaultImplementationClass + "] does not implement VaultApi interface");
            }

            @SuppressWarnings("unchecked")
            Class<? extends VaultApi> vaultClass = (Class<? extends VaultApi>) clazz;
            VaultApi vaultInstance = vaultClass.getDeclaredConstructor().newInstance();

            Properties properties = getVaultProperties(domain);
            vaultInstance.initVault(properties);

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
        if (domain != null) {
            nestedProperties = domibusPropertyProvider.getNestedProperties(domain, domibusPropertyVaultPropertyPrefix);
        } else {
            nestedProperties = domibusPropertyProvider.getNestedProperties(domibusPropertyVaultPropertyPrefix);
        }
        nestedProperties.forEach(nestedProp -> {
            final String propertyName = domibusPropertyVaultPropertyPrefix + NAME_SEPARATOR + nestedProp;
            final String propertyValue = domibusPropertyProvider.getProperty(propertyName);
            LOG.debug("Adding property [{}] to the Vault properties", propertyName);
            properties.put(propertyName, propertyValue);
        });

        return properties;
    }
}
