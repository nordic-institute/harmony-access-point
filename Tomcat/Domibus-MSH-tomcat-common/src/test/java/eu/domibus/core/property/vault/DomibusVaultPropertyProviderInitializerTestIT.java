package eu.domibus.core.property.vault;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.property.DomibusPropertiesPropertySource;
import eu.domibus.test.common.DomibusMTDomains;
import eu.europa.ec.edelivery.vault.api.VaultApi;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.ConfigurableEnvironment;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

/**
 * @author Cosmin Baciu
 * @since 5.2
 */
public class DomibusVaultPropertyProviderInitializerTestIT extends AbstractTomcatTestIT {

    @Autowired
    CacheManager cacheManager;

    @Autowired
    DomibusVaultPropertyProvider domibusVaultPropertyProvider;

    @Autowired
    ConfigurableEnvironment environment;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    //write tests
    @Test
    public void testInitializeVaultAndGetPropertyFromTheVault() {
        final Domain domainRed = DomibusMTDomains.getDomain(DomibusMTDomains.DOMAIN_RED);
        Assertions.assertNotNull(domainRed);
        final Domain domainDefault = DomibusMTDomains.getDomain(DomibusMTDomains.DOMAIN_DEFAULT);
        Assertions.assertNotNull(domainDefault);

        //we write the factory bag directly instead of the DomibusPropertyProvider in order to avoid the vault initialization

        //we configure the Vault implementation to be the mock
        setValueInFactoryBag(DOMIBUS_PROPERTY_VAULT_IMPLEMENTATION, "eu.domibus.core.property.vault.DomibusVaultMock");

        //activates the Vault for the general properties and for all domains
        setValueInFactoryBag(DOMIBUS_PROPERTY_VAULT_ACTIVE, "true");

        //we set some properties to be passed to the Vault
        setValueInFactoryBag("domibus.property.vault.property.myProperty1", "value1");
        setValueInFactoryBag("domibus.property.vault.property.myProperty2", "value2");

        domibusVaultPropertyProvider.instances.clear();
        domibusVaultPropertyProvider.getVaultProvider(null);

        //Vault for the general properties
        Assertions.assertEquals(1, domibusVaultPropertyProvider.instances.size());

        domibusVaultPropertyProvider.getVaultProvider(domainDefault);
        Assertions.assertEquals(2, domibusVaultPropertyProvider.instances.size());

        domibusVaultPropertyProvider.getVaultProvider(domainRed);
        Assertions.assertEquals(3, domibusVaultPropertyProvider.instances.size());

        //we get the Vault for the general properties
        final VaultApi vaultProvider = domibusVaultPropertyProvider.getVaultProvider(null);

        //we checked that the existing Vault is retrieved and not a new Vault is created
        Assertions.assertEquals(3, domibusVaultPropertyProvider.instances.size());

        Assertions.assertNotNull(vaultProvider);
        DomibusVaultMock vaultMock = (DomibusVaultMock) vaultProvider;

        //we checked that the Vault initialization properties are passed correctly
        final Properties vaultCustomProperties = vaultMock.getProperties();
        Assertions.assertEquals(2, vaultCustomProperties.size());
        Assertions.assertEquals("value1", vaultCustomProperties.getProperty("myProperty1"));
        Assertions.assertEquals("value2", vaultCustomProperties.getProperty("myProperty2"));

        //the Vaults for the other domains are also initialized
        Assertions.assertNotNull(domibusVaultPropertyProvider.getVaultProvider(domainDefault));
        Assertions.assertNotNull(domibusVaultPropertyProvider.getVaultProvider(domainRed));

        //we save the initial value of the property
        final String initialVaultIncludeRegex = domibusPropertyProvider.getProperty(DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX);

        final String secretPropertyName = "domibus.mySecretProperty";
        final String secretPropertyValue = "mySecretValue";

        try {
            //we adapt the Vault regex to include the secret property. The regex is a deployment
            //setting the configuration store never applies, so it is written where the other
            //Vault settings of this test are written
            setValueInFactoryBag(DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX, ".*mySecretProperty");

            //property is not set in the vault so it should be null
            Assertions.assertNull(domibusPropertyProvider.getProperty(secretPropertyName));

            //we store the secret in the vault
            vaultMock.storeSecret(secretPropertyName, secretPropertyValue, null);

            //we clear the cache of the properties so that it goes and gets it from the vault
            cacheManager.getCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE).clear();

            //now that we added the secret in the vault, it should be returned
            Assertions.assertEquals(secretPropertyValue, domibusPropertyProvider.getProperty(secretPropertyName));
        } finally {
            //revert the initial properties whatever the outcome: the context is shared with the
            //classes that run after this one, and an active Vault routes their password writes
            setValueInFactoryBag(DOMIBUS_PROPERTY_VAULT_ACTIVE, "false");
            setValueInFactoryBag(DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX, initialVaultIncludeRegex);
        }
    }

    private void setValueInFactoryBag(String propertyKey, String propertyValue) {
        ((DomibusPropertiesPropertySource) environment.getPropertySources()
                .get(DomibusPropertiesPropertySource.NAME)).setProperty(propertyKey, propertyValue);
    }
}
