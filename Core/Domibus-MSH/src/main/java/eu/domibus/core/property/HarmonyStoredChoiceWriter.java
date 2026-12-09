package eu.domibus.core.property;

import eu.domibus.api.property.DomibusPropertyException;

/**
 * The administrative save: it persists the submitted value as the operator's stored choice in
 * the current scope, creating the row when none exists even when the value equals what the
 * property already resolves to. A stored choice protects the value against a later change of the
 * source below it, which a value that merely happens to be equal does not. The ordinary setters
 * keep their native no-op on an equal effective value for every other caller.
 */
public interface HarmonyStoredChoiceWriter {

    void setStoredChoice(String propertyName, String propertyValue) throws DomibusPropertyException;
}
