package eu.domibus.core.property.store;

import java.util.Set;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_CACHE_LOCATION;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX;
import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX;

/**
 * The properties the configuration store never applies, because the deployment owns them: the disk
 * cache location, which the platform prepares before the application reads it, and the two Vault
 * selection expressions, which decide where secrets live before any stored row can be read. Their
 * stored rows stay physical and visible to the inventory and the startup report, and never reach
 * resolution or enumeration, whether declared or not, globally or in a domain. The same set drives
 * the configuration lock that refuses their edit and reset.
 */
public final class HarmonyStoreExclusions {

    private static final Set<String> DEPLOYMENT_OWNED = Set.of(
            DOMIBUS_CACHE_LOCATION,
            DOMIBUS_PROPERTY_VAULT_INCLUDE_REGEX,
            DOMIBUS_PROPERTY_VAULT_EXCLUDE_REGEX);

    private HarmonyStoreExclusions() {
    }

    /** Whether a stored row for the canonical property name is left out of resolution. */
    public static boolean excludes(String propertyName) {
        return DEPLOYMENT_OWNED.contains(propertyName);
    }
}
