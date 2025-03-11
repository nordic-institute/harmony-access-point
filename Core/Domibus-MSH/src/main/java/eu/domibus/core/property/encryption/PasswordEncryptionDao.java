package eu.domibus.core.property.encryption;

import eu.domibus.api.property.encryption.PasswordEncryptionSecret;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
public interface PasswordEncryptionDao {

    PasswordEncryptionSecret getSecret(String encryptedKeyLocation);

    PasswordEncryptionSecret createSecret(String encryptedKeyLocation);

}
