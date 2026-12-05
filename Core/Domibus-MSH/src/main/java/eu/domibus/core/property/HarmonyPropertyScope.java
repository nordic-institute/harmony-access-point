package eu.domibus.core.property;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyMetadata;
import org.springframework.stereotype.Service;

/**
 * The resolution scope of an operation on a property, derived by one rule for every caller: the
 * store keys its rows by it, the ladder serves them under it, and the lock is resolved in it, so
 * presentation and write read one interpretation. In single tenancy every property is deployment
 * configuration and the scope is always global. In multitenancy a property with domain usage
 * resolves in the operation's domain when the operation has one, a super property in the super
 * scope, and everything else in the global scope, which a global-only property keeps even under a
 * domain context. No caller invents its own interpretation, and none hands over the thread's
 * domain where the operation's differs.
 */
@Service
public class HarmonyPropertyScope {

    // Both sentinel codes are illegal domain names, so they cannot collide with a real domain.
    public static final String GLOBAL_SENTINEL = "-global-";
    public static final String SUPER_SENTINEL = "-super-";

    private final PropertyProviderHelper propertyProviderHelper;

    private final GlobalPropertyMetadataManager globalPropertyMetadataManager;

    public HarmonyPropertyScope(PropertyProviderHelper propertyProviderHelper,
                                GlobalPropertyMetadataManager globalPropertyMetadataManager) {
        this.propertyProviderHelper = propertyProviderHelper;
        this.globalPropertyMetadataManager = globalPropertyMetadataManager;
    }

    /**
     * The scope the operation resolves the property in: {@link #GLOBAL_SENTINEL},
     * {@link #SUPER_SENTINEL} or a domain code.
     *
     * @param operationDomain the domain the operation runs for, null when it has none
     * @param propertyName    the property key
     */
    public String effectiveScope(Domain operationDomain, String propertyName) {
        // Rows that belong to no domain key under sentinels that no real domain can use. In
        // single tenancy every row is deployment configuration, served under the bare name.
        if (!propertyProviderHelper.isMultiTenantAware()) {
            return GLOBAL_SENTINEL;
        }
        DomibusPropertyMetadata propMeta = globalPropertyMetadataManager.getPropertyMetadata(propertyName);
        if (operationDomain != null && propMeta.isDomain()) {
            return operationDomain.getCode();
        }
        if (propMeta.isSuper()) {
            return SUPER_SENTINEL;
        }
        return GLOBAL_SENTINEL;
    }

    /**
     * The served key of a property in a scope, mirroring the key the
     * property reads compute: global bare, super under the super prefix, a domain under its code.
     */
    public static String servedKey(String scope, String propertyName) {
        if (GLOBAL_SENTINEL.equals(scope)) {
            return propertyName;
        }
        if (SUPER_SENTINEL.equals(scope)) {
            return "super." + propertyName;
        }
        return scope + "." + propertyName;
    }
}
