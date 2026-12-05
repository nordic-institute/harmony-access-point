package eu.domibus.core.property;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.*;
import eu.domibus.api.property.HarmonyPropertyChangeException.Outcome;
import eu.domibus.core.certificate.HarmonyTlsResourceAuthority;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.core.property.store.HarmonyPropertyStore.StoredChange;
import eu.domibus.core.property.vault.DomibusVaultPropertyProvider;
import eu.domibus.core.property.vault.PropertyVaultHelper;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import eu.europa.ec.edelivery.vault.api.VaultApi;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * Responsible for changing the values of domibus properties
 *
 * @author Ion Perpegel
 * @since 4.2
 */
@Service
public class PropertyChangeManager {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(PropertyChangeManager.class);

    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;

    private final PropertyRetrieveManager propertyRetrieveManager;

    private final DomibusPropertyChangeNotifier propertyChangeNotifier;

    private final PropertyProviderHelper propertyProviderHelper;

    private final DomibusLocalCacheService domibusLocalCacheService;

    protected DomibusVaultPropertyProvider domibusVaultPropertyProvider;

    private final PropertyVaultHelper propertyVaultHelper;

    private final HarmonyPropertyStore harmonyPropertyStore;

    private final HarmonyConfigurationLockResolver harmonyConfigurationLockResolver;

    private final HarmonyTlsResourceAuthority harmonyTlsResourceAuthority;

    public PropertyChangeManager(GlobalPropertyMetadataManager globalPropertyMetadataManager,
                                 PropertyRetrieveManager propertyRetrieveManager,
                                 PropertyProviderHelper propertyProviderHelper,
                                 // needs to be lazy because we do have a conceptual cyclic dependency:
                                 // BeanX->PropertyProvider->PropertyChangeManager->PropertyChangeNotifier->PropertyChangeListenerX->BeanX
                                 @Lazy DomibusPropertyChangeNotifier propertyChangeNotifier, DomibusLocalCacheService domibusLocalCacheService,
                                 PropertyVaultHelper propertyVaultHelper,
                                 DomibusVaultPropertyProvider domibusVaultPropertyProvider,
                                 HarmonyPropertyStore harmonyPropertyStore,
                                 HarmonyConfigurationLockResolver harmonyConfigurationLockResolver,
                                 HarmonyTlsResourceAuthority harmonyTlsResourceAuthority) {
        this.propertyRetrieveManager = propertyRetrieveManager;
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
        this.propertyProviderHelper = propertyProviderHelper;
        this.propertyChangeNotifier = propertyChangeNotifier;
        this.domibusLocalCacheService = domibusLocalCacheService;
        this.domibusVaultPropertyProvider = domibusVaultPropertyProvider;
        this.propertyVaultHelper = propertyVaultHelper;
        this.harmonyPropertyStore = harmonyPropertyStore;
        this.harmonyConfigurationLockResolver = harmonyConfigurationLockResolver;
        this.harmonyTlsResourceAuthority = harmonyTlsResourceAuthority;
    }

    protected void setPropertyValue(Domain domain, String propertyName, String propertyValue, boolean broadcast) throws DomibusPropertyException {
        harmonyConfigurationLockResolver.refuseWhenLocked(domain, propertyName);

        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);

        // a store location or type that would put a consumer on the connector's store must agree
        // with the credential declared for it, judged before the row moves
        harmonyTlsResourceAuthority.requireCoherentAssociation(domain, propertyName, propertyValue);

        //try to set the new value
        StoredChange change = doSetPropertyValue(domain, propMeta, propertyName, propertyValue);

