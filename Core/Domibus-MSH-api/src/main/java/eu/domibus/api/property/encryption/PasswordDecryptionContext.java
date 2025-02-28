package eu.domibus.api.property.encryption;

import java.io.File;

/**
 * @author Ion perpegel
 * @since 5.0
 */
public interface PasswordDecryptionContext {

    String getProperty(String propertyName);

    /**
     * Use {@link PasswordDecryptionContext#getEncryptedKeyLocation} and {@link DomibusConfigurationManagerSpi#getResource}
     */
    @Deprecated
    File getEncryptedKeyFile();

    String getEncryptedKeyLocation();

}
