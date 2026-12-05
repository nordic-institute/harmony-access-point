package eu.domibus.test;

import eu.domibus.api.property.DomibusPropertyMetadata;
import eu.domibus.api.property.DomibusPropertyMetadata.Type;
import eu.domibus.api.property.DomibusPropertyMetadataManagerSPI;
import eu.domibus.ext.domain.Module;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Map;

import static eu.domibus.api.property.DomibusPropertyMetadataManagerSPI.ACTIVE_MQ_JMX_AUTHENTICATION;

@Component
public class TestBrokerPropertyMetadataManager implements DomibusPropertyMetadataManagerSPI {

    private final ObjectProvider<DomibusPropertyMetadataManagerSPI> managers;

    public TestBrokerPropertyMetadataManager(ObjectProvider<DomibusPropertyMetadataManagerSPI> managers) {
        this.managers = managers;
    }

    @Override
    public Map<String, DomibusPropertyMetadata> getKnownProperties() {
        if (anotherManagerKnows(ACTIVE_MQ_JMX_AUTHENTICATION)) {
            return Map.of();
        }
        return Map.of(ACTIVE_MQ_JMX_AUTHENTICATION,
                DomibusPropertyMetadata.getReadOnlyGlobalProperty(ACTIVE_MQ_JMX_AUTHENTICATION, Type.BOOLEAN, Module.TOMCAT));
    }

    @Override
    public boolean hasKnownProperty(String name) {
        return getKnownProperties().containsKey(name);
    }

    private boolean anotherManagerKnows(String name) {
        return managers.stream()
                .filter(manager -> manager != this)
                .anyMatch(manager -> manager.hasKnownProperty(name));
    }
}
