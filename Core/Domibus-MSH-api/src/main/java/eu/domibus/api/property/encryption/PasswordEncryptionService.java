package eu.domibus.api.property.encryption;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainsAware;

import java.util.List;
import java.util.function.Function;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
public interface PasswordEncryptionService extends DomainsAware {
    boolean isValueEncrypted(final String propertyValue);

    void encryptPasswords();

    void encryptPasswords(PasswordEncryptionContext passwordEncryptionContext);

    PasswordEncryptionResult encryptProperty(Domain domain, String propertyName, String propertyValue);

    /**
     * Encrypts a property value for persistence in the config store. Unlike
     * {@link #encryptProperty(Domain, String, String)} this does not require password encryption to
     * be activated: config-store rows of encrypted properties are always persisted in the
     * {@code ENC(...)} form. The encryption key file must already exist. The boot ensures it does
     * before any write can reach the store.
     */
    PasswordEncryptionResult encryptForConfigStore(Domain domain, String propertyName, String propertyValue);

    @Deprecated
    List<String> getPropertiesToEncrypt(String encryptedProperties, Function<String, String> getPropertyFn);

    List<String> getPropertiesToEncrypt(String encryptedProperties, Function<String, Boolean> handlesPropertyFn, Function<String, String> getPropertyFn);
}
