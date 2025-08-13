package eu.domibus.api.model;

/**
 * Enum representing the types of values for performing the dynamic discovery.
 * <p>
 * FINAL_RECIPIENT: Domibus uses the final recipient value from the UserMessage properties
 * PARTY_TO: Domibus uses the PartyTo value.
 * </p>
 *
 * @since 5.2
 * @author Cosmin Baciu
 */
public enum DynamicDiscoveryValueSource {

    FINAL_RECIPIENT,
    PARTY_TO
}
