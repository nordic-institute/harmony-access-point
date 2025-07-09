package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.api.property.DataBaseEngine;
import eu.domibus.api.property.DomibusConfigurationService;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.configuration.spi.DomibusResource;
import eu.domibus.core.configuration.DomibusConfigurationManagerSpiProvider;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY_HIBERNATE_DIALECT;

/**
 * @author Cosmin Baciu
 * @since 3.3
 */
@Component
public class DefaultDomibusConfigurationService implements DomibusConfigurationService {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(DefaultDomibusConfigurationService.class);

    private static final String DATABASE_DIALECT = DOMIBUS_ENTITY_MANAGER_FACTORY_JPA_PROPERTY_HIBERNATE_DIALECT;

    private DataBaseEngine dataBaseEngine;

    // this is intentionally not domibusPropertyProvider: to cut the cyclic dependency
    private final PropertyRetrieveManager propertyRetrieveManager;

    // this is intentionally not domibusPropertyProvider: to cut the cyclic dependency
    private final PrimitivePropertyTypesManager primitivePropertyTypesManager;

    public DefaultDomibusConfigurationService(PropertyRetrieveManager propertyRetrieveManager,
                                              PrimitivePropertyTypesManager primitivePropertyTypesManager) {
        this.propertyRetrieveManager = propertyRetrieveManager;
        this.primitivePropertyTypesManager = primitivePropertyTypesManager;
    }

    @Override
    public String getConfigLocation() {
        return DomibusConfigLocationProvider.getDomibusConfigLocation();
    }

    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = "multitenantCache")
    @Override
    public boolean isMultiTenantAware() {
        String internalProperty = propertyRetrieveManager.getInternalProperty(DomainService.GENERAL_SCHEMA_PROPERTY);
        return StringUtils.isNotBlank(internalProperty);
    }

    @Override
    public boolean isSingleTenantAware() {
        return !isMultiTenantAware();
    }

    @Override
    public boolean isClusterDeployment() {
        return getBooleanProperty(CLUSTER_DEPLOYMENT);
    }

    @Override
    public DataBaseEngine getDataBaseEngine() {
        if (dataBaseEngine == null) {
            final String property = propertyRetrieveManager.getInternalProperty(DATABASE_DIALECT);
            if (property == null) {
                throw new IllegalStateException("Database dialect not configured, please set property: domibus.entityManagerFactory.jpaProperty.hibernate.dialect");
            }
            dataBaseEngine = DataBaseEngine.getDatabaseEngine(property);
            LOG.debug("Database engine:[{}]", dataBaseEngine);
        }
        return dataBaseEngine;
    }

    @Override
    public String getConfigurationFileName() {
        return DomibusConfigurationServiceUtil.getConfigurationFileName();
    }

    @Override
    public String getConfigurationFileName(Domain domain) {
        return DomibusConfigurationServiceUtil.getDomainConfigurationFileName(domain);
    }

    @Override
    public InputStream getResource(String location) throws Exception {
        // TODO IB no leak since try
        try (DomibusResource domibusResource = DomibusConfigurationManagerSpiProvider.getConfigurationProvider().getResource(location, null)) {
            // Create a copy of the bytes so we can close the original resource
            byte[] bytes = domibusResource.getInputStream().readAllBytes();
            return new ByteArrayInputStream(bytes);
        }
    }

    @Override
    public String getSuperConfigurationFileName() {
        return DomibusConfigurationServiceUtil.getSuperConfigurationFileName();
    }

    protected String getDomainConfigurationFileName(Domain domain) {
        return DomibusConfigurationServiceUtil.getDomainConfigurationFileName(domain);
    }

    protected Boolean getBooleanProperty(Domain domain, String propertyName) {
        String domainValue = propertyRetrieveManager.getInternalProperty(domain, propertyName);
        return primitivePropertyTypesManager.getBooleanValue(propertyName, domainValue);
    }

    protected Boolean getBooleanProperty(String propertyName) {
        String value = propertyRetrieveManager.getInternalProperty(propertyName);
        return primitivePropertyTypesManager.getBooleanValue(propertyName, value);
    }
}
