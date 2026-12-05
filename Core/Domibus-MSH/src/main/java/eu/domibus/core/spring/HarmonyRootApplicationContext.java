package eu.domibus.core.spring;

import eu.domibus.api.cache.DomibusLocalCacheService;
import eu.domibus.api.spring.SpringContextProvider;
import eu.domibus.core.certificate.HarmonyTlsResourceAuthority;
import eu.domibus.core.certificate.provision.HarmonyIdentityMaterialAdmission;
import eu.domibus.core.clustering.HarmonyClusterNodeAssignment;
import eu.domibus.core.property.encryption.HarmonyEncryptionKeyFile;
import eu.domibus.core.property.store.HarmonyPropertyStore;
import eu.domibus.logging.DomibusLogger;
import eu.domibus.logging.DomibusLoggerFactory;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

/**
 * The root context of the Access Point. It loads the configuration store once, inside Spring's
 * refresh hook and after the parent's own preparation, so the store's tier serves its rows before
 * the singletons are pre-instantiated and no consumer takes a default that hides a stored row.
 * The load builds its dependencies through Spring on demand, runs in the store's own transaction
 * and domain context, and fails the refresh when the store cannot be read. The values cached from
 * reads made before the load are evicted right after it, through the application's own cache
 * service, so the first cached read after this hook resolves against the loaded store. The TLS
 * credential declarations are then checked against the stores the connector opens, over the
 * loaded store, so a declaration that contradicts the platform's credential ends the start here
 * rather than surfacing as a consumer that cannot open its store. The property-encryption key is
 * settled next, under its own arbitration, because every encrypted row the steps after it read
 * or write depends on it. The native persistence is then prepared for the first row written
 * from inside this hook: the application context holder is created, so the identifier generator
 * and the audit listener find the context they read it from, and the cluster node identifier is
 * assigned, so the keys those rows receive carry this node's bits. The AS4 identity stores are
 * admitted last, for the default domain of a single tenancy deployment and inside the store
 * mutation arbitration, so the first reader of a store opens it under a validated credential the
 * configuration store already holds. Under multitenancy that step runs nothing and each domain's
 * stores are read as its configuration declares them.
 */
public class HarmonyRootApplicationContext extends AnnotationConfigWebApplicationContext {

    private static final DomibusLogger LOG = DomibusLoggerFactory.getLogger(HarmonyRootApplicationContext.class);

    @Override
    protected void onRefresh() {
        super.onRefresh();
        LOG.info("Loading the configuration store before the singletons are instantiated");
        getBean(HarmonyPropertyStore.class).refreshSnapshot();
        getBean(DomibusLocalCacheService.class).clearCache(DomibusLocalCacheService.DOMIBUS_PROPERTY_CACHE);
        LOG.info("Configuration store loaded and the property cache cleared");
        getBean(HarmonyTlsResourceAuthority.class).requireCoherentDeclarations();
        LOG.info("The TLS credential declarations agree with the stores the connector opens");
        getBean(HarmonyEncryptionKeyFile.class).provisionAtConfiguredLocation();
        LOG.info("The property-encryption key is settled");
        // the identifier generator and the audit listener reach the application context through
        // the holder's static, which Spring fills through the holder's own callback when the bean
        // is created, and the singletons are not pre-instantiated yet at this point of the refresh
        getBean(SpringContextProvider.class);
        getBean(HarmonyClusterNodeAssignment.class).assignNodeIdentifier();
        LOG.info("The application context holder and the cluster node identifier are prepared");
        getBean(HarmonyIdentityMaterialAdmission.class).admit();
    }
}
