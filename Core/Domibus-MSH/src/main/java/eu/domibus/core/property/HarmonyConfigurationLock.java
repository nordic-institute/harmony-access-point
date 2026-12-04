package eu.domibus.core.property;

import eu.domibus.api.property.HarmonyPropertyLockedException;
import eu.domibus.api.property.HarmonyPropertyLockedException.Reason;
import eu.domibus.core.property.env.HarmonyProvenance.Feed;

import java.util.Optional;

/**
 * The one decision behind every refusal to change a property through the console: whether the
 * property is locked, why, and what the operator reads about it. Three facts feed it and all are
 * kept. A feed above the store governs the property (an operator, legacy, raw or platform
 * declaration, named so the operator knows what to remove), a deployment-owned property is
 * never editable here whatever the environment says, and a password whose store is the one the
 * connector opens is governed by that resource, named by the variable that declares it, so the
 * operator knows which credential the platform serves.
 * {@link HarmonyConfigurationLockResolver} assembles this value for the write funnel,
 * the console presentation and the store coordinate writers, so enforcement and
 * presentation share the same decision.
 *
 * @param reason            why the change is refused, the strongest applicable reason first
 * @param lockedByChannel   the governing feed's channel, the platform for a resource, null when
 *                          nothing above the store governs it
 * @param lockedByVariable  the variable the operator would remove, the PATH variable of the
 *                          resource, null when no feed governs it
 * @param editRefusedReason the permanent restriction the console reports, independent of any
 *                          feed, null when the property is editable once nothing governs it
 */
public record HarmonyConfigurationLock(Reason reason, String lockedByChannel, String lockedByVariable,
                                       String editRefusedReason) {

    /** The restriction reported for a deployment-owned property, in the console's vocabulary. */
    private static final String DEPLOYMENT_ONLY = Reason.DEPLOYMENT_ONLY.name();

    /** The channel reported when the platform governs a value through the resource it belongs to. */
    public static final String PLATFORM_CHANNEL = "PLATFORM";

    /**
     * Resolves the lock from the governing feed, the store's exclusion fact and the platform's
     * resource. Empty when nothing above the store governs the property, the deployment does not
     * own it and no resource governs it. Deployment ownership outranks the platform's resource,
     * which outranks the ordinary declaration.
     *
     * @param platformResource the PATH variable of the connector store the property's value
     *                         belongs to, empty when the property's store is the application's own
     */
    public static Optional<HarmonyConfigurationLock> resolve(Optional<Feed> governingFeed, boolean deploymentOwned,
                                                             Optional<String> platformResource) {
        Optional<Feed> aboveStore = governingFeed.filter(Feed::aboveStore);
        if (aboveStore.isEmpty() && !deploymentOwned && platformResource.isEmpty()) {
            return Optional.empty();
        }
        Reason reason;
        if (deploymentOwned) {
            reason = Reason.DEPLOYMENT_ONLY;
        } else if (platformResource.isPresent()) {
            reason = Reason.PLATFORM_RESOURCE;
        } else {
            reason = Reason.DECLARED;
        }
        if (reason == Reason.PLATFORM_RESOURCE) {
            return Optional.of(new HarmonyConfigurationLock(reason, PLATFORM_CHANNEL, platformResource.get(), null));
        }
        return Optional.of(new HarmonyConfigurationLock(reason,
                aboveStore.map(feed -> feed.channel().name()).orElse(null),
                aboveStore.map(Feed::variableName).orElse(null),
                deploymentOwned ? DEPLOYMENT_ONLY : null));
    }

    /** The refusal a writer throws for the property this lock was resolved for. */
    public HarmonyPropertyLockedException refusal(String propertyName) {
        return new HarmonyPropertyLockedException(propertyName, lockedByChannel, lockedByVariable, reason, editRefusedReason);
    }
}