        //let the custom property listeners do their job but on the unformatted value
        signalPropertyValueChanged(domain, propertyName, propertyValue, broadcast, propMeta, change);
    }

    /**
     * Resets a property: deletes its UI-owned store row so the value re-resolves to the next source
     * (a catalog or factory default). The change listeners receive the re-resolved value, and a
     * broadcast tells peers to reload. On a listener failure the shared compensation puts the row
     * back as it was stored, when nothing moved it since.
     */
    protected void resetPropertyValue(Domain domain, String propertyName, boolean broadcast) throws DomibusPropertyException {
        harmonyConfigurationLockResolver.refuseWhenLocked(domain, propertyName);

        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);

        // the association the reset would leave is the value the ladder serves without this
        // scope's row, read with that one row masked and every other source in place
        String candidate = harmonyPropertyStore.withRowMasked(domain, propertyName,
                () -> getInternalPropertyValue(domain, propertyName));
        harmonyTlsResourceAuthority.requireCoherentAssociation(domain, propertyName, candidate);

        //delete the store row
        StoredChange change = doResetPropertyValue(domain, propMeta, propertyName);

        //the listeners and peers see the re-resolved (next-source) value
        String effectiveValue = getInternalPropertyValue(domain, propertyName);
        signalPropertyValueChanged(domain, propertyName, effectiveValue, broadcast, propMeta, change);
    }

    /**
     * Get property without cache
     * @param domain
     * @param propertyName
     * @return
     */
    protected String getInternalPropertyValue(Domain domain, String propertyName) {
        if (domain == null) {
            return propertyRetrieveManager.getInternalProperty(propertyName);
        }
        return propertyRetrieveManager.getInternalProperty(domain, propertyName);
    }

    /**
     * Persists the value where it belongs: the Vault for a secret the Vault manages, the store
     * otherwise. Returns the store's durable change, null when the Vault took the value, because a
     * Vault secret has no store row the compensation could put back.
     */
    protected StoredChange doSetPropertyValue(Domain domain, DomibusPropertyMetadata propMeta, String propertyName, String propertyValue) {
        String propertyKey = getPropertyKey(domain, propertyName);

        boolean isVaultActive = BooleanUtils.toBoolean(getInternalPropertyValue(domain, DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_ACTIVE));
        if (isVaultActive) {
            LOG.info("Vault is active; checking if we need to set the property [{}] in the vault.", propertyName);
            //vault is active
            final VaultApi vaultApi = domibusVaultPropertyProvider.getVaultProvider(domain);
            if (vaultApi == null) {
                throw new DomibusPropertyException("Vault is active, but the vault provider for domain [" + domain + "] is not found.");
            }

            final boolean shouldPropertyBeHandledInVault = propertyVaultHelper.isPropertyManagedInVault(
                    propertyName,
                    propMeta,
                    vaultPropertyName -> getInternalPropertyValue(domain, vaultPropertyName));
            if (shouldPropertyBeHandledInVault) {
                LOG.info("Property [{}] is a secret and will be stored in the Vault.", propertyName);

                vaultApi.storeSecret(propertyKey, propertyValue);
                return null;
            }
            LOG.info("Property [{}] will be stored as non-secret.", propertyName);
            return persistValueInDomibusEnvironmentAndInFileOrExternalRepository(domain, propMeta, propertyName, propertyValue);
        }
        return persistValueInDomibusEnvironmentAndInFileOrExternalRepository(domain, propMeta, propertyName, propertyValue);
    }

    protected StoredChange doResetPropertyValue(Domain domain, DomibusPropertyMetadata propMeta, String propertyName) {
        String propertyKey = getPropertyKey(domain, propertyName);

        boolean isVaultActive = BooleanUtils.toBoolean(getInternalPropertyValue(domain, DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_ACTIVE));
        if (isVaultActive) {
            final VaultApi vaultApi = domibusVaultPropertyProvider.getVaultProvider(domain);
            if (vaultApi == null) {
                throw new DomibusPropertyException("Vault is active, but the vault provider for domain [" + domain + "] is not found.");
            }
            // the reset classifies the key it would delete, the scoped one the write stored under
            final boolean shouldPropertyBeHandledInVault = propertyVaultHelper.isPropertyManagedInVault(
                    propertyKey,
                    propMeta,
                    vaultPropertyName -> getInternalPropertyValue(domain, vaultPropertyName));
            if (shouldPropertyBeHandledInVault) {
                // a vault-managed secret has no store row to delete, and secret management is out of scope here
                throw new DomibusPropertyException("Property [" + propertyName + "] is a vault-managed secret and cannot be reset here.");
            }
        }

        StoredChange change = harmonyPropertyStore.deleteRow(domain, propertyName);
        // the snapshot without the row is published on this node, so it re-resolves to the next
        // source, then the changed property's cached entry is invalidated
        publishStoredChange(domain, propMeta);
        return change;
    }

    private StoredChange persistValueInDomibusEnvironmentAndInFileOrExternalRepository(Domain domain, DomibusPropertyMetadata propMeta, String propertyName, String propertyValue) {
        LOG.info("Setting property [{}] in the property repository.", propertyName);

        StoredChange change = saveInFileOrExternalRepository(domain, propertyName, propertyValue);
        // the store row is the only local state: the snapshot is published on this node, then
        // the changed property's cached entry is invalidated
        publishStoredChange(domain, propMeta);
        return change;
    }

    private String getPropertyKey(Domain domain, String propertyName) {
        String propertyKey;
        //calculate property key
        if (propertyProviderHelper.isMultiTenantAware()) {
            // in multi-tenancy mode - some properties will be prefixed (depends on usage)
            propertyKey = computePropertyKeyInMultiTenancy(domain, propertyName);
        } else {
            // in single-tenancy mode - the property key is always the property name
            propertyKey = propertyName;
        }
        return propertyKey;
    }

    /**
     * Runs the change listeners on the value the write left. A rejection compensates the durable
     * change, where the row still holds what the write left, republishes the store as it is after
     * that, and reaches the caller as a {@link HarmonyPropertyChangeException} carrying which of
     * the three outcomes the row took: restored, left alone because a later change moved it, or
     * unconfirmed because the restoration itself failed or the value lives in the Vault. The old
     * effective value is never written back: it may have come from a source the store never held.
     * A failure after the compensation is attached to that rejection and never replaces it.
     */
    protected void signalPropertyValueChanged(Domain domain, String propertyName, String propertyValue,
                                              boolean broadcast, DomibusPropertyMetadata propMeta, StoredChange change) {
        String domainCode = domain != null ? domain.getCode() : null;
        boolean shouldBroadcast = broadcast && propMeta.isClusterAware();
        LOG.debug("Property [{}] changed its value on domain [{}], broadcasting is [{}]", propMeta, domainCode, shouldBroadcast);

        try {
            propertyChangeNotifier.signalPropertyValueChanged(domainCode, propertyName, propertyValue, shouldBroadcast);
        } catch (DomibusPropertyException ex) {
            LOG.error("An error occurred when executing property change listeners for property [{}]. Undoing the stored change.", propertyName, ex);
            HarmonyPropertyChangeException rejection = compensate(domain, domainCode, propertyName, change, ex);
            republishAfterRejection(domain, propertyName, propMeta, rejection);
            throw rejection;
        }
    }

    private HarmonyPropertyChangeException compensate(Domain domain, String domainCode, String propertyName, StoredChange change,
                                                      DomibusPropertyException listenerRejection) {
        if (change == null) {
            LOG.error("Property [{}] was stored in the Vault, which this compensation does not reach: the Vault keeps the rejected value.", propertyName);
            return new HarmonyPropertyChangeException(propertyName, domainCode, Outcome.UNCONFIRMED, listenerRejection);
        }
        Outcome outcome;
        try {
            outcome = switch (harmonyPropertyStore.restoreIfUnchanged(domain, propertyName, change)) {
                case RESTORED -> Outcome.RESTORED;
                case SKIPPED -> Outcome.SKIPPED;
            };
        } catch (RuntimeException restorationFailure) {
            LOG.error("An error occurred while undoing the rejected change of property [{}].", propertyName, restorationFailure);
            HarmonyPropertyChangeException rejection = new HarmonyPropertyChangeException(propertyName, domainCode, Outcome.UNCONFIRMED, listenerRejection);
            rejection.addSuppressed(restorationFailure);
            return rejection;
        }
        return new HarmonyPropertyChangeException(propertyName, domainCode, outcome, listenerRejection);
    }

    /**
     * Makes this node serve the durable state as the compensation left it. The snapshot re-read and
     * the cache eviction are attempted independently, because either one alone still corrects
     * part of what this node serves. The order is the write's: the snapshot is published before
     * the cached entry is dropped.
     */
    private void republishAfterRejection(Domain domain, String propertyName, DomibusPropertyMetadata propMeta,
                                         HarmonyPropertyChangeException rejection) {
        try {
            harmonyPropertyStore.refreshSnapshot();
        } catch (RuntimeException refreshFailure) {
            LOG.error("Could not re-read the property store after the rejected change of property [{}].", propertyName, refreshFailure);
            rejection.addSuppressed(refreshFailure);
        }
        try {
            //clear the cache manually here since we are not calling the set method through dispatcher class
            domibusLocalCacheService.evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, propertyProviderHelper.getCacheKeyValue(domain, propMeta));
        } catch (RuntimeException evictionFailure) {
            LOG.error("Could not evict the cached value of property [{}] after its rejected change.", propertyName, evictionFailure);
            rejection.addSuppressed(evictionFailure);
        }
    }

    /** The reason a listener rejection states: its root cause's message when it has one. */
    private static String rootMessage(DomibusPropertyException ex) {
        Throwable rootCause = ExceptionUtils.getRootCause(ex);
        return rootCause == null || rootCause.getMessage() == null ? ex.getMessage() : rootCause.getMessage();
    }

    /**
     * Applies a property change signalled by a peer. The signal is an invalidation: this node reloads
     * the durable store, evicts the cache, then re-resolves through the ladder and fires the change
     * listeners with the resolved value so hot-adjust takes effect. The store row is the signal:
     * present means a peer set the value (the re-resolution returns it), absent means a peer reset it
     * (the re-resolution falls to the next source). The store is already authoritative (the editing
     * node committed the row before signalling), so this never re-persists: a listener rejection
     * cannot undo the change, it only leaves the rejecting component on its previous configuration
     * until the next successful change. The log tells the three stages apart: the notice was
     * processed, the source refreshed, the consumers applied or rejected.
     */
    public void applyClusterPropertyChange(Domain domain, String propertyName) {
        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);

        publishStoredChange(domain, propMeta);
        LOG.info("property change notice [{}] processed: source refreshed", propertyName);

        String cacheKey = propertyProviderHelper.getCacheKeyValue(domain, propMeta);
        String effectiveValue = getInternalPropertyValue(domain, propertyName);
        String domainCode = domain != null ? domain.getCode() : null;
        try {
            propertyChangeNotifier.signalPropertyValueChanged(domainCode, propertyName, effectiveValue, false);
            LOG.info("property change notice [{}] processed: consumers applied", propertyName);
        } catch (DomibusPropertyException ex) {
            LOG.error("property change notice [{}] processed: consumers rejected: [{}]. Reads on this node"
                    + " already resolve the shared store value, but the rejecting component keeps its previous"
                    + " configuration", propertyName, rootMessage(ex), ex);
            domibusLocalCacheService.evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, cacheKey);
        }
    }

    /**
     * Publishes the store snapshot and invalidates the changed property's cached value before
     * listeners are notified. The lock read can repopulate domibus.synchronization.timeout during
     * a write or reset. Concurrent readers can repopulate other properties before publication.
     * The changed key is therefore evicted after the snapshot is installed.
     */
    private void publishStoredChange(Domain domain, DomibusPropertyMetadata propMeta) {
        harmonyPropertyStore.refreshSnapshot();
        domibusLocalCacheService.evict(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE, propertyProviderHelper.getCacheKeyValue(domain, propMeta));
    }

    protected String computePropertyKeyInMultiTenancy(Domain domain, String propertyName) {
        String propertyKey = null;
        DomibusPropertyMetadata prop = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (domain != null && prop.isDomain()) {
            propertyKey = computePropertyKeyForDomain(domain, propertyName, prop);
        } else {
            propertyKey = computePropertyKeyWithoutDomain(propertyName, prop);
        }
        return propertyKey;
    }

    private String computePropertyKeyWithoutDomain(String propertyName, DomibusPropertyMetadata prop) {
        String propertyKey = propertyName;
        if (prop.isSuper()) {
            propertyKey = propertyProviderHelper.getPropertyKeyForSuper(propertyName);
        } else {
            if (!prop.isGlobal()) {
                String error = String.format("Property [%s] is not applicable for global usage so it cannot be set.", propertyName);
                throw new DomibusPropertyException(error);
            }
        }
        return propertyKey;
    }

    private String computePropertyKeyForDomain(Domain domain, String propertyName, DomibusPropertyMetadata prop) {
        String propertyKey;
        if (prop.isDomain()) {
            propertyKey = propertyProviderHelper.getPropertyKeyForDomain(domain, propertyName);
        } else {
            String error = String.format("Property [%s] is not applicable for a specific domain so it cannot be set.", propertyName);
            throw new DomibusPropertyException(error);
        }
        return propertyKey;
    }

    protected StoredChange saveInFileOrExternalRepository(Domain domain, String propertyName, String propertyValue) {
        return harmonyPropertyStore.saveRow(domain, propertyName, propertyValue);
    }

}
