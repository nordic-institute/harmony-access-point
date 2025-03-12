package eu.domibus.core.property;

/**
 * Functional interface to retrieve a property value
 *
 * @author Cosmin Baciu
 * @since 5.2
 */
@FunctionalInterface
public interface PropertyRetrieveFunction {

    String getProperty(String propertyName);
}
