package eu.domibus.api.property.encryption;

import java.io.File;
import java.util.List;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
public interface PasswordEncryptionContext {

    boolean isPasswordEncryptionActive();

    String getProperty(String propertyName);

    File getConfigurationFile();

    String getConfigurationLocation();

    List<String> getPropertiesToEncrypt();

    /**
     * Use {@link PasswordEncryptionContext#getEncryptedKeyLocation} and {@link DomibusConfigurationManagerSpi#getResource}
     */
    @Deprecated
    File getEncryptedKeyFile();

    String getEncryptedKeyLocation();
}
