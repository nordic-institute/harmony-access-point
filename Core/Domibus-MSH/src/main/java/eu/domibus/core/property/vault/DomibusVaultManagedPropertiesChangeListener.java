package eu.domibus.core.property.vault;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.property.DomibusPropertyChangeListener;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * @author Cosmin Baciu
 * @since 5.2
 * <p>
 * Handles the change of vault include and exclude regex properties
 */
@Service
public class DomibusVaultManagedPropertiesChangeListener implements DomibusPropertyChangeListener {

    private final DomibusLocalCacheService domibusLocalCacheService;

    public DomibusVaultManagedPropertiesChangeListener(DomibusLocalCacheService domibusLocalCacheService) {
        this.domibusLocalCacheService = domibusLocalCacheService;
    }

    @Override
    public boolean handlesProperty(String propertyName) {
        return StringUtils.equalsIgnoreCase(propertyName, DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX)
                || StringUtils.equalsIgnoreCase(propertyName, DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX);
    }

    @Override
    public void propertyValueChanged(String domainCode, String propertyName, String propertyValue) {
        domibusLocalCacheService.clearCache(DomibusLocalCacheService.DOMIBUS_VAULT_MANAGED_PROPERTIES);
    }

}
