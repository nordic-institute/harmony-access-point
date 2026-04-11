package eu.domibus.core.property.encryption;

import eu.domibus.api.multitenancy.Domain;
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
public class PasswordEncryptionContextDomain extends PasswordEncryptionContextAbstract {

    private final DomibusPropertyProvider domibusPropertyProvider;
    protected Domain domain;

    private final DomibusRawPropertyProvider domibusRawPropertyProvider;

    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;

    public PasswordEncryptionContextDomain(PasswordEncryptionService passwordEncryptionService,
                                           DomibusRawPropertyProvider domibusRawPropertyProvider,
                                           DomibusConfigurationService domibusConfigurationService,
                                           DomibusPropertyProvider domibusPropertyProvider,
                                           GlobalPropertyMetadataManager globalPropertyMetadataManager,
                                           Domain domain) {
        super(passwordEncryptionService, domibusConfigurationService);
        this.domibusPropertyProvider = domibusPropertyProvider;
        this.domain = domain;
        this.domibusRawPropertyProvider = domibusRawPropertyProvider;
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
    }

    @Override
    public boolean isPasswordEncryptionActive() {
        return domibusPropertyProvider.getBooleanProperty(domain, DOMIBUS_PASSWORD_ENCRYPTION_ACTIVE);
    }

    @Override
    protected Boolean handlesProperty(String propertyName) {
        DomibusPropertyMetadata propertyMetadata = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        return propertyMetadata.isEncrypted() && propertyMetadata.isDomain();
    }

    @Override
    public String getProperty(String propertyName) {
        return domibusRawPropertyProvider.getRawPropertyValue(domain, propertyName);
    }

    @Override
    public String getConfigurationFileName() {
        return domibusConfigurationService.getConfigurationFileName(domain);
    }

}
