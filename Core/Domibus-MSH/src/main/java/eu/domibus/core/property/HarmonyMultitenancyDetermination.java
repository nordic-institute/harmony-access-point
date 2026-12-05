package eu.domibus.core.property;

import eu.domibus.api.multitenancy.DomainService;
import eu.domibus.core.property.env.HarmonyBootstrapRead;
import org.apache.commons.lang3.StringUtils;

/**
 * The multitenancy determination, computed before the Spring context exists and shared by
 * the bootstrap sequence, the factory-bag build and the property-key helper.
 * Multitenancy is on exactly when the general database schema resolves non-blank over the pre-context
 * read discipline ({@link HarmonyBootstrapRead}), so one process can never split between single-tenant
 * infrastructure and multi-tenant property keying.
 */
public final class HarmonyMultitenancyDetermination {

    private final boolean multiTenant;

    private HarmonyMultitenancyDetermination(boolean multiTenant) {
        this.multiTenant = multiTenant;
    }

    /** Computes the determination from the general-schema key over the pre-context read order. */
    public static HarmonyMultitenancyDetermination fromBootstrap(HarmonyBootstrapRead bootstrapReads) {
        String generalSchema = bootstrapReads.value(DomainService.GENERAL_SCHEMA_PROPERTY);
        return new HarmonyMultitenancyDetermination(StringUtils.isNotBlank(generalSchema));
    }

    public boolean isMultiTenant() {
        return multiTenant;
    }
}
