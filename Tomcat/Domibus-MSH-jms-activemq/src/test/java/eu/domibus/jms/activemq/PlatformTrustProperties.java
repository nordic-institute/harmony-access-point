package eu.domibus.jms.activemq;

import eu.domibus.api.multitenancy.Domain;
import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyProvider;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.*;

record PlatformTrustProperties(String identity, String password, String ca) implements DomibusPropertyProvider {
    @Override
    public String getProperty(String name) {
        return switch (name) {
            case ACTIVE_MQ_JMX_TLS_MODE -> "mutual";
            case ACTIVE_MQ_JMX_USER -> "harmony-ap";
            case ACTIVE_MQ_JMX_PASSWORD -> "jmx-test-password";
            case ACTIVE_MQ_TLS_KEY_STORE -> identity;
            case ACTIVE_MQ_TLS_KEY_STORE_PASSWORD -> password;
            case ACTIVE_MQ_JMX_TLS_CA_FILE -> ca;
            default -> throw new UnsupportedOperationException(name);
        };
    }

    @Override
    public List<String> getCommaSeparatedPropertyValues(String name) {
        if (!ACTIVE_MQ_JMXURL.equals(name)) {
            throw new UnsupportedOperationException(name);
        }
        return List.of("service:jmx:rmi:///jndi/rmi://broker.example:1199/jmxrmi");
    }

    @Override
    public String getProperty(Domain domain, String name) { throw new UnsupportedOperationException(); }

    @Override
    @Deprecated
    public Set<String> filterPropertiesName(Predicate<String> predicate) { throw new UnsupportedOperationException(); }

    @Override
    public Set<String> filterPropertyNames(Predicate<String> predicate) { throw new UnsupportedOperationException(); }

    @Override
    public List<String> getNestedProperties(String prefix) { throw new UnsupportedOperationException(); }

    @Override
    public List<String> getNestedProperties(Domain domain, String prefix) { throw new UnsupportedOperationException(); }

    @Override
    public Integer getIntegerProperty(String name) { throw new UnsupportedOperationException(); }

    @Override
    public Long getLongProperty(String name) { throw new UnsupportedOperationException(); }

    @Override
    public Double getDecimalProperty(String name) { throw new UnsupportedOperationException(); }

    @Override
    public Boolean getBooleanProperty(String name) { throw new UnsupportedOperationException(); }

    @Override
    public Boolean getBooleanProperty(Domain domain, String name) { throw new UnsupportedOperationException(); }

    @Override
    public boolean containsDomainPropertyKey(Domain domain, String name) { throw new UnsupportedOperationException(); }

    @Override
    public boolean containsPropertyKey(String name) { throw new UnsupportedOperationException(); }

    @Override
    public void setProperty(String name, String value) { throw new UnsupportedOperationException(); }

    @Override
    public void setProperty(Domain domain, String name, String value) { throw new UnsupportedOperationException(); }

    @Override
    public void setProperty(Domain domain, String name, String value, boolean broadcast) { throw new UnsupportedOperationException(); }

    @Override
    public void resetProperty(String name) { throw new UnsupportedOperationException(); }

    @Override
    public void resetProperty(Domain domain, String name, boolean broadcast) { throw new UnsupportedOperationException(); }

    @Override
    public DomibusPropertyMetadata.Type getPropertyType(String name) { throw new UnsupportedOperationException(); }

    @Override
    public void loadProperties(Domain domain) { throw new UnsupportedOperationException(); }

    @Override
    public void loadProperties(Domain domain, String path) { throw new UnsupportedOperationException(); }

    @Override
    public void removeProperties(Domain domain) { throw new UnsupportedOperationException(); }

    @Override
    public void removeProperties(Domain domain, String path) { throw new UnsupportedOperationException(); }

    @Override
    public Map<String, String> getSemicolonSeparatedPropertyValuesMap(String name) { throw new UnsupportedOperationException(); }

    @Override
    public List<String> getRegexCommaSeparatedProperty(String name) { throw new UnsupportedOperationException(); }

    @Override
    public boolean isMultiTenantAware() { throw new UnsupportedOperationException(); }

    @Override
    public boolean isSingleTenantAware() { throw new UnsupportedOperationException(); }
}
