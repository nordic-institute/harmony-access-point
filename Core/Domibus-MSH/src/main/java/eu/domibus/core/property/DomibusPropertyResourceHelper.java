package eu.domibus.core.property;

import eu.domibus.api.property.DomibusProperty;
import eu.domibus.api.property.DomibusPropertyException;

import eu.domibus.api.property.HarmonyPropertyLockedException;
import java.util.List;

/**
 * @author Ion Perpegel
 * @since 4.1.1
 * <p>
 * Service used by ConfigurationPropertyResource, responsible with getting and setting of domibus props that can be changed at runtime
 */
public interface DomibusPropertyResourceHelper {

    /**
     * Retrieves all properties from MSH and plugins filtered by the parameters
     *
     * @param filterAttributes all attributes by which to filter and sort
     * @return the list of the properties: metadata and value
     */
    List<DomibusProperty> getAllProperties(DomibusPropertiesFilter filterAttributes);

    /**
     * Sets the property with specified name to the specified value, persisting it as the
     * operator's stored choice. A write against a locked property refuses loudly with
     * {@link HarmonyPropertyLockedException} (mapped to 409 by the REST layer): an environment
     * feed outranks the store, so the edit could never take effect, or the deployment owns the
     * setting. A write against a store password under the application's custody refuses with
     * {@link HarmonyPropertyCustodyException}, also 409.
     *
     * @param name  name of the property
     * @param value the new value
     * @param isDomain the domain of global property
     * */
    void setPropertyValue(String name, boolean isDomain, String value) throws DomibusPropertyException;

    /**
     * Resets the property: deletes its UI-owned store row so the property falls to the next source
     * (a catalog or factory default). A reset against a locked property refuses loudly with
     * {@link HarmonyPropertyLockedException} (mapped to 409 by the REST layer), and a reset of a
     * store password under custody with {@link HarmonyPropertyCustodyException}.
     *
     * @param name     name of the property
     * @param isDomain whether it is reset in a domain context
     */
    void resetPropertyValue(String name, boolean isDomain) throws DomibusPropertyException;

    /**
     * Retrieves the property metadata along with its current value
     * @param propertyName the name of the property
     * @return Metadata and the current value
     */
    DomibusProperty getProperty(String propertyName);

    String getPasswordProperty(String propertyName);
}
