package eu.domibus.web.rest.ro;

/**
 * The body of a change refused because the property is a store password the application holds
 * custody of. It carries the property and nothing else: the refusal has no variable to name and
 * no channel to explain, so the only sentence there is belongs to the client that knows its
 * reader. The field name is what tells this refusal apart from a configuration lock, which
 * answers with the same status and a body of its own.
 */
public record HarmonyPropertyCustodyRO(String propertyUnderCustody) {
}
