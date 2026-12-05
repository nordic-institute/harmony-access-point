package eu.domibus.web.rest.ro;

import eu.domibus.api.exceptions.HarmonyImmutableDeliveryException;

/**
 * Body of the 409 answer to a store change the delivery medium cannot take: structured fields
 * only, no server-rendered message. The admin UI client is the single renderer and maps the
 * delivery shape to its own wording and its own way out.
 */
public record HarmonyImmutableDeliveryRO(String store, String path, String deliveryShape) {

    public static HarmonyImmutableDeliveryRO from(String store, HarmonyImmutableDeliveryException refusal) {
        return new HarmonyImmutableDeliveryRO(store, refusal.getPath(), refusal.getDeliveryShape().name());
    }
}
