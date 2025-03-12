package eu.domibus.core.property;

@FunctionalInterface
public interface PropertyRetrieveFunction {

    String getProperty(String propertyName);
}
