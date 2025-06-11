package eu.domibus.api.property.encryption;

import eu.domibus.api.multitenancy.Domain;

import java.io.File;

/**
 * @author Ion perpegel
 * @since 5.0
 */
public interface PasswordDecryptionContext {

    String getProperty(Domain domain, String propertyName);

    /**
     * Use {@link PasswordDecryptionContext#getEncryptedKeyLocation} and {@link eu.domibus.configuration.spi.DomibusConfigurationManagerSpi#getResource}
     */
    @Deprecated
    File getEncryptedKeyFile();

    String getEncryptedKeyLocation(Domain domain);

}
