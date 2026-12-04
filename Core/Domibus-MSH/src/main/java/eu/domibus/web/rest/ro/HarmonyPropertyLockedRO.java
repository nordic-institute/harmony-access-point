package eu.domibus.web.rest.ro;

import eu.domibus.api.property.HarmonyPropertyLockedException;

/**
 * Body of the 409 answer to a write or reset against a locked property: structured fields only,
 * no server-rendered message. The admin UI client is the single renderer and maps the reason and
 * the channel to its own lock wording. The channel and the variable are null when no declaration
 * governs the property and the deployment's ownership alone refuses the change.
 */
public record HarmonyPropertyLockedRO(String propertyName, String lockedByChannel, String lockedByVariable,
                                      String reason, String editRefusedReason) {

    public static HarmonyPropertyLockedRO from(HarmonyPropertyLockedException refusal) {
        return new HarmonyPropertyLockedRO(refusal.getPropertyName(), refusal.getLockedByChannel(),
                refusal.getLockedByVariable(), refusal.getReason().name(), refusal.getEditRefusedReason());
    }
}
