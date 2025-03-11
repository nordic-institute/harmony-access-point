package eu.domibus.core.property.vault;

import eu.domibus.AbstractTomcatTestIT;
import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.core.property.PropertyChangeManager;
import eu.domibus.test.common.DomibusMTDomains;
import eu.europa.ec.edelivery.vault.api.VaultApi;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

public class DomibusVaultPropertyProviderInitializerTestIT extends AbstractTomcatTestIT {

    @Autowired
    CacheManager cacheManager;

    @Autowired
    DomibusVaultPropertyProvider domibusVaultPropertyProvider;

    @Autowired
    PropertyChangeManager propertyChangeManager;

    @Autowired
    DomibusPropertyProvider domibusPropertyProvider;

    //write tests
    @Test
    public void testInitializeVaultAndGetPropertyFromTheVault() {
        final Domain domainRed = DomibusMTDomains.getDomain(DomibusMTDomains.DOMAIN_RED);
        Assertions.assertNotNull(domainRed);
        final Domain domainDefault = DomibusMTDomains.getDomain(DomibusMTDomains.DOMAIN_DEFAULT);
        Assertions.assertNotNull(domainDefault);

        //we use propertyChangeManager instead of DomibusPropertyProviders in order to avoid the vault initialization

        //we activate the vault for the general domains + all 2 domains default and red
        propertyChangeManager.setValueInDomibusPropertySource(DOMIBUS_PROPERTY_VAULT_IMPLEMENTATION, "eu.domibus.core.property.vault.DomibusVaultMock");

        //activates the Vault for the general properties and for all domains
        propertyChangeManager.setValueInDomibusPropertySource(DOMIBUS_PROPERTY_VAULT_ACTIVE, "true");

        propertyChangeManager.setValueInDomibusPropertySource("domibus.property.vault.property.myProperty1", "value1");
        propertyChangeManager.setValueInDomibusPropertySource("domibus.property.vault.property.myProperty2", "value2");

        domibusVaultPropertyProvider.instances.clear();
        domibusVaultPropertyProvider.initialize();

        //Vault for the general properties and for all 2 domains
        Assertions.assertEquals(3, domibusVaultPropertyProvider.instances.size());

        final VaultApi vaultProvider = domibusVaultPropertyProvider.getVaultProvider(null);
        DomibusVaultMock vaultMock = (DomibusVaultMock) vaultProvider;
        final Properties vaultCustomProperties = vaultMock.getProperties();
        Assertions.assertEquals(2, vaultCustomProperties.size());
        Assertions.assertEquals("value1", vaultCustomProperties.getProperty("myProperty1"));
        Assertions.assertEquals("value2", vaultCustomProperties.getProperty("myProperty2"));

        Assertions.assertNotNull(vaultProvider);
        Assertions.assertNotNull(domibusVaultPropertyProvider.getVaultProvider(domainDefault));
        Assertions.assertNotNull(domibusVaultPropertyProvider.getVaultProvider(domainRed));

        final String initialVaultIncludeRegex = domibusPropertyProvider.getProperty(DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX);

        final String secretPropertyName = "domibus.mySecretProperty";
        final String secretPropertyValue = "mySecretValue";
        domibusPropertyProvider.setProperty(DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX, ".*mySecretProperty");

        //property is not set in the vault so it should be null
        Assertions.assertNull(domibusPropertyProvider.getProperty(secretPropertyName));
        vaultMock.storeSecret(secretPropertyName, secretPropertyValue.getBytes(StandardCharsets.UTF_8), null);

        //we clear the cache of the properties so that it goes and gets it from the vault
        cacheManager.getCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE).clear();

        //now that we added the secret in the vault, it should be returned
        Assertions.assertEquals(secretPropertyValue, domibusPropertyProvider.getProperty(secretPropertyName));

        //revert the vault activation
        propertyChangeManager.setValueInDomibusPropertySource(DOMIBUS_PROPERTY_VAULT_ACTIVE, "false");
        domibusPropertyProvider.setProperty(DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX, initialVaultIncludeRegex);
    }
}
