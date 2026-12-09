package eu.domibus.core.property.encryption;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.api.property.encryption.PasswordDecryptionContext;
import eu.domibus.core.property.PropertyRetrieveManager;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.stereotype.Service;

import java.io.File;

import static eu.domibus.api.property.encryption.PasswordEncryptionContextAbstract.ENCRYPTED_KEY;

/**
 * Data context for decrypting properties when domain is null(global and super properties)
 *
 * @author Ion perpegel
 * @since 5.0
 */
@Service
public class PasswordDecryptionContextImpl implements PasswordDecryptionContext {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PasswordDecryptionContextImpl.class);

    protected PropertyRetrieveManager propertyRetrieveManager;

    public PasswordDecryptionContextImpl(PropertyRetrieveManager propertyRetrieveManager) {
        this.propertyRetrieveManager = propertyRetrieveManager;
    }

    @Override
    public String getProperty(Domain domain, String propertyName) {
        if (domain == null) {
            // The deployment context never inherits the caller's domain: the key location resolves
            // under the global name, so a value encrypted under the deployment key decrypts everywhere.
            return propertyRetrieveManager.getGlobalOrDomainPropertyFromEnvironment(propertyName, null);
        }
        return propertyRetrieveManager.getInternalProperty(domain, propertyName);
    }

    @Override
    public File getEncryptedKeyFile() {
        return new File(getEncryptedKeyLocation(null));
    }

    @Override
    public String getEncryptedKeyLocation(Domain domain) {
        final String encryptionKeyLocation = getProperty(domain, DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_ENCRYPTION_KEY_LOCATION);
        LOG.debug("Configured encryptionKeyLocation [{}]", encryptionKeyLocation);
        return encryptionKeyLocation + "/" + ENCRYPTED_KEY;
    }
}
