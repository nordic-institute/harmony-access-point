package eu.domibus.core.property;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyException;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.util.ClassUtil;
import eu.domibus.common.DomibusCacheConstants;
import eu.domibus.ext.services.DomibusPropertyManagerExt;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Helper class involved in dispatching the calls of the domibus property provider to the core or external property managers
 * Responsible also for caching the values
 *
 * @author Ion Perpegel
 * @since 4.2
 */
@Service
public class PropertyProviderDispatcher {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PropertyProviderDispatcher.class);

    private static final String CACHE_KEY_EXPRESSION = "#root.target.getCacheKeyValue(#domain, #propertyName)";

    private final ClassUtil classUtil;

    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;

    private final PropertyRetrieveManager propertyRetrieveManager;

    private final PropertyChangeManager propertyChangeManager;

    private final PropertyProviderHelper propertyProviderHelper;

    public PropertyProviderDispatcher(GlobalPropertyMetadataManager globalPropertyMetadataManager,
                                      PropertyRetrieveManager propertyRetrieveManager,
                                      PropertyChangeManager propertyChangeManager, ClassUtil classUtil,
                                      PropertyProviderHelper propertyProviderHelper) {
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
        this.propertyRetrieveManager = propertyRetrieveManager;
        this.propertyChangeManager = propertyChangeManager;
        this.classUtil = classUtil;
        this.propertyProviderHelper = propertyProviderHelper;
    }

    @Cacheable(cacheManager = DomibusCacheConstants.CACHE_MANAGER, value = DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, key = CACHE_KEY_EXPRESSION)
    public HarmonyResolvedValue getInternalOrExternalProperty(String propertyName, Domain domain) throws DomibusPropertyException {

        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (propMeta.isStoredGlobally()) {
            return getInternalPropertyValue(domain, propertyName);
        }

        DomibusPropertyManagerExt manager = globalPropertyMetadataManager.getManagerForProperty(propertyName);
        if (manager == null) {
            throw new DomibusPropertyException("Could not find manager for not globally stored property " + propertyName);
        }

        return HarmonyResolvedValue.other(getExternalPropertyValue(propertyName, domain, manager));
    }

    @CacheEvict(value = DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, key = CACHE_KEY_EXPRESSION, beforeInvocation = true)
    public void setInternalOrExternalProperty(Domain domain, String propertyName, String propertyValue, boolean broadcast) throws DomibusPropertyException {
        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (propMeta.isStoredGlobally()) {
            setInternalPropertyValue(domain, propertyName, propertyValue, broadcast);
            return;
        }

        DomibusPropertyManagerExt manager = globalPropertyMetadataManager.getManagerForProperty(propertyName);
        if (manager == null) {
            throw new DomibusPropertyException("Could not find manager for not globally stored property " + propertyName);
        }

        setExternalPropertyValue(domain, propertyName, propertyValue, broadcast, manager);
    }

    @CacheEvict(value = DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, key = CACHE_KEY_EXPRESSION, beforeInvocation = true)
    public void resetInternalOrExternalProperty(Domain domain, String propertyName, boolean broadcast) throws DomibusPropertyException {
        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (propMeta.isStoredGlobally()) {
            resetInternalPropertyValue(domain, propertyName, broadcast);
            return;
        }
        // only globally-stored properties have a UI-owned store row to delete. External-module
        // properties are managed by their own property manager and have no row to reset
        throw new DomibusPropertyException("Cannot reset property " + propertyName + " because it is not stored in the configuration store.");
    }

    protected String getExternalPropertyValue(String propertyName, Domain domain, DomibusPropertyManagerExt manager) {
        if (domain == null) {
            LOG.debug("Getting property [{}] of manager [{}] without domain.", propertyName, manager);
            return getExternalModulePropertyValue(manager, propertyName);
        }
        LOG.debug("Getting property [{}] on domain [{}] of manager [{}].", propertyName, domain, manager);
        return manager.getKnownPropertyValue(domain.getCode(), propertyName);
    }

    protected void setExternalPropertyValue(Domain domain, String propertyName, String propertyValue, boolean broadcast, DomibusPropertyManagerExt manager) {
        if (domain == null) {
            LOG.debug("Setting property [{}] of manager [{}] without domain.", propertyName, manager);
            manager.setKnownPropertyValue(propertyName, propertyValue);
            return;
        }
        LOG.debug("Setting property [{}] of manager [{}] on domain [{}].", propertyName, manager, domain);
        manager.setKnownPropertyValue(domain.getCode(), propertyName, propertyValue, broadcast);
    }

    protected void setInternalPropertyValue(Domain domain, String propertyName, String propertyValue, boolean broadcast) {
        LOG.debug("Setting internal property [{}] on domain [{}] with value [{}].", propertyName, domain,
                globalPropertyMetadataManager.getPropertyMetadata(propertyName).getLoggableValue(propertyValue));
        propertyChangeManager.setPropertyValue(domain, propertyName, propertyValue, broadcast);
    }

    protected void resetInternalPropertyValue(Domain domain, String propertyName, boolean broadcast) {
        LOG.debug("Resetting internal property [{}] on domain [{}].", propertyName, domain);
        propertyChangeManager.resetPropertyValue(domain, propertyName, broadcast);
    }

    protected HarmonyResolvedValue getInternalPropertyValue(Domain domain, String propertyName) {
        LOG.trace("Getting internal property [{}] on domain [{}].", propertyName, domain);
        return propertyRetrieveManager.resolveInternalProperty(domain, propertyName);
    }

    protected String getExternalModulePropertyValue(DomibusPropertyManagerExt propertyManager, String propertyName) {
        if (classUtil.isMethodDefined(propertyManager, "getKnownPropertyValue", new Class[]{String.class})) {
            LOG.trace("Calling getKnownPropertyValue(propertyName) method");
            return propertyManager.getKnownPropertyValue(propertyName);
        }
        String currentDomainCode = propertyProviderHelper.getCurrentDomainCode();
        LOG.trace("Going to call getKnownPropertyValue for current domain [{}] as property manager [{}] doesn't have the method without domain defined", currentDomainCode, propertyManager);
        return propertyManager.getKnownPropertyValue(currentDomainCode, propertyName);
    }

    //this method needs to be public for the ehCache to be able to call it
    public String getCacheKeyValue(Domain domain, String propertyName) {
        return propertyProviderHelper.getCacheKeyValue(domain, globalPropertyMetadataManager.getPropertyMetadata(propertyName));
    }
}
