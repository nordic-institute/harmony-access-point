package eu.domibus.core.property.encryption;

import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyProvider;
import eu.domibus.api.property.encryption.PasswordEncryptionContextAbstract;
import eu.domibus.api.property.encryption.PasswordEncryptionService;
import eu.domibus.core.property.DomibusRawPropertyProvider;
import eu.domibus.core.property.GlobalPropertyMetadataManager;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE;

/**
 * @author Cosmin Baciu
 * @since 4.1.1
 */
public class PasswordEncryptionContextGlobal extends PasswordEncryptionContextAbstract {

    private final DomibusRawPropertyProvider domibusRawPropertyProvider;

    private final DomibusPropertyProvider domibusPropertyProvider;

    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;

    public PasswordEncryptionContextGlobal(PasswordEncryptionService passwordEncryptionService,
                                           DomibusRawPropertyProvider domibusRawPropertyProvider,
                                           DomibusConfigurationService domibusConfigurationService,
                                           DomibusPropertyProvider domibusPropertyProvider,
                                           GlobalPropertyMetadataManager globalPropertyMetadataManager) {
        super(passwordEncryptionService, domibusConfigurationService);
        this.domibusRawPropertyProvider = domibusRawPropertyProvider;
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
    }

    @Override
    public boolean isPasswordEncryptionActive() {
        return domibusPropertyProvider.getBooleanProperty(DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE);
    }

    @Override
    protected Boolean handlesProperty(String propertyName) {
        DomibusPropertyMetadata propertyMetadata = globalPropertyMetadataManager.getPropertyMetadata(propertyName);

        return propertyMetadata.isEncrypted()
                && (propertyMetadata.isGlobal() || domibusPropertyProvider.isSingleTenantAware());
    }

    @Override
    public String getProperty(String propertyName) {
        return domibusRawPropertyProvider.getRawPropertyValue(propertyName);
    }

    @Override
    protected String getConfigurationFileName() {
        return domibusConfigurationService.getConfigurationFileName();
    }
}
